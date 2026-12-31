package com.jaymoskingdoms;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The tale beats that need more than a staged moment (Andy's beat sheet, 2026-12-02, "Add them"): things you do with
 * your hands in a tale, and things that answer what you do. Two parts:
 * <ul>
 * <li>A step kind, {@code "do": "use"}: hold an {@code item} in use (right mouse held) for {@code ticks} at a fire
 * ({@code "near": "fire"}) or at a place ({@code at}, {@code radius}), as burning a paper at a flame; or, with
 * {@code beast}, use it once on that kind of beast near {@code at}, as feeding a goat. {@code take} of the item are used up.</li>
 * <li>More scene moves ({@link TaleScenes}): {@code hail} (who, ticks, and moves for each kind of hail: {@code friendly},
 * {@code funny}, {@code mean}, {@code calm}, or an act's own name: what's done if you hail them so on the wheel),
 * {@code mark} (mark), {@code visor} (on, name: a helm lowered over your face, its slit your view), {@code search}
 * (at, count, ticks, found, and lines: soldiers searching a place, steered by your hails), {@code lie_low} (watcher,
 * who, ticks, caught: lie up while a patrol passes, crouched, and keep the one with you quiet), {@code pace} (who, at,
 * every, ticks, mark: cut beside them and keep their pace), {@code ahead} (who, at, while, line: your companion goes on
 * ahead and is there before you), {@code straggle} (who, ticks, line, back, mark: one falls behind; go back for them
 * or not), {@code dim} (days: a skill dims for a season), {@code rope} (who, ticks, slipped, mark: hold the rope in
 * real time while they go down), {@code hum} (ticks: the screen hums faintly, the stars look closer), {@code dress}
 * (at, range, kind, color, name, other: the dead in their own clothes, one of them known), {@code trail} (from, to,
 * far, ticks, second: footprints leading off), {@code circle} (who, at, radius, lines: walked round a place's edge),
 * {@code mount} (who, kind, back, to, ticks: on horseback, riding in), {@code frame} (at, item, name: hung on a wall),
 * {@code climb_down} (who, up: one unseen up on a gibbet comes down).</li>
 * </ul>
 */
public final class TaleBeats {
	/** The screen's faint hum, for so many ticks (client: {@code TaleBeatsClient}). */
	public record Hum(int ticks) implements CustomPacketPayload {
		public static final Type<Hum> TYPE = new Type<>(JaymosKingdoms.id("tale_hum"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Hum> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Hum::ticks, Hum::new);

		@Override
		public Type<Hum> type() {
			return TYPE;
		}
	}

	/** Someone who answers a hail in a tale's own way, for a while. */
	private record Armed(UUID player, UUID mob, String instance, JsonObject m, long until) {
	}

	/** The levy searching a place: the men, how near they are to finding it, and what they say. */
	private static final class Search {
		UUID player;
		String instance;
		String step;
		Vec3 at;
		List<Villager> men = new ArrayList<>();
		int suspicion;
		long until;
		JsonObject m;
		final Map<UUID, Long> eased = new HashMap<>();
	}

	/** Lying up while a patrol passes. */
	private static final class LieLow {
		UUID player;
		String instance;
		String step;
		Mob watcher;
		@Nullable Mob who;
		long until;
		long calm;
		int heard;
		long nextBreath;
		JsonObject m;
	}

	/** Cutting beside someone, at their pace. */
	private static final class Pace {
		UUID player;
		String instance;
		String step;
		Mob who;
		Vec3 at;
		long start;
		long until;
		int every;
		int cut;
		int checks;
		int behind;
		long nextBeat;
		long nextWord;
		JsonObject m;
	}

	/** A companion sent on ahead, and held there while the steps last. */
	private static final class Ahead {
		UUID player;
		String instance;
		Mob who;
		Vec3 spot;
		long until;
		Set<String> during = new HashSet<>();
	}

	/** One fallen behind: back with you if you go back for them. */
	private static final class Straggle {
		UUID player;
		String instance;
		Mob who;
		long until;
		JsonObject m;
	}

	/** The rope, held while someone goes down on it. */
	private static final class Rope {
		UUID player;
		String instance;
		String step;
		@Nullable Mob who;
		long start = -1L;
		long last;
		long until;
		long nextCreak;
		boolean done;
		JsonObject m;
	}

	/** Walked round a place's edge. */
	private static final class Circle {
		UUID player;
		Mob who;
		List<Vec3> points = new ArrayList<>();
		List<String> lines = new ArrayList<>();
		String instance;
		int index;
		long moved;
	}

	/** A horse ridden in for a scene, and taken away after. */
	private record Ride(AbstractHorse horse, Mob rider, Vec3 to, long until) {
	}

	/** Footprints shown for a while. */
	private record Trail(List<Vec3> prints, long until) {
	}

	/** A use held so far: the tick last used, how long held. */
	private static final class Using {
		String key = "";
		long last;
		int held;
	}

	private static final String VISOR = "jaymos_visor", ROPE = "jaymos_well_rope", DIM = "tale_dim:";
	/** A use held is let go after this many ticks without one. */
	private static final int USE_GAP = 10, ROPE_GAP = 16;
	/** The rope is drawn between two this near at most (blocks): further, the game would snap it. */
	private static final double ROPE_DRAWN = 11.0;
	private static final List<Armed> ARMED = new ArrayList<>();
	private static final List<Search> SEARCHES = new ArrayList<>();
	private static final List<LieLow> LYING = new ArrayList<>();
	private static final List<Pace> PACES = new ArrayList<>();
	private static final List<Ahead> AHEAD = new ArrayList<>();
	private static final List<Straggle> STRAGGLERS = new ArrayList<>();
	private static final List<Rope> ROPES = new ArrayList<>();
	private static final List<Circle> CIRCLES = new ArrayList<>();
	private static final List<Ride> RIDES = new ArrayList<>();
	private static final List<Trail> TRAILS = new ArrayList<>();
	private static final Map<UUID, Using> USING = new HashMap<>();
	/** Who has the visor down, for which run, and what was on their head before. */
	private static final Map<UUID, String> VISORED = new HashMap<>();
	private static final Map<UUID, ItemStack> HEAD_BEFORE = new HashMap<>();

	private TaleBeats() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Hum.TYPE, Hum.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(TaleBeats::tick);
		// (nobody is saved with a rope on them)
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> ROPES.forEach(TaleBeats::loose));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ARMED.clear();
			SEARCHES.clear();
			LYING.clear();
			PACES.clear();
			AHEAD.clear();
			STRAGGLERS.clear();
			ROPES.clear();
			CIRCLES.clear();
			RIDES.clear();
			TRAILS.clear();
			USING.clear();
			VISORED.clear();
			HEAD_BEFORE.clear();
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (player instanceof ServerPlayer p && level instanceof ServerLevel l) {
				used(l, p, hand);
			}
			return InteractionResult.PASS;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player instanceof ServerPlayer p && level instanceof ServerLevel l) {
				used(l, p, hand);
			}
			return InteractionResult.PASS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hit == null && player instanceof ServerPlayer p && level instanceof ServerLevel l && fed(l, p, hand, entity)) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
			if (player instanceof ServerPlayer p && state.getBlock() instanceof CropBlock) {
				for (Pace pace : PACES) {
					if (pace.player.equals(p.getUUID()) && pace.at.distanceToSqr(Vec3.atCenterOf(pos)) < 32.0 * 32.0) {
						pace.cut++;
					}
				}
			}
		});
	}

	// ---- hails ---------------------------------------------------------------------------------------------------------------

	/** Whether a tale of {@code player}'s waits on a word to {@code mob}, as {@link #hailed} would take one. */
	static boolean awaits(ServerPlayer player, Mob mob) {
		long now = player.level().getGameTime();
		return SEARCHES.stream().anyMatch(s -> s.player.equals(player.getUUID()) && s.men.contains(mob))
			|| LYING.stream().anyMatch(l -> l.player.equals(player.getUUID()) && l.who == mob)
			|| ARMED.stream().anyMatch(a -> a.player().equals(player.getUUID()) && a.mob().equals(mob.getUUID()) && now <= a.until());
	}

	/**
	 * (Hails) {@code player} hailed {@code mob} with {@code act}: true if a tale took it (a searcher steered, the one lying
	 * up with you calmed, or someone armed to answer it), and the usual answer is skipped.
	 */
	static boolean hailed(ServerLevel level, ServerPlayer player, Mob mob, Hails.Act act) {
		boolean calm = act.topic == Hails.Topic.CALM || act.topic == Hails.Topic.FRIENDLY || act.topic == Hails.Topic.FUNNY;
		for (Search s : SEARCHES) {
			if (s.player.equals(player.getUUID()) && s.men.contains(mob)) {
				steer(level, player, s, mob, calm);
				return true;
			}
		}
		for (LieLow l : LYING) {
			if (l.player.equals(player.getUUID()) && l.who == mob && (act.topic == Hails.Topic.CALM || act == Hails.Act.ENCOURAGE)) {
				l.calm = level.getGameTime() + 20 * 12;
				mob.getLookControl().setLookAt(player);
				return true;
			}
		}
		long now = level.getGameTime();
		for (Iterator<Armed> it = ARMED.iterator(); it.hasNext();) {
			Armed a = it.next();
			if (!a.player().equals(player.getUUID()) || !a.mob().equals(mob.getUUID()) || now > a.until()) {
				continue;
			}
			JsonElement moves = a.m().has(act.key()) ? a.m().get(act.key()) : a.m().get(act.topic.name().toLowerCase(java.util.Locale.ROOT));
			if (moves == null) {
				continue;
			}
			Tales.Run run = Tales.run(player, a.instance());
			Tale tale = run == null ? null : Tale.get(run.tale);
			if (run == null || tale == null) {
				it.remove();
				continue;
			}
			if (!Tale.flag(a.m(), "again")) {
				it.remove();
			}
			mob.getLookControl().setLookAt(player);
			TaleScenes.play(level, player, run, tale, moves, false);
			return true;
		}
		return false;
	}

	// ---- the moves -----------------------------------------------------------------------------------------------------------

	/** {@code op}, if it's one of these; false if it isn't. */
	static boolean move(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject m, String op) {
		long now = level.getGameTime();
		int ticks = Tale.number(m, "ticks", 20 * 60);
		Entity who = TaleScenes.who(level, player, run, Tale.string(m, "who", "player"));
		Vec3 at = TaleScenes.where(level, player, run, tale, Tale.string(m, "at", "player"));
		switch (op) {
			case "hail" -> {
				if (who instanceof Mob mob) {
					ARMED.removeIf(a -> a.mob().equals(mob.getUUID()) && a.player().equals(player.getUUID()));
					ARMED.add(new Armed(player.getUUID(), mob.getUUID(), run.instance, m, now + ticks));
				}
			}
			case "mark" -> {
				String mark = Tale.string(m, "mark", "");
				if (!mark.isEmpty()) {
					for (ServerPlayer p : Tales.sharers(player, run)) {
						Tales.state(p).marks.add(mark);
						TaleWays.learnt(p, run, mark);
					}
				}
			}
			case "visor" -> visor(player, run, m);
			case "search" -> search(level, player, run, m, at, now, ticks);
			case "lie_low" -> {
				Entity watcher = TaleScenes.who(level, player, run, Tale.string(m, "watcher", ""));
				if (!(watcher instanceof Mob w)) {
					return true;
				}
				LieLow l = new LieLow();
				l.player = player.getUUID();
				l.instance = run.instance;
				l.step = run.step;
				l.watcher = w;
				l.who = who instanceof Mob mob && who != player ? mob : null;
				l.until = now + ticks;
				l.nextBreath = now + 40;
				l.m = m;
				LYING.removeIf(o -> o.player.equals(l.player));
				LYING.add(l);
				// (the patrol's road takes it past you, a few paces off, and on)
				Vec3 road = player.position().subtract(w.position()).multiply(1.0, 0.0, 1.0);
				Vec3 side = road.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(-road.z, 0.0, road.x).normalize();
				Vec3 past = player.position().add(side.scale(Tale.decimal(m, "near", 5.0)));
				TaleScenes.walkTo(w, past, 0.45F);
				Vec3 on = TaleScenes.where(level, player, run, tale, Tale.string(m, "to", ""));
				Vec3 beyond = on != null ? on : past.add(road.lengthSqr() < 1.0E-3 ? Vec3.ZERO : road.normalize().scale(30.0));
				ErrandScenes.later(level, ticks / 2, () -> {
					if (w.isAlive()) {
						TaleScenes.walkTo(w, beyond, 0.45F);
					}
				});
			}
			case "pace" -> {
				if (!(who instanceof Mob mob) || at == null) {
					return true;
				}
				Pace p = new Pace();
				p.player = player.getUUID();
				p.instance = run.instance;
				p.step = run.step;
				p.who = mob;
				p.at = at;
				p.start = now;
				p.until = now + ticks;
				p.every = Math.max(20, Tale.number(m, "every", 60));
				p.nextBeat = now + 20;
				p.nextWord = now + 20 * 15;
				p.m = m;
				PACES.removeIf(o -> o.player.equals(p.player));
				PACES.add(p);
			}
			case "ahead" -> {
				if (!(who instanceof Mob mob) || who == player || at == null) {
					return true;
				}
				Ahead a = new Ahead();
				a.player = player.getUUID();
				a.instance = run.instance;
				a.who = mob;
				a.spot = at;
				a.until = now + ticks;
				a.during.addAll(Tale.strings(m.get("while")));
				AHEAD.removeIf(o -> o.who == mob);
				AHEAD.add(a);
				hold(mob, player);
				String line = Tale.string(m, "line", "");
				if (!line.isEmpty()) {
					Speech.tell(level, mob, player, Tales.text(player, run, line), Speech.WHITE);
				}
				TaleScenes.walkTo(mob, at, 0.6F);
			}
			case "straggle" -> {
				if (!(who instanceof Mob mob) || who == player) {
					return true;
				}
				TaleScenes.unfollow(mob);
				mob.getNavigation().stop();
				mob.setPose(Pose.CROUCHING);
				String line = Tale.string(m, "line", "");
				if (!line.isEmpty()) {
					Speech.say(level, mob, Tales.text(player, run, line), Speech.WHITE, 24.0);
				}
				Straggle s = new Straggle();
				s.player = player.getUUID();
				s.instance = run.instance;
				s.who = mob;
				s.until = now + ticks;
				s.m = m;
				STRAGGLERS.removeIf(o -> o.who == mob);
				STRAGGLERS.add(s);
			}
			case "dim" -> dim(level, player, m);
			case "rope" -> {
				Rope r = new Rope();
				r.player = player.getUUID();
				r.instance = run.instance;
				r.step = run.step;
				r.who = who instanceof Mob mob && who != player ? mob : null;
				r.until = now + ticks;
				r.last = now;
				r.m = m;
				ROPES.removeIf(o -> o.player.equals(r.player));
				ROPES.add(r);
				ItemStack rope = new ItemStack(Items.LEAD);
				rope.set(DataComponents.CUSTOM_NAME, Tales.text(player, run, Tale.string(m, "name", "The Well Rope")).withStyle(style -> style.withItalic(false)));
				CompoundTag tag = new CompoundTag();
				tag.putBoolean(ROPE, true);
				rope.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
				put(player, rope);
			}
			case "tug" -> {
				// (something else has hold of the other end of the rope)
				for (Rope r : ROPES) {
					if (!r.instance.equals(run.instance) || r.start < 0 || r.who == null) {
						continue;
					}
					ServerPlayer hands = level.getServer().getPlayerList().getPlayer(r.player);
					Vec3 to = hands == null ? Vec3.ZERO : r.who.position().subtract(hands.position()).multiply(1.0, 0.0, 1.0);
					if (hands != null) {
						if (to.lengthSqr() > 1.5 * 1.5) {
							Vec3 pull = to.normalize().scale(0.42);
							hands.push(pull.x, 0.08, pull.z);
							hands.syncVelocity = true;
						}
						level.playSound(null, hands.blockPosition(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.1F, 0.4F);
					}
				}
			}
			case "slack" -> {
				// (it's done with: whoever was on it is off it)
				for (Rope r : ROPES) {
					if (r.instance.equals(run.instance) && r.start >= 0) {
						r.done = true;
					}
				}
			}
			case "hum" -> ServerPlayNetworking.send(player, new Hum(ticks));
			case "dress" -> dress(level, player, run, m, at);
			case "trail" -> {
				Vec3 from = TaleScenes.where(level, player, run, tale, Tale.string(m, "from", "player"));
				Vec3 to = TaleScenes.where(level, player, run, tale, Tale.string(m, "to", "player"));
				if (from != null && to != null) {
					TRAILS.add(new Trail(prints(level, from, to, Tale.decimal(m, "far", 24.0), Tale.flag(m, "second")), now + ticks));
				}
			}
			case "circle" -> {
				if (!(who instanceof Mob mob) || at == null) {
					return true;
				}
				Circle c = new Circle();
				c.player = player.getUUID();
				c.who = mob;
				c.instance = run.instance;
				double radius = Math.max(4.0, Tale.decimal(m, "radius", 12.0));
				int n = 8;
				double start = Math.atan2(mob.getZ() - at.z, mob.getX() - at.x);
				for (int i = 0; i <= n; i++) {
					double a = start + 2.0 * Math.PI * i / n;
					BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at.x + Math.cos(a) * radius, at.y, at.z + Math.sin(a) * radius));
					c.points.add(Vec3.atBottomCenterOf(top));
				}
				for (String line : Tale.strings(m.get("lines"))) {
					c.lines.add(Tales.text(player, run, line).getString());
				}
				c.moved = now;
				CIRCLES.removeIf(o -> o.who == mob);
				CIRCLES.add(c);
				TaleScenes.walkTo(mob, c.points.getFirst(), 0.5F);
			}
			case "mount" -> mount(level, player, run, tale, m, who, now, ticks);
			case "climb_down" -> {
				// (unseen up there until you're close; then he lets go and comes down, slow, the way the hanged do)
				if (who instanceof LivingEntity l && who != player) {
					l.removeEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY);
					l.teleportTo(l.getX(), l.getY() + Tale.decimal(m, "up", 2.5), l.getZ());
					l.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 80, 0, false, false));
					level.playSound(null, l.getX(), l.getY(), l.getZ(), SoundEvents.LADDER_STEP, SoundSource.NEUTRAL, 0.8F, 0.7F);
					level.playSound(null, l.getX(), l.getY(), l.getZ(), SoundEvents.LEAD_UNTIED, SoundSource.NEUTRAL, 0.8F, 0.6F);
				}
			}
			case "frame" -> {
				if (at != null) {
					frame(level, player, run, m, at);
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	// ---- the visor -----------------------------------------------------------------------------------------------------------

	/** The helm lowered over {@code player}'s face (its slit their view: Equippable's camera overlay), or raised again. */
	private static void visor(ServerPlayer player, Tales.Run run, JsonObject m) {
		if (!m.has("on") || Tale.flag(m, "on")) {
			if (VISORED.containsKey(player.getUUID())) {
				return;
			}
			ItemStack helm = new ItemStack(Items.IRON_HELMET);
			helm.set(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.HEAD).setEquipSound(SoundEvents.ARMOR_EQUIP_IRON).setAsset(EquipmentAssets.IRON)
				.setCameraOverlay(JaymosKingdoms.id("misc/visor_slit")).build());
			helm.set(DataComponents.CUSTOM_NAME, Tales.text(player, run, Tale.string(m, "name", "The Borrowed Helm")).withStyle(style -> style.withItalic(false)));
			CompoundTag tag = new CompoundTag();
			tag.putBoolean(VISOR, true);
			helm.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
			ItemStack before = player.getItemBySlot(EquipmentSlot.HEAD);
			if (!before.isEmpty()) {
				HEAD_BEFORE.put(player.getUUID(), before.copy());
				put(player, before.copy());
			}
			player.setItemSlot(EquipmentSlot.HEAD, helm);
			VISORED.put(player.getUUID(), run.instance);
			player.level().playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
		} else {
			raise(player);
		}
	}

	/** The visor taken off {@code player}, and what they wore before back on their head if they still have it. */
	private static void raise(ServerPlayer player) {
		VISORED.remove(player.getUUID());
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (tagged(player.getInventory().getItem(i), VISOR)) {
				player.getInventory().setItem(i, ItemStack.EMPTY);
			}
		}
		if (tagged(player.getItemBySlot(EquipmentSlot.HEAD), VISOR)) {
			player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		}
		ItemStack before = HEAD_BEFORE.remove(player.getUUID());
		if (before != null && player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
				ItemStack s = player.getInventory().getItem(i);
				if (ItemStack.isSameItemSameComponents(s, before)) {
					player.setItemSlot(EquipmentSlot.HEAD, s.copy());
					player.getInventory().setItem(i, ItemStack.EMPTY);
					break;
				}
			}
		}
		player.level().playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.8F, 1.1F);
	}

	private static boolean tagged(ItemStack stack, String key) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(key, false);
	}

	/** {@code stack} into {@code player}'s pack, or at their feet. */
	private static void put(ServerPlayer player, ItemStack stack) {
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	// ---- the search ----------------------------------------------------------------------------------------------------------

	/**
	 * Soldiers come and search {@code at}: they prod about it, and every few seconds they're a little nearer finding what's
	 * there. A calm, friendly or funny hail to one of them eases it (once a man, now and then); a mean one makes them look
	 * again. If it tops out they find it ({@code found}: where the tale goes); if time runs out first they go.
	 */
	private static void search(ServerLevel level, ServerPlayer player, Tales.Run run, JsonObject m, @Nullable Vec3 at, long now, int ticks) {
		if (at == null) {
			return;
		}
		Search s = new Search();
		s.player = player.getUUID();
		s.instance = run.instance;
		s.step = run.step;
		s.at = at;
		s.until = now + ticks;
		s.m = m;
		int count = Math.max(1, Math.min(4, Tale.number(m, "count", 3)));
		for (int i = 0; i < count; i++) {
			Vec3 spot = at.add((level.getRandom().nextDouble() - 0.5) * 10.0, 0.0, (level.getRandom().nextDouble() - 0.5) * 10.0);
			BlockPos ground = Construction.standable(level, BlockPos.containing(spot), 4);
			Villager v = McaCompat.talePerson(level, ground != null ? Vec3.atBottomCenterOf(ground) : spot, null, Boolean.FALSE,
				Tales.text(player, run, Tale.string(m, "name", "")).getString(), false);
			if (v == null) {
				continue;
			}
			v.setPersistenceRequired();
			v.setPermanentlyInvulnerable(true);
			v.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(TaleScenes.item(Tale.string(m, "item", "minecraft:iron_spear"))));
			v.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			s.men.add(v);
		}
		SEARCHES.removeIf(o -> o.player.equals(s.player));
		SEARCHES.add(s);
	}

	private static void steer(ServerLevel level, ServerPlayer player, Search s, Mob man, boolean calm) {
		Tales.Run run = Tales.run(player, s.instance);
		if (run == null) {
			return;
		}
		man.getLookControl().setLookAt(player);
		long now = level.getGameTime();
		if (calm) {
			Long last = s.eased.get(man.getUUID());
			if (last != null && now - last < 20 * 15) {
				// (the same man, jollied along twice in a breath: it wears thin)
				return;
			}
			s.eased.put(man.getUUID(), now);
			s.suspicion = Math.max(0, s.suspicion - 2);
			line(level, player, run, man, s.m, "eased");
		} else {
			s.suspicion += 3;
			line(level, player, run, man, s.m, "again");
			man.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		}
	}

	/** Where a move says the tale goes now ({@code m}'s {@code key}), if it says. */
	private static void onward(ServerPlayer player, Tales.Run run, JsonObject m, String key) {
		if (m.has(key)) {
			Tales.go(player, run, m.get(key), null);
		}
	}

	/** One of {@code m}'s {@code key} lines, said by {@code who} to {@code player}. */
	private static void line(ServerLevel level, ServerPlayer player, Tales.Run run, Entity who, JsonObject m, String key) {
		List<String> lines = Tale.strings(m.get(key));
		if (!lines.isEmpty()) {
			Speech.tell(level, who, player, Tales.text(player, run, lines.get(level.getRandom().nextInt(lines.size()))), Speech.WHITE);
		}
	}

	private static void searching(ServerLevel level, MinecraftServer server, long now) {
		for (Iterator<Search> it = SEARCHES.iterator(); it.hasNext();) {
			Search s = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(s.player);
			Tales.Run run = player == null ? null : Tales.run(player, s.instance);
			if (player == null || run == null || !run.step.equals(s.step) || now > s.until) {
				if (player != null && run != null && run.step.equals(s.step) && !s.men.isEmpty()) {
					line(level, player, run, s.men.getFirst(), s.m, "clear");
				}
				dismiss(level, s.men);
				it.remove();
				continue;
			}
			// (prodding the hay, a man at a time; the nearest of them closer to the spot as it rises)
			for (int i = 0; i < s.men.size(); i++) {
				Villager man = s.men.get(i);
				if (!man.isAlive()) {
					continue;
				}
				boolean close = i == 0 && s.suspicion >= Tale.number(s.m, "most", 10) / 2;
				double spread = close ? 1.5 : 7.0;
				Vec3 spot = s.at.add((level.getRandom().nextDouble() - 0.5) * spread, -1.0, (level.getRandom().nextDouble() - 0.5) * spread);
				if (level.getRandom().nextInt(3) == 0) {
					TaleScenes.walkTo(man, spot, 0.45F);
				} else {
					man.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					Vec3 tip = man.getEyePosition().add(man.getLookAngle().scale(1.6)).subtract(0.0, 1.0, 0.0);
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.HAY_BLOCK.defaultBlockState()), tip.x, tip.y, tip.z, 6, 0.3, 0.2, 0.3, 0.05);
					level.playSound(null, tip.x, tip.y, tip.z, SoundEvents.GRASS_HIT, SoundSource.NEUTRAL, 0.9F, 0.8F + level.getRandom().nextFloat() * 0.3F);
				}
			}
			if (level.getRandom().nextBoolean()) {
				s.suspicion++;
			}
			if (s.suspicion >= Tale.number(s.m, "most", 10)) {
				Villager man = s.men.isEmpty() ? null : s.men.getFirst();
				if (man != null) {
					line(level, player, run, man, s.m, "found_line");
				}
				dismiss(level, s.men);
				it.remove();
				onward(player, run, s.m, "found");
			}
		}
	}

	private static void dismiss(ServerLevel level, List<Villager> men) {
		for (Villager v : men) {
			if (v.isAlive()) {
				ErrandScenes.later(level, 20 * 8, () -> McaCompat.vanish(v));
				Vec3 away = v.position().add((level.getRandom().nextDouble() - 0.5) * 40.0, 0.0, (level.getRandom().nextDouble() - 0.5) * 40.0);
				TaleScenes.walkTo(v, away, 0.55F);
			}
		}
	}

	// ---- lying up ------------------------------------------------------------------------------------------------------------

	private static void lying(ServerLevel level, MinecraftServer server, long now) {
		for (Iterator<LieLow> it = LYING.iterator(); it.hasNext();) {
			LieLow l = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(l.player);
			Tales.Run run = player == null ? null : Tales.run(player, l.instance);
			if (player == null || run == null || !run.step.equals(l.step) || now > l.until || !l.watcher.isAlive()) {
				it.remove();
				continue;
			}
			double near = l.watcher.distanceTo(player);
			// (the one lying up with you breathes hard, unless you're down beside him, a hand on him, or have calmed him)
			boolean quiet = l.who == null || now < l.calm || player.isCrouching() && l.who.distanceTo(player) <= 3.0;
			if (l.who != null && l.who.isAlive()) {
				l.who.setPose(Pose.CROUCHING);
				if (!quiet && now >= l.nextBreath) {
					l.nextBreath = now + 30;
					level.playSound(null, l.who.getX(), l.who.getEyeY(), l.who.getZ(), SoundEvents.PLAYER_BREATH, SoundSource.NEUTRAL, 0.9F, 0.8F);
					level.sendParticles(ParticleTypes.CLOUD, l.who.getX(), l.who.getEyeY(), l.who.getZ(), 1, 0.05, 0.05, 0.05, 0.01);
				}
			}
			boolean seen = near < 10.0 && !player.isCrouching() && l.watcher.hasLineOfSight(player);
			boolean heard = !quiet && near < 9.0;
			if (!seen && !heard) {
				continue;
			}
			if (heard && !seen && l.heard++ == 0) {
				// (a first breath heard: he stops and looks; a second, and he comes)
				l.watcher.getNavigation().stop();
				l.watcher.getLookControl().setLookAt(l.who != null ? l.who : player);
				line(level, player, run, l.watcher, l.m, "listen");
				continue;
			}
			if (heard && !seen && l.heard < 6) {
				continue;
			}
			line(level, player, run, l.watcher, l.m, "spotted");
			it.remove();
			String mark = Tale.string(l.m, "mark", "");
			if (!mark.isEmpty()) {
				Tales.state(player).marks.add(mark);
			}
			onward(player, run, l.m, "caught");
		}
	}

	// ---- keeping pace --------------------------------------------------------------------------------------------------------

	private static void pacing(ServerLevel level, MinecraftServer server, long now) {
		for (Iterator<Pace> it = PACES.iterator(); it.hasNext();) {
			Pace p = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(p.player);
			Tales.Run run = player == null ? null : Tales.run(player, p.instance);
			if (player == null || run == null || !run.step.equals(p.step) || now > p.until || !p.who.isAlive()) {
				if (player != null && p.checks > 0 && p.behind * 2 <= p.checks) {
					// (kept up more often than not: they'll have noticed)
					String mark = Tale.string(p.m, "mark", "");
					if (!mark.isEmpty()) {
						Tales.state(player).marks.add(mark);
					}
				}
				it.remove();
				continue;
			}
			if (now >= p.nextBeat) {
				// (their stroke, on the beat: the swathe's swish to cut to)
				p.nextBeat = now + p.every;
				p.who.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.playSound(null, p.who.getX(), p.who.getY(), p.who.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 0.6F, 0.8F);
			}
			if (now >= p.nextWord) {
				p.nextWord = now + 20 * 15;
				int due = (int)((now - p.start) / p.every);
				int gap = p.cut - due;
				p.checks++;
				String key = gap <= -3 ? "behind" : gap >= 2 ? "ahead" : "even";
				if (gap <= -3) {
					p.behind++;
				}
				List<String> lines = Tale.strings(p.m.get(key));
				if (!lines.isEmpty() && (!key.equals("even") || level.getRandom().nextInt(3) == 0)) {
					Speech.say(level, p.who, Tales.text(player, run, lines.get(level.getRandom().nextInt(lines.size()))), Speech.WHITE, 24.0);
				}
			}
		}
	}

	// ---- ahead, and behind ---------------------------------------------------------------------------------------------------

	/** {@code mob} stops following {@code player} a while (they'll be sent on, or wait). */
	private static void hold(Mob mob, ServerPlayer player) {
		if (mob instanceof Villager v) {
			Followers.take(v, player, Followers.STAND);
			McaBridge.moveState(v, 0, player);
		}
	}

	/** {@code mob} follows {@code player} again. */
	private static void release(Mob mob, @Nullable ServerPlayer player) {
		if (mob instanceof Villager v && player != null && v.isAlive()) {
			Followers.take(v, player, Followers.FOLLOW);
			McaBridge.moveState(v, 2, player);
		}
	}

	private static void ahead(ServerLevel level, MinecraftServer server, long now) {
		for (Iterator<Ahead> it = AHEAD.iterator(); it.hasNext();) {
			Ahead a = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(a.player);
			Tales.Run run = player == null ? null : Tales.run(player, a.instance);
			if (player == null || run == null || now > a.until || !a.who.isAlive() || !a.during.isEmpty() && !a.during.contains(run.step)) {
				release(a.who, player);
				it.remove();
				continue;
			}
			double off = a.who.position().distanceTo(a.spot);
			if (off <= 3.0) {
				continue;
			}
			// (far off, and out of your sight: they're there already, as if they'd known a shorter way)
			if (a.who.distanceTo(player) > 32.0 && off > 24.0 && !player.hasLineOfSight(a.who)) {
				BlockPos ground = Construction.standable(level, BlockPos.containing(a.spot), 4);
				Vec3 to = ground != null ? Vec3.atBottomCenterOf(ground) : a.spot;
				if (to.distanceTo(player.position()) > 24.0) {
					a.who.teleportTo(to.x, to.y, to.z);
					continue;
				}
			}
			TaleScenes.walkTo(a.who, a.spot, 0.6F);
		}
		for (Iterator<Straggle> it = STRAGGLERS.iterator(); it.hasNext();) {
			Straggle s = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(s.player);
			Tales.Run run = player == null ? null : Tales.run(player, s.instance);
			if (player == null || run == null || now > s.until || !s.who.isAlive()) {
				it.remove();
				continue;
			}
			if (s.who.distanceTo(player) <= 4.0) {
				// (you went back for them)
				s.who.setPose(Pose.STANDING);
				String back = Tale.string(s.m, "back", "");
				if (!back.isEmpty()) {
					Speech.tell(level, s.who, player, Tales.text(player, run, back), Speech.WHITE);
				}
				TaleScenes.follow(player, s.who, Tale.decimal(s.m, "dist", 3.0), Tale.number(s.m, "follow", 20 * 60 * 5), now);
				String mark = Tale.string(s.m, "mark", "");
				if (!mark.isEmpty()) {
					for (ServerPlayer p : Tales.sharers(player, run)) {
						Tales.state(p).marks.add(mark);
					}
				}
				it.remove();
			} else {
				s.who.setPose(Pose.CROUCHING);
				s.who.getLookControl().setLookAt(player);
			}
		}
	}

	// ---- a season dimmed -----------------------------------------------------------------------------------------------------

	/** Something real taken for a season: one of a stride, a blow or a hand at digging dims, until {@code days} are out. */
	private static void dim(ServerLevel level, ServerPlayer player, JsonObject m) {
		String[] kinds = {"stride", "blow", "dig"};
		String kind = Tale.string(m, "kind", kinds[level.getRandom().nextInt(kinds.length)]);
		long until = Tales.day(level) + Math.max(1, Tale.number(m, "days", 24));
		Tales.state(player).marks.removeIf(s -> s.startsWith(DIM + kind + ":"));
		Tales.state(player).marks.add(DIM + kind + ":" + until);
		dimmed(player, kind, true);
	}

	private static void dimmed(ServerPlayer player, String kind, boolean on) {
		Holder<Attribute> attribute = switch (kind) {
			case "blow" -> Attributes.ATTACK_DAMAGE;
			case "dig" -> Attributes.BLOCK_BREAK_SPEED;
			default -> Attributes.MOVEMENT_SPEED;
		};
		double by = switch (kind) {
			case "blow" -> -0.15;
			case "dig" -> -0.2;
			default -> -0.1;
		};
		AttributeInstance a = player.getAttribute(attribute);
		if (a == null) {
			return;
		}
		Identifier id = JaymosKingdoms.id("tale_dim_" + kind);
		if (on) {
			a.addOrReplacePermanentModifier(new AttributeModifier(id, by, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else {
			a.removeModifier(id);
		}
	}

	/** A season's dimming is over: what was taken comes back. */
	private static void seasons(ServerLevel level, ServerPlayer player) {
		Tales.State s = Tales.state(player);
		long today = Tales.day(level);
		for (String mark : new ArrayList<>(s.marks)) {
			if (!mark.startsWith(DIM)) {
				continue;
			}
			String[] parts = mark.substring(DIM.length()).split(":");
			if (parts.length == 2 && today >= Tales.parse(parts[1], 0)) {
				s.marks.remove(mark);
				dimmed(player, parts[0], false);
			} else if (parts.length == 2) {
				// (kept on: a modifier lost some other way is put back)
				dimmed(player, parts[0], true);
			}
		}
	}

	// ---- the rope ------------------------------------------------------------------------------------------------------------

	private static void roping(ServerLevel level, MinecraftServer server, long now) {
		for (Iterator<Rope> it = ROPES.iterator(); it.hasNext();) {
			Rope r = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(r.player);
			Tales.Run run = player == null ? null : Tales.run(player, r.instance);
			if (player == null || run == null || !run.step.equals(r.step)) {
				if (player != null) {
					takeRope(player);
				}
				loose(r);
				it.remove();
				continue;
			}
			if (r.start < 0) {
				// (not taken hold of yet: they wait at the post, and ask again now and then)
				if (now - r.last > 20 * 10) {
					r.last = now;
					line(level, player, run, r.who != null ? r.who : player, r.m, "ask");
				}
				continue;
			}
			strung(r, player);
			if (now - r.last > ROPE_GAP) {
				// (let go: the rope runs, and the one on it falls)
				level.playSound(null, player.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 1.0F, 0.6F);
				String mark = Tale.string(r.m, "mark", "");
				if (!mark.isEmpty()) {
					for (ServerPlayer p : Tales.sharers(player, run)) {
						Tales.state(p).marks.add(mark);
					}
				}
				takeRope(player);
				loose(r);
				it.remove();
				if (r.who != null && r.who.getY() < player.getY() - 1.5) {
					// (he was on it: a long way down)
					NightPlay.lose(run, r.who);
					ErrandScenes.later(level, 16, () -> level.playSound(null, player.getX(), player.getY() - 6.0, player.getZ(), SoundEvents.PLAYER_BIG_FALL, SoundSource.NEUTRAL, 1.4F, 0.6F));
				}
				onward(player, run, r.m, "slipped");
				continue;
			}
			if (now >= r.nextCreak) {
				r.nextCreak = now + 25 + level.getRandom().nextInt(20);
				level.playSound(null, player.blockPosition(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 0.5F, 0.5F + level.getRandom().nextFloat() * 0.2F);
				player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			}
			if (r.done || now >= r.start + Tale.number(r.m, "ticks", 20 * 30)) {
				// (held to the end: the rope goes slack, and a tug comes up it)
				level.playSound(null, player.blockPosition(), SoundEvents.LEAD_UNTIED, SoundSource.PLAYERS, 1.0F, 1.0F);
				takeRope(player);
				loose(r);
				it.remove();
				onward(player, run, r.m, "then");
			}
		}
	}

	/** Whether the rope of {@code run} has been taken hold of. */
	static boolean holding(Tales.Run run) {
		return ROPES.stream().anyMatch(r -> r.instance.equals(run.instance) && r.start >= 0);
	}

	/** The rope seen, from the hands that hold it to the one on the end of it (as far as a rope can be drawn). */
	private static void strung(Rope r, ServerPlayer player) {
		Mob on = r.who;
		if (on == null || on.isRemoved()) {
			return;
		}
		if (on.distanceToSqr(player) > ROPE_DRAWN * ROPE_DRAWN) {
			on.removeLeash();
		} else if (!on.isLeashed()) {
			on.setLeashedTo(player, true);
		}
	}

	private static void loose(Rope r) {
		Mob on = r.who;
		if (on != null && on.isLeashed()) {
			on.removeLeash();
		}
	}

	private static void takeRope(ServerPlayer player) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (tagged(player.getInventory().getItem(i), ROPE)) {
				player.getInventory().setItem(i, ItemStack.EMPTY);
			}
		}
	}

	// ---- held use, and feeding -----------------------------------------------------------------------------------------------

	/** {@code player} used what's in {@code hand} (right mouse held repeats it every few ticks). */
	private static void used(ServerLevel level, ServerPlayer player, InteractionHand hand) {
		long now = level.getGameTime();
		ItemStack stack = player.getItemInHand(hand);
		for (Rope r : ROPES) {
			if (r.player.equals(player.getUUID()) && tagged(stack, ROPE)) {
				if (r.start < 0) {
					r.start = now;
					level.playSound(null, player.blockPosition(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 0.7F);
					// (taken hold of: the one going down goes over)
					String held = Tale.string(r.m, "held", "");
					Tales.Run run = Tales.run(player, r.instance);
					if (!held.isEmpty() && run != null) {
						for (ServerPlayer p : Tales.sharers(player, run)) {
							Tales.state(p).marks.add(held);
						}
					}
				}
				r.last = now;
				return;
			}
		}
		for (Tales.Run run : new ArrayList<>(Tales.state(player).runs)) {
			Tale tale = Tale.get(run.tale);
			JsonObject step = tale == null ? null : tale.step(run.step);
			if (step == null || !run.taken || !"use".equals(Tale.string(step, "do", "")) || step.has("beast")) {
				continue;
			}
			Item item = TaleScenes.item(Tale.string(step, "item", "minecraft:paper"));
			if (!stack.is(item) || !there(level, player, run, tale, step)) {
				continue;
			}
			String key = run.instance + "|" + run.step;
			Using u = USING.computeIfAbsent(player.getUUID(), k -> new Using());
			if (u.last == now) {
				return;
			}
			if (!u.key.equals(key) || now - u.last > USE_GAP) {
				u.key = key;
				u.held = 0;
			} else {
				u.held += (int)(now - u.last);
			}
			u.last = now;
			// (held to the flame: it catches at the corner, and goes)
			Vec3 hold = player.getEyePosition().add(player.getLookAngle().scale(0.6)).subtract(0.0, 0.35, 0.0);
			level.sendParticles(ParticleTypes.SMALL_FLAME, hold.x, hold.y, hold.z, 2, 0.08, 0.05, 0.08, 0.005);
			if (u.held > 20) {
				level.sendParticles(ParticleTypes.SMOKE, hold.x, hold.y + 0.1, hold.z, 2, 0.05, 0.05, 0.05, 0.01);
			}
			if (level.getRandom().nextInt(3) == 0) {
				level.playSound(null, hold.x, hold.y, hold.z, SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 0.6F, 1.2F);
			}
			if (u.held >= Tale.number(step, "ticks", 60)) {
				USING.remove(player.getUUID());
				stack.shrink(Math.max(0, Tale.number(step, "take", 1)));
				level.sendParticles(ParticleTypes.ASH, hold.x, hold.y, hold.z, 14, 0.2, 0.2, 0.2, 0.01);
				level.sendParticles(ParticleTypes.FLAME, hold.x, hold.y, hold.z, 4, 0.05, 0.05, 0.05, 0.01);
				Tales.go(player, run, step.get("then"), null);
			}
			return;
		}
	}

	/** Whether {@code player} is where the use step asks: at a flame, or at its place. */
	private static boolean there(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject step) {
		if (step.has("at")) {
			BlockPos at = Tales.place(level, run, tale, Tale.string(step, "at", ""));
			if (at.distSqr(player.blockPosition()) > Math.pow(Tale.number(step, "radius", 16), 2)) {
				return false;
			}
		}
		if (!"fire".equals(Tale.string(step, "near", ""))) {
			return true;
		}
		BlockPos p = player.blockPosition();
		for (BlockPos b : BlockPos.betweenClosed(p.offset(-3, -2, -3), p.offset(3, 2, 3))) {
			if (flame(level.getBlockState(b))) {
				return true;
			}
		}
		return false;
	}

	/** A naked flame: a lit fire, candle, campfire, hearth or furnace mouth, a torch or a lantern. */
	private static boolean flame(BlockState s) {
		if (s.is(BlockTags.FIRE) || s.is(Blocks.LAVA) || s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH) || s.is(Blocks.SOUL_TORCH) || s.is(Blocks.SOUL_WALL_TORCH)
			|| s.is(Blocks.LANTERN) || s.is(Blocks.SOUL_LANTERN)) {
			return true;
		}
		boolean lit = s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT);
		return lit && (s.is(BlockTags.CAMPFIRES) || s.is(BlockTags.CANDLES) || s.is(BlockTags.CANDLE_CAKES) || s.getBlock() instanceof AbstractFurnaceBlock);
	}

	/** {@code player} used what's in {@code hand} on {@code e}: true if that was a use step's feeding, done. */
	private static boolean fed(ServerLevel level, ServerPlayer player, InteractionHand hand, Entity e) {
		ItemStack stack = player.getItemInHand(hand);
		for (Tales.Run run : new ArrayList<>(Tales.state(player).runs)) {
			Tale tale = Tale.get(run.tale);
			JsonObject step = tale == null ? null : tale.step(run.step);
			if (step == null || !run.taken || !"use".equals(Tale.string(step, "do", "")) || !step.has("beast")) {
				continue;
			}
			Identifier kind = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
			if (!kind.toString().equals(Tale.string(step, "beast", "")) || !stack.is(TaleScenes.item(Tale.string(step, "item", "minecraft:wheat")))
				|| !there(level, player, run, tale, step)) {
				continue;
			}
			stack.shrink(Math.max(0, Tale.number(step, "take", 1)));
			level.sendParticles(ParticleTypes.HEART, e.getX(), e.getY() + e.getBbHeight() + 0.2, e.getZ(), 3, 0.3, 0.2, 0.3, 0.0);
			level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.8F, 1.0F);
			if (e instanceof Mob mob) {
				mob.getLookControl().setLookAt(player);
			}
			Tales.go(player, run, step.get("then"), null);
			return true;
		}
		return false;
	}

	// ---- dressing the dead, prints, horses, a wall -------------------------------------------------------------------------------

	/** The dead near {@code at} in their own clothes (a dyed coat each), and one of them named, for whoever looks close. */
	private static void dress(ServerLevel level, ServerPlayer player, Tales.Run run, JsonObject m, @Nullable Vec3 at) {
		if (at == null) {
			return;
		}
		Identifier kind = Identifier.tryParse(Tale.string(m, "kind", "minecraft:zombie_villager"));
		EntityType<?> type = kind == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(kind).orElse(null);
		if (type == null) {
			return;
		}
		int colour = Tale.number(m, "color", 0x8B2E2E), other = Tale.number(m, "other", colour);
		String name = Tales.text(player, run, Tale.string(m, "name", "")).getString();
		boolean named = false;
		double range = Tale.decimal(m, "range", 24.0);
		for (Mob dead : level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(at, at).inflate(range), d -> d.getType() == type && d.isAlive())) {
			if (!dead.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
				named |= dead.hasCustomName();
				continue;
			}
			boolean her = !named && !name.isEmpty();
			ItemStack coat = new ItemStack(Items.LEATHER_CHESTPLATE);
			coat.set(DataComponents.DYED_COLOR, new DyedItemColor(her ? other : colour));
			dead.setItemSlot(EquipmentSlot.CHEST, coat);
			dead.setDropChance(EquipmentSlot.CHEST, 0.0F);
			if (her) {
				named = true;
				dead.setCustomName(net.minecraft.network.chat.Component.literal(name));
				dead.setCustomNameVisible(false);
			}
		}
	}

	/** Prints from {@code from} toward {@code to} (no farther than {@code far}), and a second set after them. */
	private static List<Vec3> prints(ServerLevel level, Vec3 from, Vec3 to, double far, boolean second) {
		List<Vec3> out = new ArrayList<>();
		Vec3 way = to.subtract(from).multiply(1.0, 0.0, 1.0);
		if (way.lengthSqr() < 1.0) {
			return out;
		}
		double length = Math.min(far, way.length());
		Vec3 dir = way.normalize(), side = new Vec3(-dir.z, 0.0, dir.x);
		for (int set = 0; set < (second ? 2 : 1); set++) {
			Vec3 off = side.scale(set == 0 ? 0.0 : 0.9);
			for (double d = 1.5 + set * 0.5; d < length; d += 1.2) {
				Vec3 p = from.add(dir.scale(d)).add(off).add(side.scale(((int)(d / 1.2) % 2 == 0) ? 0.2 : -0.2));
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(p));
				out.add(new Vec3(p.x, top.getY() + 0.05, p.z));
			}
		}
		return out;
	}

	/** {@code who} on a horse, riding in from behind {@code to} (seen from you), for {@code ticks}; the horse is taken after. */
	private static void mount(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject m, @Nullable Entity who, long now, int ticks) {
		if (!(who instanceof Mob rider) || who == player || rider.isPassenger()) {
			return;
		}
		Identifier kind = Identifier.tryParse(Tale.string(m, "kind", "minecraft:horse"));
		EntityType<?> type = kind == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(kind).orElse(null);
		Entity made = type == null ? null : type.create(level, EntitySpawnReason.EVENT);
		if (!(made instanceof AbstractHorse horse)) {
			if (made != null) {
				made.discard();
			}
			return;
		}
		Vec3 to = TaleScenes.where(level, player, run, tale, Tale.string(m, "to", ""));
		Vec3 stand = to != null ? to.subtract(0.0, 1.0, 0.0) : rider.position();
		// (from farther off, on the far side of where they'll stop)
		double back = Tale.decimal(m, "back", 0.0);
		Vec3 start = rider.position();
		if (back > 0.0) {
			Vec3 away = stand.subtract(player.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(stand.add(away.scale(back))));
			start = Vec3.atBottomCenterOf(top);
		}
		horse.snapTo(start.x, start.y, start.z, rider.getYRot(), 0.0F);
		horse.setTamed(true);
		horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
		horse.setPersistenceRequired();
		level.addFreshEntity(horse);
		rider.teleportTo(start.x, start.y, start.z);
		rider.startRiding(horse);
		horse.getNavigation().moveTo(stand.x, stand.y, stand.z, 1.2);
		RIDES.add(new Ride(horse, rider, stand, now + ticks));
	}

	/** {@code item} hung in a frame on the nearest wall to {@code at}, at head height, facing into the room. */
	private static void frame(ServerLevel level, ServerPlayer player, Tales.Run run, JsonObject m, Vec3 at) {
		BlockPos centre = BlockPos.containing(at);
		BlockPos best = null;
		Direction facing = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos wall : BlockPos.betweenClosed(centre.offset(-5, 0, -5), centre.offset(5, 2, 5))) {
			if (!level.getBlockState(wall).isSolid()) {
				continue;
			}
			for (Direction out : Direction.Plane.HORIZONTAL) {
				BlockPos spot = wall.relative(out);
				double d = spot.distSqr(centre);
				if (d < bestD && level.getBlockState(spot).isAir() && level.getBlockState(wall).isFaceSturdy(level, wall, out) && !level.canSeeSky(spot)) {
					best = spot.immutable();
					facing = out;
					bestD = d;
				}
			}
		}
		if (best == null) {
			return;
		}
		ItemFrame frame = new ItemFrame(level, best, facing);
		if (!frame.survives()) {
			return;
		}
		ItemStack stack = new ItemStack(TaleScenes.item(Tale.string(m, "item", "minecraft:paper")));
		String name = Tale.string(m, "name", "");
		if (!name.isEmpty()) {
			stack.set(DataComponents.CUSTOM_NAME, Tales.text(player, run, name).withStyle(style -> style.withItalic(false)));
		}
		frame.setItem(stack);
		level.addFreshEntity(frame);
	}

	// ---- the tick ------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel overworld = Factions.level(server);
		long now = overworld.getGameTime();
		if (!TRAILS.isEmpty() && server.getTickCount() % 30 == 0) {
			TRAILS.removeIf(t -> now > t.until());
			BlockParticleOption dirt = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COARSE_DIRT.defaultBlockState());
			for (Trail t : TRAILS) {
				for (Vec3 p : t.prints()) {
					overworld.sendParticles(dirt, p.x, p.y, p.z, 2, 0.08, 0.0, 0.12, 0.0);
				}
			}
		}
		if (server.getTickCount() % 10 != 0) {
			return;
		}
		lying(overworld, server, now);
		roping(overworld, server, now);
		pacing(overworld, server, now);
		ARMED.removeIf(a -> now > a.until());
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		ahead(overworld, server, now);
		circling(overworld, server, now);
		riding(now);
		if (server.getTickCount() % 80 == 0) {
			searching(overworld, server, now);
		}
		for (Map.Entry<UUID, String> e : new ArrayList<>(VISORED.entrySet())) {
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p != null && Tales.run(p, e.getValue()) == null) {
				// (the tale's over, however it ended: the helm comes off)
				raise(p);
			}
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!VISORED.containsKey(p.getUUID()) && tagged(p.getItemBySlot(EquipmentSlot.HEAD), VISOR)) {
				// (a borrowed helm put back on after its tale, or picked up: it isn't anybody's to keep)
				p.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			}
			if (server.getTickCount() % 200 == 0) {
				seasons(overworld, p);
			}
		}
	}

	private static void circling(ServerLevel level, MinecraftServer server, long now) {
		for (Iterator<Circle> it = CIRCLES.iterator(); it.hasNext();) {
			Circle c = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(c.player);
			if (player == null || !c.who.isAlive() || Tales.run(player, c.instance) == null || c.index >= c.points.size()) {
				it.remove();
				continue;
			}
			if (c.who.distanceTo(player) > 12.0) {
				// (waits for you to keep up)
				c.who.getNavigation().stop();
				c.who.getLookControl().setLookAt(player);
				c.moved = now;
				continue;
			}
			Vec3 point = c.points.get(c.index);
			if (c.who.position().distanceToSqr(point) < 6.0 || now - c.moved > 20 * 10) {
				int said = c.lines.isEmpty() ? -1 : c.index * c.lines.size() / c.points.size();
				int before = c.lines.isEmpty() || c.index == 0 ? -2 : (c.index - 1) * c.lines.size() / c.points.size();
				if (said >= 0 && said != before) {
					Speech.tell(level, c.who, player, net.minecraft.network.chat.Component.literal(c.lines.get(said)), Speech.WHITE);
				}
				c.index++;
				c.moved = now;
				if (c.index < c.points.size()) {
					TaleScenes.walkTo(c.who, c.points.get(c.index), 0.5F);
				}
			} else {
				TaleScenes.walkTo(c.who, point, 0.5F);
			}
		}
	}

	private static void riding(long now) {
		for (Iterator<Ride> it = RIDES.iterator(); it.hasNext();) {
			Ride r = it.next();
			if (!r.horse().isAlive() || now > r.until() || !r.rider().isAlive() || r.rider().getVehicle() != r.horse()) {
				r.rider().stopRiding();
				if (r.horse().isAlive()) {
					r.horse().discard();
				}
				it.remove();
				continue;
			}
			if (r.horse().position().distanceToSqr(r.to()) > 4.0) {
				r.horse().getNavigation().moveTo(r.to().x, r.to().y, r.to().z, 1.2);
			} else {
				r.horse().getNavigation().stop();
			}
		}
	}
}
