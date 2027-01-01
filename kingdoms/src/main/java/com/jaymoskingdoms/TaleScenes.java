package com.jaymoskingdoms;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A tale's scenes (Andy's beat sheet, 2026-12-02, the tales' rows): small staged moments written into a tale's steps,
 * so the beats can be written as data alongside the words. A step may have
 * <ul>
 * <li>{@code scene}: done as the step opens;</li>
 * <li>{@code scene_talk}: done as its talk opens (its first page);</li>
 * <li>{@code scene_near}: {@code {"at": <where>, "range": n, "do": [...]}}, done once, the first time you come that near
 * while the step is open;</li>
 * <li>{@code scene_done}: done as the step is left.</li>
 * </ul>
 * Each is a list of moves, done in order, each {@code {"op": ..., "delay": ticks, "if": condition}} (the condition as a
 * tale's switches have them). Where a move is aimed ({@code at}, {@code who}, {@code from}): {@code player}, {@code giver},
 * one of the cast by role, a place by key, {@code stranger} (the nearest grown townsperson who's none of the tale's), or
 * {@code companion} (the nearest of yours, if one's with you).
 * <ul>
 * <li>{@code glimpse} (at, ticks): the view drawn to it a moment, no roll.</li>
 * <li>{@code notice} (at, ticks): the same, but only on a silent Perception roll (with a sound whether caught or missed).</li>
 * <li>{@code film} (from, up, side, at, ticks): the camera stood at {@code from} (raised, and off to the side), looking at
 * {@code at}; you can still move.</li>
 * <li>{@code kneel} (to, ticks): you on one knee before {@code to}, seen side-on, bars top and bottom.</li>
 * <li>{@code hush} (ticks): the night's birds and crickets go quiet.</li>
 * <li>{@code say} (who, line, color, range): a line over their head; {@code tell}: the same, to you.</li>
 * <li>{@code look} (who, at), {@code walk} (who, to, speed), {@code come} (who), {@code leave} (who, far): where they look,
 * walk, come to you, or walk off (a stranger walked off is gone once out of sight).</li>
 * <li>{@code hold} (who, item, ticks), {@code swing} (who), {@code crouch} (who, ticks), {@code sit} (who, facing),
 * {@code stand} (who), {@code wear} (who, item, slot, ticks), {@code work} (who, every, ticks): a swing every so often, as at work.</li>
 * <li>{@code follow} (who, dist, ticks): they trail after you at that distance.</li>
 * <li>{@code crowd} (at, range, count, watch): townsfolk about gather in and look.</li>
 * <li>{@code sound} (sound, at, volume, pitch, only): a sound there (only you hear it, with {@code only}).</li>
 * <li>{@code particles} (kind, at, count): smoke, ash, crows, embers, tears, sweat, dust, leaves, hearts, sparks, bubbles, splash.</li>
 * <li>{@code rain} (ticks): the weather breaks.</li>
 * <li>{@code block} (at, block): set down there, if the spot's free.</li>
 * <li>{@code tree}: a tree comes down across the road ahead of you.</li>
 * <li>{@code beasts} (kind, at, count, watch): a few beasts put there, looking at {@code watch}.</li>
 * <li>{@code ring} (at, block, radius, ticks): a ring of them set out round it, taken up again after.</li>
 * <li>{@code page} (title, by, lines): a written page, opened in your hand (if it's free) or given.</li>
 * <li>{@code extra} (as, name, at, ticks, female or male, hooded): someone brought on for the scene, aimed at after as
 * {@code +as}, and gone again after.</li>
 * <li>{@code gold} (who, ticks): the gold comes up their arms, and stays out that long ({@link Gravitas}); {@code wall} (stage): Dob's wall
 * is to be so far along, {@code wall_top} (who): they are sat on it ({@link DobsWall}).</li>
 * <li>{@code effect} (who, effect, ticks, level), {@code item} (item, name, at): an effect on them; a thing left lying there.</li>
 * </ul>
 * An {@code extra} can be a {@code child}. More moves, the ones that answer what you do, are {@link TaleBeats}'s; those of a
 * night played out round you, and {@code light}, the lantern it's kept by, are {@link NightPlay}'s.
 */
public final class TaleScenes {
	/** A role trailing you: who, at what distance, until when. */
	private record Follow(UUID player, Mob who, double dist, long until) {
	}

	/** Strangers walked off: gone once far enough from you. */
	private record Gone(Mob who, UUID player, long until) {
	}

	private static final List<Follow> FOLLOWS = new ArrayList<>();
	private static final List<Gone> GONE = new ArrayList<>();
	private static final Set<String> NEARED = new HashSet<>();
	/** Those brought on for a scene, by run and name ({@code instance+name}). */
	private static final java.util.Map<String, UUID> EXTRAS = new java.util.HashMap<>();

	private TaleScenes() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TaleScenes::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FOLLOWS.clear();
			GONE.clear();
			NEARED.clear();
			EXTRAS.clear();
		});
	}

	// ---- when ----------------------------------------------------------------------------------------------------------------

	/** {@code step} of {@code run} opened for {@code player}. */
	static void entered(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject step) {
		play(level, player, run, tale, step.get("scene"), false);
	}

	/** {@code step}'s talk opened (its first page). */
	static void talking(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject step) {
		if (step.has("scene_talk") && run.scratch.putIfAbsent("scene_talk", "1") == null) {
			play(level, player, run, tale, step.get("scene_talk"), false);
		}
	}

	/** {@code step} left. */
	static void left(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject step) {
		// (what's done as a step is left plays out even if that was the tale's end)
		play(level, player, run, tale, step.get("scene_done"), true);
	}

	static void play(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, @Nullable JsonElement moves, boolean after) {
		for (JsonObject move : Tale.objects(moves)) {
			String cond = Tale.string(move, "if", "");
			if (!cond.isEmpty() && !Tales.holds(player, run, cond)) {
				continue;
			}
			int delay = Tale.number(move, "delay", 0);
			if (delay <= 0) {
				move(level, player, run, tale, move);
			} else {
				ErrandScenes.later(level, delay, () -> {
					if (!player.isRemoved() && (after || Tales.run(player, run.instance) != null)) {
						move(level, player, run, tale, move);
					}
				});
			}
		}
	}

	// ---- where ---------------------------------------------------------------------------------------------------------------

	public static @Nullable Entity who(ServerLevel level, ServerPlayer player, Tales.Run run, String role) {
		return switch (role) {
			case "", "player" -> player;
			case "giver" -> level.getEntity(UUID.fromString(run.giver));
			case "stranger" -> stranger(level, player, run);
			case "companion" -> Bonds.companions(player, 48.0).stream().min(java.util.Comparator.comparingDouble(m -> m.distanceToSqr(player))).orElse(null);
			default -> {
				if (role.startsWith("+")) {
					Mob on = NightPlay.body(run, role.substring(1));
					if (on != null) {
						yield on;
					}
					// (one brought on for the scene: kept for the run, so a later step can still aim at them)
					UUID uuid = EXTRAS.get(run.instance + role);
					yield uuid == null ? null : level.getEntity(uuid);
				}
				String id = run.cast.get(role);
				UUID uuid = id == null ? null : Tales.uuid(id);
				yield uuid == null ? null : level.getEntity(uuid);
			}
		};
	}

	/** The nearest grown townsperson to {@code player} who's none of the tale's, and free. */
	private static @Nullable Villager stranger(ServerLevel level, ServerPlayer player, Tales.Run run) {
		Villager best = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(16.0), v -> v.isAlive() && !v.isBaby() && !v.isSleeping()
			&& !run.cast.containsValue(v.getStringUUID()) && !v.getStringUUID().equals(run.giver) && !PrivateWords.taken(v) && !v.hasAttached(TaleCast.CAST))) {
			if (best == null || v.distanceToSqr(player) < best.distanceToSqr(player)) {
				best = v;
			}
		}
		return best;
	}

	/** Where {@code key} is: someone's eyes, or a place's ground. */
	static @Nullable Vec3 where(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, String key) {
		Entity e = tale.place(key) == null && !key.equals("light") ? who(level, player, run, key) : null;
		if (e != null) {
			return e instanceof LivingEntity l ? l.getEyePosition() : e.position();
		}
		if (key.equals("light")) {
			return NightPlay.lightAt(level, player, run, tale);
		}
		if (tale.place(key) != null) {
			BlockPos at = Tales.place(level, run, tale, key);
			BlockPos ground = Construction.standable(level, at, 4);
			return Vec3.atBottomCenterOf(ground != null ? ground : at).add(0.0, 1.0, 0.0);
		}
		return null;
	}

	private static int color(String name) {
		return switch (name) {
			case "gold" -> Speech.GOLD;
			case "red" -> Speech.RED;
			case "yellow" -> Speech.YELLOW;
			default -> Speech.WHITE;
		};
	}

	static void walkTo(Mob mob, Vec3 to, float speed) {
		if (mob instanceof Villager v) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(BlockPos.containing(to), speed, 1));
		} else {
			mob.getNavigation().moveTo(to.x, to.y, to.z, speed * 1.6);
		}
	}

	// ---- the moves -----------------------------------------------------------------------------------------------------------

	private static void move(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject m) {
		String op = Tale.string(m, "op", "");
		int ticks = Tale.number(m, "ticks", 60);
		Entity who = who(level, player, run, Tale.string(m, "who", "player"));
		Vec3 at = where(level, player, run, tale, Tale.string(m, "at", "player"));
		switch (op) {
			case "glimpse" -> {
				Entity seen = who(level, player, run, Tale.string(m, "at", ""));
				if (at != null) {
					Glimpses.show(player, seen == player ? null : seen, at, ticks);
				}
			}
			case "notice" -> {
				// (easily missed: a silent Perception roll, the view drawn to it only if they catch it; a sound either way)
				Entity seen = who(level, player, run, Tale.string(m, "at", ""));
				if (at != null) {
					Glimpses.roll(player, seen == player ? null : seen, at, ticks);
				}
			}
			case "film" -> {
				Vec3 from = where(level, player, run, tale, Tale.string(m, "from", "player"));
				Entity of = who(level, player, run, Tale.string(m, "at", "player"));
				if (from == null || at == null) {
					return;
				}
				Vec3 across = new Vec3(at.z - from.z, 0.0, from.x - at.x);
				across = across.lengthSqr() < 1.0E-3 ? Vec3.ZERO : across.normalize();
				Vec3 spot = from.add(0.0, Tale.decimal(m, "up", 1.5), 0.0).add(across.scale(Tale.decimal(m, "side", 0.0)));
				ErrandsAfield.film(player, ErrandsAfield.Film.FROM, of, spot, ticks);
			}
			case "kneel" -> {
				Entity to = who(level, player, run, Tale.string(m, "to", "giver"));
				if (to != null) {
					ErrandsAfield.film(player, ErrandsAfield.Film.KNEEL, to, Vec3.ZERO, ticks);
				}
			}
			case "hush" -> ErrandsAfield.film(player, ErrandsAfield.Film.HUSH, null, Vec3.ZERO, ticks);
			case "say", "tell" -> {
				if (who == null || who == player) {
					return;
				}
				Component line = Tales.text(player, run, Tale.string(m, "line", ""));
				if (op.equals("tell")) {
					Speech.tell(level, who, player, line, color(Tale.string(m, "color", "white")));
				} else {
					Speech.say(level, who, line, color(Tale.string(m, "color", "white")), Tale.decimal(m, "range", 16.0));
				}
			}
			case "look" -> {
				if (who instanceof Mob mob && at != null) {
					mob.getLookControl().setLookAt(at.x, at.y, at.z, 30.0F, 30.0F);
				}
			}
			case "walk" -> {
				Vec3 to = where(level, player, run, tale, Tale.string(m, "to", "player"));
				if (who instanceof Mob mob && to != null) {
					walkTo(mob, to, (float)Tale.decimal(m, "speed", 0.55));
				}
			}
			case "come" -> {
				if (who instanceof Mob mob) {
					ErrandScenes.comeTo(player, mob, level.getGameTime() + 20 * 60, () -> {
					});
				}
			}
			case "leave" -> {
				if (who instanceof Mob mob && who != player) {
					Vec3 away = mob.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
					away = away.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
					walkTo(mob, mob.position().add(away.scale(Tale.decimal(m, "far", 30.0))), 0.6F);
					if (Tale.string(m, "who", "").equals("stranger")) {
						// (one of the town's own just walks off; they're back to their day once out of sight)
						GONE.add(new Gone(mob, player.getUUID(), level.getGameTime() + 20 * 30));
					}
				}
			}
			case "hold" -> {
				if (who instanceof Mob mob) {
					Item item = item(Tale.string(m, "item", "minecraft:paper"));
					ItemStack before = mob.getItemBySlot(EquipmentSlot.MAINHAND).copy();
					mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(item));
					ErrandScenes.later(level, ticks, () -> {
						if (mob.isAlive()) {
							mob.setItemSlot(EquipmentSlot.MAINHAND, before);
						}
					});
				}
			}
			case "work" -> {
				// (at work beside you: a swing every so often, for a while)
				if (who instanceof LivingEntity l) {
					int every = Math.max(10, Tale.number(m, "every", 30));
					for (int t = 0; t < ticks; t += every) {
						ErrandScenes.later(level, t + 1, () -> {
							if (l.isAlive()) {
								l.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
							}
						});
					}
				}
			}
			case "wear" -> {
				// (dressed for it a while: a best coat, a hood)
				EquipmentSlot slot = switch (Tale.string(m, "slot", "chest")) {
					case "head" -> EquipmentSlot.HEAD;
					case "legs" -> EquipmentSlot.LEGS;
					case "feet" -> EquipmentSlot.FEET;
					default -> EquipmentSlot.CHEST;
				};
				if (who instanceof Mob mob && who != player) {
					ItemStack before = mob.getItemBySlot(slot).copy();
					mob.setItemSlot(slot, new ItemStack(item(Tale.string(m, "item", "minecraft:leather_chestplate"))));
					ErrandScenes.later(level, Math.max(20, Tale.number(m, "ticks", 20 * 60 * 5)), () -> {
						if (mob.isAlive()) {
							mob.setItemSlot(slot, before);
						}
					});
				}
			}
			case "swing" -> {
				if (who instanceof LivingEntity l) {
					l.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				}
			}
			case "crouch" -> {
				if (who instanceof Mob mob) {
					mob.setPose(Pose.CROUCHING);
					ErrandScenes.later(level, ticks, () -> mob.setPose(Pose.STANDING));
				}
			}
			case "sit" -> {
				if (who instanceof Mob mob) {
					Vec3 facing = where(level, player, run, tale, Tale.string(m, "facing", "player"));
					GroundSeats.sitDown(mob, facing);
				}
			}
			case "stand" -> {
				if (who instanceof Mob mob) {
					GroundSeats.standUp(mob);
				}
			}
			case "follow" -> {
				if (who instanceof Mob mob) {
					FOLLOWS.removeIf(f -> f.who() == mob);
					FOLLOWS.add(new Follow(player.getUUID(), mob, Tale.decimal(m, "dist", 10.0), level.getGameTime() + Math.max(20, Tale.number(m, "ticks", 20 * 60 * 5))));
				}
			}
			case "unfollow" -> FOLLOWS.removeIf(f -> f.who() == who);
			case "crowd" -> {
				if (at == null) {
					return;
				}
				Vec3 watch = where(level, player, run, tale, Tale.string(m, "watch", "player"));
				int most = Tale.number(m, "count", 6), n = 0;
				for (Villager v : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(at, at).inflate(Tale.decimal(m, "range", 32.0)),
					v -> v.isAlive() && !v.isSleeping() && !PrivateWords.taken(v) && !v.hasAttached(TaleCast.CAST))) {
					if (n++ >= most) {
						break;
					}
					Vec3 spot = at.add((level.getRandom().nextDouble() - 0.5) * 8.0, -1.0, (level.getRandom().nextDouble() - 0.5) * 8.0);
					walkTo(v, spot, 0.55F);
					if (watch != null) {
						Vec3 w = watch;
						ErrandScenes.later(level, 60 + level.getRandom().nextInt(40), () -> {
							if (v.isAlive()) {
								v.getLookControl().setLookAt(w.x, w.y, w.z, 30.0F, 30.0F);
							}
						});
					}
				}
			}
			case "sound" -> {
				if (at == null) {
					return;
				}
				Identifier id = Identifier.tryParse(Tale.string(m, "sound", "minecraft:block.bell.use"));
				SoundEvent sound = id == null ? null : BuiltInRegistries.SOUND_EVENT.getOptional(id).orElse(null);
				if (sound == null) {
					return;
				}
				float volume = (float)Tale.decimal(m, "volume", 1.0), pitch = (float)Tale.decimal(m, "pitch", 1.0);
				if (Tale.flag(m, "only")) {
					player.connection.send(new ClientboundSoundPacket(Holder.direct(sound), SoundSource.AMBIENT, at.x, at.y, at.z, volume, pitch, level.getRandom().nextLong()));
				} else {
					level.playSound(null, at.x, at.y, at.z, sound, SoundSource.AMBIENT, volume, pitch);
				}
			}
			case "particles" -> {
				if (at != null) {
					particles(level, Tale.string(m, "kind", "smoke"), at, Tale.number(m, "count", 8));
				}
			}
			case "rain" -> {
				net.minecraft.world.level.saveddata.WeatherData w = level.getWeatherData();
				w.setClearWeatherTime(0);
				w.setRainTime(Math.max(20, ticks));
				w.setRaining(true);
			}
			case "block" -> {
				Identifier id = Identifier.tryParse(Tale.string(m, "block", "minecraft:decorated_pot"));
				Block block = id == null ? null : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
				if (block != null && at != null) {
					BlockPos p = BlockPos.containing(at.subtract(0.0, 1.0, 0.0));
					if (level.getBlockState(p).canBeReplaced()) {
						level.setBlockAndUpdate(p, block.defaultBlockState());
					}
				}
			}
			case "fire" -> {
				// (the guided first hour's fire in the woodshed) fire set on the burnable tops round a spot, up to "count" of them
				if (at == null) {
					return;
				}
				BlockPos mid = BlockPos.containing(at);
				int left = Math.min(12, Tale.number(m, "count", 4)), r = Math.min(4, Tale.number(m, "radius", 2));
				List<BlockPos> tops = new ArrayList<>();
				for (BlockPos p : BlockPos.betweenClosed(mid.offset(-r, -1, -r), mid.offset(r, 3, r))) {
					if (level.getBlockState(p).ignitedByLava() && level.getBlockState(p.above()).isAir()) {
						tops.add(p.above().immutable());
					}
				}
				// (as many as it asks for, wherever they fall among what can burn)
				net.minecraft.util.Util.shuffle(tops, level.getRandom());
				for (BlockPos above : tops.subList(0, Math.min(left, tops.size()))) {
					level.setBlockAndUpdate(above, net.minecraft.world.level.block.BaseFireBlock.getState(level, above));
				}
			}
			case "ring" -> {
				// (a ring set out round a spot, sacks or stakes, taken up again after)
				Identifier id = Identifier.tryParse(Tale.string(m, "block", "minecraft:hay_block"));
				Block block = id == null ? null : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
				if (block == null || at == null) {
					return;
				}
				double radius = Math.max(2.0, Tale.decimal(m, "radius", 4.0));
				int n = (int)Math.round(radius * 2.0 * Math.PI / 2.0);
				List<BlockPos> set = new ArrayList<>();
				for (int i = 0; i < n; i++) {
					double a = 2.0 * Math.PI * i / n;
					BlockPos p = Construction.standable(level, BlockPos.containing(at.x + Math.cos(a) * radius, at.y - 1.0, at.z + Math.sin(a) * radius), 1);
					if (level.getBlockState(p).canBeReplaced() && level.getFluidState(p).isEmpty()) {
						level.setBlockAndUpdate(p, block.defaultBlockState());
						set.add(p);
					}
				}
				ErrandScenes.later(level, Math.max(200, Tale.number(m, "ticks", 20 * 60 * 5)), () -> {
					for (BlockPos p : set) {
						if (level.getBlockState(p).is(block)) {
							level.removeBlock(p, false);
						}
					}
				});
			}
			case "beasts" -> {
				// (a few beasts put there for the scene, and left to the world after: cows on a meadow, crows on a cart)
				Identifier id = Identifier.tryParse(Tale.string(m, "kind", "minecraft:cow"));
				net.minecraft.world.entity.EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
				if (type == null || at == null) {
					return;
				}
				Vec3 watch = where(level, player, run, tale, Tale.string(m, "watch", "player"));
				for (int i = Math.min(6, Tale.number(m, "count", 3)); i > 0; i--) {
					Entity e = type.create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
					if (e == null) {
						return;
					}
					BlockPos ground = Construction.standable(level, BlockPos.containing(at.add((level.getRandom().nextDouble() - 0.5) * 8.0, -1.0,
						(level.getRandom().nextDouble() - 0.5) * 8.0)), 3);
					e.snapTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
					level.addFreshEntity(e);
					if (e instanceof Mob mob && watch != null) {
						ErrandScenes.later(level, 10, () -> mob.getLookControl().setLookAt(watch.x, watch.y, watch.z, 30.0F, 30.0F));
					}
				}
			}
			case "gold" -> {
				if (who instanceof LivingEntity l && who != player) {
					Gravitas.give(l, 1);
					Gravitas.show(l, ticks);
				}
			}
			case "wall" -> DobsWall.stage(level, BlockPos.of(run.home), Tale.number(m, "stage", DobsWall.BEGUN));
			case "wall_top" -> {
				DobsWall.Farm farm = DobsWall.of(level, BlockPos.of(run.home));
				if (who instanceof Mob mob && who != player && farm != null) {
					BlockPos top = DobsWall.mark(farm, "top");
					TaleCast.send(mob, DobsWall.mark(farm, "wall"));
					mob.snapTo(top.getX() + 0.5, top.getY(), top.getZ() + 0.5, 0.0F, 0.0F);
					GroundSeats.sitDown(mob, Vec3.atCenterOf(top.south(4)));
				}
			}
			case "tree" -> BoardScenes.treeAcross(level, player);
			case "page" -> page(player, run, m);
			case "extra" -> {
				// (someone brought on for the scene, gone again after it)
				if (at == null) {
					return;
				}
				BlockPos ground = Construction.standable(level, BlockPos.containing(at), 4);
				Vec3 spot = ground != null ? Vec3.atBottomCenterOf(ground) : at;
				Villager v = McaCompat.talePerson(level, spot, null, Tale.flag(m, "female") ? Boolean.TRUE : Tale.flag(m, "male") ? Boolean.FALSE : null, Tales.text(player, run, Tale.string(m, "name", "")).getString(),
					false);
				if (v == null) {
					return;
				}
				v.setPersistenceRequired();
				v.setPermanentlyInvulnerable(true);
				if (Tale.flag(m, "child")) {
					// (a child at a skirt, or at the table)
					v.setAge(-24000 * 5);
				}
				if (Tale.flag(m, "hooded")) {
					v.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
				}
				String key = run.instance + "+" + Tale.string(m, "as", "extra");
				EXTRAS.put(key, v.getUUID());
				ErrandScenes.later(level, Math.max(40, ticks), () -> {
					EXTRAS.remove(key, v.getUUID());
					McaCompat.vanish(v);
				});
			}
			case "effect" -> {
				Identifier id = Identifier.tryParse(Tale.string(m, "effect", "minecraft:slowness"));
				var effect = id == null ? null : BuiltInRegistries.MOB_EFFECT.get(id).orElse(null);
				if (who instanceof LivingEntity l && effect != null) {
					l.addEffect(new net.minecraft.world.effect.MobEffectInstance(effect, ticks, Tale.number(m, "level", 0)));
				}
			}
			case "item" -> {
				if (at == null) {
					return;
				}
				ItemStack stack = new ItemStack(item(Tale.string(m, "item", "minecraft:paper")));
				String name = Tale.string(m, "name", "");
				if (!name.isEmpty()) {
					stack.set(DataComponents.CUSTOM_NAME, Tales.text(player, run, name).withStyle(style -> style.withItalic(false)));
				}
				net.minecraft.world.entity.item.ItemEntity drop = new net.minecraft.world.entity.item.ItemEntity(level, at.x, at.y - 0.6, at.z, stack);
				drop.setDeltaMovement(Vec3.ZERO);
				level.addFreshEntity(drop);
			}
			default -> {
				if (!NightPlay.move(level, player, run, tale, m) && !Steading.move(level, player, run, tale, m) && !TaleBeats.move(level, player, run, tale, m, op)) {
					JaymosKingdoms.LOGGER.warn("Tale {}: no scene move '{}'", run.tale, op);
				}
			}
		}
	}

	static Item item(String id) {
		Identifier key = Identifier.tryParse(id);
		return key == null ? Items.PAPER : BuiltInRegistries.ITEM.getOptional(key).orElse(Items.PAPER);
	}

	static void particles(ServerLevel level, String kind, Vec3 at, int count) {
		ParticleOptions p = switch (kind) {
			case "ash" -> ParticleTypes.ASH;
			case "crows" -> ParticleTypes.SQUID_INK;
			case "embers" -> ParticleTypes.SMALL_FLAME;
			case "tears", "sweat" -> ParticleTypes.FALLING_WATER;
			case "dust" -> ParticleTypes.POOF;
			case "leaves" -> ParticleTypes.CHERRY_LEAVES;
			case "hearts" -> ParticleTypes.HEART;
			case "sparks" -> ParticleTypes.CRIT;
			case "bubbles" -> ParticleTypes.BUBBLE_POP;
			case "splash" -> ParticleTypes.SPLASH;
			default -> ParticleTypes.CAMPFIRE_COSY_SMOKE;
		};
		double spread = kind.equals("tears") || kind.equals("sweat") ? 0.15 : 0.6;
		level.sendParticles(p, at.x, at.y, at.z, count, spread, spread * 0.5, spread, 0.01);
	}

	/** A written page opened in the player's free hand (or given, if their hand is full). */
	private static void page(ServerPlayer player, Tales.Run run, JsonObject m) {
		List<Filterable<Component>> pages = new ArrayList<>();
		for (String line : Tale.strings(m.get("lines"))) {
			pages.add(Filterable.passThrough(Tales.text(player, run, line)));
		}
		if (pages.isEmpty()) {
			return;
		}
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		String title = Tale.string(m, "title", "Note");
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(title), Tales.text(player, run, Tale.string(m, "by", "")).getString(),
			0, pages, true));
		book.set(DataComponents.CUSTOM_NAME, Tales.text(player, run, title).withStyle(style -> style.withItalic(false)));
		if (player.getMainHandItem().isEmpty()) {
			player.setItemInHand(InteractionHand.MAIN_HAND, book);
			player.containerMenu.broadcastChanges();
			player.openItemGui(book, InteractionHand.MAIN_HAND);
		} else if (!player.getInventory().add(book)) {
			player.drop(book, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	/** (TaleBeats) {@code mob} trails {@code player} at {@code dist} for {@code ticks}. */
	static void follow(ServerPlayer player, Mob mob, double dist, int ticks, long now) {
		FOLLOWS.removeIf(f -> f.who() == mob);
		FOLLOWS.add(new Follow(player.getUUID(), mob, dist, now + Math.max(20, ticks)));
	}

	/** (TaleBeats) {@code mob} trails nobody any more. */
	static void unfollow(Mob mob) {
		FOLLOWS.removeIf(f -> f.who() == mob);
	}

	// ---- the tick ------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 10 != 0) {
			return;
		}
		ServerLevel overworld = Factions.level(server);
		long now = overworld.getGameTime();
		Iterator<Follow> follows = FOLLOWS.iterator();
		while (follows.hasNext()) {
			Follow f = follows.next();
			ServerPlayer p = server.getPlayerList().getPlayer(f.player());
			if (p == null || !f.who().isAlive() || now > f.until() || p.level() != f.who().level()) {
				follows.remove();
				continue;
			}
			double d = f.who().distanceTo(p);
			if (d > f.dist() + 3.0 && d < 96.0) {
				walkTo(f.who(), p.position(), 0.55F);
			} else if (d < f.dist() - 2.0) {
				f.who().getNavigation().stop();
				if (f.who() instanceof Villager v) {
					v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				}
				f.who().getLookControl().setLookAt(p, 20.0F, 20.0F);
			}
		}
		Iterator<Gone> gone = GONE.iterator();
		while (gone.hasNext()) {
			Gone g = gone.next();
			ServerPlayer p = server.getPlayerList().getPlayer(g.player());
			if (!g.who().isAlive() || now > g.until() || p == null || g.who().distanceTo(p) > 28.0) {
				gone.remove();
			}
		}
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer p : overworld.players()) {
			for (Tales.Run run : new ArrayList<>(Tales.state(p).runs)) {
				Tale tale = Tale.get(run.tale);
				JsonObject step = tale == null ? null : tale.step(run.step);
				if (step == null || !step.has("scene_near") || !step.get("scene_near").isJsonObject()) {
					continue;
				}
				String key = run.instance + "|" + run.step + "|" + p.getUUID();
				if (NEARED.contains(key) || run.scratch.containsKey("scene_near")) {
					continue;
				}
				JsonObject near = step.getAsJsonObject("scene_near");
				Vec3 at = where(overworld, p, run, tale, Tale.string(near, "at", "player"));
				double range = Tale.decimal(near, "range", 20.0);
				if (at != null && p.position().distanceToSqr(at) <= range * range) {
					NEARED.add(key);
					run.scratch.put("scene_near", "1");
					play(overworld, p, run, tale, near.get("do"), false);
				}
			}
		}
	}
}
