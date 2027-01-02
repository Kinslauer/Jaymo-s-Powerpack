package com.jaymospowers.test.flesh;

import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.cache.GeckoLibResources;
import com.geckolib.renderer.GeoReplacedEntityRenderer;
import com.google.gson.JsonObject;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;

/**
 * Test-only: a move of the census (tools/flesh/census.py), played by whatever in the game plays it. Our own classes are
 * reached by name, so a version without one says so instead of failing. {@link Cannot} says why a move isn't played.
 */
public final class FleshMoves {
	/** Why a case can't be filmed. */
	static final class Cannot extends RuntimeException {
		Cannot(final String why) {
			super(why, null, false, false);
		}
	}

	/** What happens on the server each tick from 0, what on the client, and the keys held. */
	interface Step {
		void at(int tick);
	}

	static final class Play {
		int ticks = 40;
		Step server = t -> { }, client = t -> { };
		/** (server) each tick once the body is a corpse, with that corpse. */
		java.util.function.BiConsumer<Integer, Entity> corpse = (t, it) -> { };
		String[] keys = {};
		boolean fight;
		/** Something that isn't exactly the move asked for, in the results. */
		String note = "";
		/** Whether {@link Force#played} must be above 0 after the first picture. */
		boolean forced;
	}

	/** Ticks a move is followed: one whose end isn't known, and the longest of those whose is. */
	private static final int MOST = 60, LONGEST = 400;
	/** How long a limp body gets to stand up again, and how long it's then watched. */
	private static final int UP_BY = 160, UP_FOR = 20;
	private static final String POWERS = "com.jaymospowers.", KINGDOMS = "com.jaymoskingdoms.", KITCHEN = "com.jaymoskitchen.";

	private FleshMoves() {
	}

	/** {@code body} and {@code me} are asked for each time: a body that dies or respawns is another one. */
	static Play of(final JsonObject move, final boolean isPlayer, final java.util.function.Supplier<LivingEntity> body, final java.util.function.Supplier<ServerPlayer> me) {
		// (the same moves in Kitchen alone, which the census writes with its set-up before them)
		final String key = move.get("key").getAsString().replaceFirst("^vanilla_plus\\.", ""), family = key.substring(0, Math.max(0, key.indexOf('.'))), rest = key.substring(key.indexOf('.') + 1);
		final Play play = new Play();
		if (key.equals("rest")) {
			// its model as it was built, no clip on it: what a measurer takes for its pose at rest
			play.ticks = 6;
			play.client = t -> {
				if (t == 0) {
					unmoved(Minecraft.getInstance().level.getEntity(body.get().getId()));
				}
			};
			return play;
		}
		switch (family) {
			case "state" -> state(play, rest, isPlayer, body, me);
			case "clip" -> {
				final int[] length = new int[1];
				play.ticks = MOST;
				if (!isPlayer) {
					// (Kingdoms plays them on folk with arms and legs of their own: on any other body nothing moves, and it's told so)
					if (!Mods.has(KINGDOMS + "client.PalMobAnimator")) {
						throw new Cannot("a player clip on a mob: only Kingdoms plays them there");
					}
					play.client = t -> {
						if (t == 0) {
							final Object[] found = FleshClips.find(rest);
							if (found == null) {
								throw new Cannot("the game has no clip " + rest);
							}
							length[0] = Math.max(1, (int) Math.ceil((Float) found[1]));
							Mods.must(KINGDOMS + "client.PalMobAnimator", "play", body.get().getId(), String.valueOf(found[0]), length[0], false, 0.0F, 0, false);
							play.ticks = Math.clamp(length[0] + 3, 10, LONGEST);
						}
					};
					return play;
				}
				play.client = t -> {
					if (t == 0) {
						length[0] = FleshClips.play(rest);
						if (length[0] < 0) {
							throw new Cannot("the game has no clip " + rest);
						}
						play.ticks = Math.clamp(length[0] + 3, 10, LONGEST);
						play.note += length[0] + 3 > LONGEST ? "first " + LONGEST + " of " + length[0] + " ticks" : "";
					}
				};
			}
			case "geo" -> {
				if (isPlayer) {
					playerKeyframes(play, move, rest, body, me);
					return play;
				}
				play.client = t -> {
					if (t == 0) {
						geo(play, Minecraft.getInstance().level.getEntity(body.get().getId()), rest);
					}
				};
			}
			case "bb" -> {
				play.ticks = MOST;
				play.forced = true;
				final String clip = rest.startsWith("player.symbiote.") ? rest.split("\\.", 4)[3] : rest.substring(rest.indexOf('.') + 1);
				play.client = t -> {
					if (rest.startsWith("player.symbiote.")) {
						Force.suitClip = clip;
					} else {
						Force.clip = clip;
					}
					if (t == 1 && Force.length > 0.0F) {
						play.ticks = Math.clamp((int) (Force.length * 20.0F) + 3, 10, LONGEST);
					}
					Force.seconds = t / 20.0F;
				};
			}
			case "keys" -> {
				final AnimationDefinition[] of = {keys(move, rest)};
				play.ticks = Math.clamp((int) (of[0].lengthInSeconds() * 20.0F) + 3, 10, LONGEST);
				play.forced = true;
				play.client = t -> {
					Force.keys = of[0];
					Force.seconds = t / 20.0F;
				};
			}
			case "fight" -> {
				JsonObject row = FleshTable.row("act", key.substring(0, key.lastIndexOf('.')));
				if (row == null && rest.startsWith("evade.")) {
					row = FleshTable.row("class", POWERS + "client.fight.EvadePose");
				}
				if (row != null) {
					FleshTable.play(play, row, rest, isPlayer, body, me);
				} else {
					fight(play, rest, isPlayer);
				}
			}
			case "emote" -> {
				final String[] names = (String[]) Mods.field(POWERS + "core.Emotes", "NAMES");
				final int i = index(names, rest);
				play.ticks = Math.min(LONGEST, ((int[]) Mods.field(POWERS + "core.Emotes", "TICKS"))[i] + 4);
				play.server = once(() -> Mods.must(POWERS + "core.Emotes", "perform", me.get(), 4 + i));
			}
			case "expression" -> {
				final int i = index((String[]) Mods.field(POWERS + "core.Expressions", "NAMES"), rest);
				play.ticks = Math.min(LONGEST, ((int[]) Mods.field(POWERS + "core.Expressions", "TICKS"))[i] + 4);
				play.server = once(() -> Mods.must(POWERS + "core.Expressions", "perform", me.get(), i, 1));
			}
			case "fall" -> fall(play, rest, isPlayer, body);
			case "shove" -> shove(play, rest, body);
			case "getup" -> getUp(play, rest, body);
			case "act" -> act(play, move, rest, isPlayer, body, me);
			case "school" -> school(play, rest);
			case "pose" -> {
				final String in = move.get("from").getAsString().replaceAll("^.*/java/", "").replaceAll("\\.java$", "").replace('/', '.');
				final JsonObject row = FleshTable.row("class", in);
				if (row == null) {
					throw new Cannot("a pose class of its own, and nobody has looked at how it begins: " + in);
				}
				FleshTable.play(play, row, rest, isPlayer, body, me);
			}
			default -> throw new Cannot("no driver for " + family);
		}
		return play;
	}

	/**
	 * A Bedrock clip our code reads for the player's own body: climbs onto and off mounts and ledges by their own pose classes, any
	 * other laid on the finished pose by the same blend the element powers use, whatever power would begin it.
	 */
	private static void playerKeyframes(final Play play, final JsonObject move, final String name, final java.util.function.Supplier<LivingEntity> body, final java.util.function.Supplier<ServerPlayer> me) {
		final int dot = name.indexOf('.');
		final String file = dot < 0 ? name : name.substring(0, dot), clip = name.substring(dot + 1);
		if (!Mods.POWERS) {
			throw new Cannot("only Powers reads this clip");
		}
		if (file.startsWith("player_mount_")) {
			for (Object kind : enums(POWERS + "core.MountClimb$Kind")) {
				if (Names.same((String) Mods.get(kind, "clip"), file)) {
					final int ticks = Math.max(1, Math.round((Float) Mods.get(kind, "seconds") * 20.0F));
					final JsonObject row = com.google.gson.JsonParser.parseString(("{'ticks':" + (ticks + 4) + ",'note':'no mount there','steps':[{'from':0,'to':" + ticks + ",'state':'" + POWERS
						+ "client.MountClimbPose.KEY','value':{'make':'" + POWERS + "client.MountClimbPose$State','with':[{'enum':'" + POWERS + "core.MountClimb$Kind." + ((Enum<?>) kind).name()
						+ "'},'=t/" + ticks + "',{'vec':[0,0,0]},null,0]}}]}").replace('\'', '"')).getAsJsonObject();
					FleshTable.play(play, row, clip, true, body, me);
					return;
				}
			}
			throw new Cannot("no climb plays " + file);
		}
		if (file.startsWith("player_freerun_")) {
			FleshTable.play(play, FleshTable.row("class", POWERS + "client.LedgePose"), clip, true, body, me);
			return;
		}
		play.client = t -> {
			if (t == 0) {
				Force.limbs = Mods.call(POWERS + "client.KeyframeClip", "load", "jaymospowers", file, clip);
				if (Force.limbs == null) {
					throw new Cannot("the game has no clip " + name);
				}
				play.ticks = Math.clamp(Math.round((Float) Mods.on(Force.limbs, "length") * 20.0F) + 3, 10, LONGEST);
				play.note = "the clip laid on the body, not its power cast";
			}
			Force.share = t / Math.max(1.0F, play.ticks - 3.0F);
		};
	}

	private static Object[] enums(final String type) {
		try {
			return Class.forName(type).getEnumConstants();
		} catch (ClassNotFoundException e) {
			throw new Cannot("no " + type);
		}
	}

	private static Step once(final Runnable what) {
		return t -> {
			if (t == 0) {
				what.run();
			}
		};
	}

	private static int index(final String[] names, final String name) {
		for (int i = 0; i < names.length; i++) {
			if (Names.same(names[i], name)) {
				return i;
			}
		}
		throw new Cannot("the game has no " + name);
	}

	// ---- vanilla's states

	private static void state(final Play play, final String name, final boolean isPlayer, final java.util.function.Supplier<LivingEntity> body,
		final java.util.function.Supplier<ServerPlayer> me) {
		switch (name) {
			case "standing" -> play.ticks = 20;
			// (long enough to see its idle clip go round)
			case "idle" -> play.ticks = 60;
			case "walking", "sprinting" -> {
				play.ticks = 40;
				if (isPlayer) {
					play.keys = name.equals("walking") ? new String[] {"forward"} : new String[] {"forward", "sprint"};
				} else {
					play.server = t -> {
						if (body.get() instanceof Mob mob) {
							mob.setSprinting(name.equals("sprinting"));
							if (t % 10 == 0) {
								mob.getNavigation().moveTo(mob.getX(), mob.getY(), mob.getZ() + 8, 1.0);
							}
							if (!mob.getNavigation().isInProgress()) {
								// (one that finds no way: a flier, a swimmer)
								mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ() + 4, 1.0);
							}
						}
					};
				}
			}
			case "crouching" -> {
				play.ticks = 24;
				if (isPlayer) {
					play.keys = new String[] {"sneak"};
				} else {
					play.server = t -> body.get().setPose(Pose.CROUCHING);
				}
			}
			case "dying" -> {
				play.ticks = MOST;
				play.server = once(() -> body.get().kill((ServerLevel) body.get().level()));
			}
			case "hurt" -> {
				play.ticks = 14;
				play.server = once(() -> {
					final LivingEntity it = body.get();
					((ServerLevel) it.level()).broadcastDamageEvent(it, it.damageSources().generic());
				});
			}
			case "sleeping" -> {
				play.ticks = 24;
				play.server = once(() -> {
					final BlockPos at = body.get().blockPosition();
					body.get().level().setBlock(at, Blocks.BED.red().defaultBlockState(), 2);
					body.get().startSleeping(at);
				});
			}
			case "sitting" -> {
				play.ticks = 24;
				play.server = once(() -> {
					if (body.get() instanceof TamableAnimal pet) {
						pet.setInSittingPose(true);
					} else {
						final Entity seat = EntityTypes.INTERACTION.create((ServerLevel) body.get().level(), EntitySpawnReason.COMMAND);
						seat.snapTo(body.get().getX(), body.get().getY() - 0.1, body.get().getZ(), 0.0F, 0.0F);
						body.get().level().addFreshEntity(seat);
						body.get().startRiding(seat, true, false);
					}
				});
			}
			case "swinging" -> {
				play.ticks = 12;
				play.server = once(() -> body.get().swingAndResetAttackStrength(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true));
			}
			case "using_item" -> {
				play.ticks = 24;
				play.server = once(() -> {
					if (body.get().getMainHandItem().isEmpty()) {
						throw new Cannot("nothing held to use");
					}
				});
				if (isPlayer) {
					play.keys = new String[] {"use"};
				} else {
					play.server = once(() -> body.get().startUsingItem(InteractionHand.MAIN_HAND));
				}
			}
			case "spin_attack" -> {
				play.ticks = 20;
				play.server = once(() -> me.get().startAutoSpinAttack(18, 0.0F, me.get().getMainHandItem()));
			}
			default -> {
				final Pose pose;
				try {
					pose = Pose.valueOf(name.toUpperCase(Locale.ROOT));
				} catch (IllegalArgumentException e) {
					throw new Cannot("vanilla has no pose " + name);
				}
				if (isPlayer) {
					throw new Cannot("a player's " + name + " needs its own place (water, the air)");
				}
				play.server = t -> body.get().setPose(pose);
			}
		}
	}

	// ---- clips

	private static GeoAnimatable animatable(final Entity entity) {
		final Object renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
		return entity instanceof GeoAnimatable own ? own : renderer instanceof GeoReplacedEntityRenderer<?, ?, ?> replaced ? replaced.getAnimatable() : null;
	}

	private static void unmoved(final Entity entity) {
		final GeoAnimatable animatable = animatable(entity);
		if (animatable == null) {
			throw new Cannot("not drawn by GeckoLib");
		}
		((Map<?, ?>) Mods.get(animatable.getAnimatableInstanceCache().getManagerForId(entity.getId()), "animationControllers")).clear();
	}

	private static void geo(final Play play, final Entity entity, final String name) {
		final GeoAnimatable animatable = animatable(entity);
		if (animatable == null) {
			throw new Cannot("not drawn by GeckoLib");
		}
		final String stem = name.substring(0, name.indexOf('.')), clip = name.substring(name.indexOf('.') + 1);
		String real = null;
		double length = 0.0;
		for (Map.Entry<?, ?> file : ((Map<?, ?>) cacheOf(GeckoLibResources.getBakedAnimations())).entrySet()) {
			final String path = file.getKey().toString().replaceAll("^.*[/:]", "");
			if (!Names.same(path, stem) && !Names.same(path.replaceAll("\\.animation$", ""), stem)) {
				continue;
			}
			for (Map.Entry<String, com.geckolib.cache.animation.Animation> each : ((com.geckolib.cache.animation.BakedAnimations) file.getValue()).animations().entrySet()) {
				if (Names.same(each.getKey(), clip)) {
					real = each.getKey();
					length = each.getValue().length();
				}
			}
		}
		if (real == null) {
			throw new Cannot("the game has no GeckoLib clip " + name);
		}
		final AnimatableManager<?> manager = animatable.getAnimatableInstanceCache().getManagerForId(entity.getId());
		if (manager.getAnimationControllers().isEmpty()) {
			throw new Cannot("it has no animation controller");
		}
		// (as the game starts a blow: over the first controller's own choice, the others going on as they were)
		final AnimationController<?> first = manager.getAnimationControllers().values().iterator().next();
		first.triggerableAnim("flesh", RawAnimation.begin().thenPlayAndHold(real));
		if (!first.triggerAnimation("flesh")) {
			throw new Cannot("its controller took no clip");
		}
		final int ticks = (int) Math.ceil(length * 20.0);
		play.ticks = Math.clamp(ticks + 4, 16, LONGEST);
		play.note += ticks + 4 > LONGEST ? "first " + LONGEST + " of " + ticks + " ticks" : "";
	}

	private static Object cacheOf(final Object record) {
		for (Field each : record.getClass().getDeclaredFields()) {
			if (Map.class.isAssignableFrom(each.getType())) {
				return Mods.get(record, each.getName());
			}
		}
		throw new IllegalStateException("No map in " + record.getClass());
	}

	private static AnimationDefinition keys(final JsonObject move, final String name) {
		final Class<?> in = type(move);
		final String field = name.substring(name.indexOf('.') + 1);
		for (Field each : in.getDeclaredFields()) {
			if (Modifier.isStatic(each.getModifiers()) && each.getType() == AnimationDefinition.class && Names.same(each.getName(), field)) {
				return (AnimationDefinition) Mods.field(in.getName(), each.getName());
			}
		}
		throw new Cannot("no keyframes " + field + " in " + in.getName());
	}

	/** The class the census read the move from. */
	private static Class<?> type(final JsonObject move) {
		final String from = move.get("from").getAsString(), name = from.replaceAll("^.*/java/", "").replaceAll("\\.java$", "").replace('/', '.');
		try {
			return Class.forName(name);
		} catch (ClassNotFoundException e) {
			throw new Cannot("no class " + name);
		}
	}

	/** One of Powers' own fight clips, held on your body in place of what the swing would show. */
	private static void fight(final Play play, final String name, final boolean isPlayer) {
		final String style = name.substring(0, name.indexOf('.')), clip = name.substring(name.indexOf('.') + 1);
		if (!isPlayer || style.equals("charged_punch") || style.equals("evade")) {
			throw new Cannot("a piece of a " + style + ", not a clip on its own");
		}
		final Object motion = Mods.constant(POWERS + "fight.anim.BodyClips$Motion", clip), of = Mods.constant(POWERS + "fight.Style", style);
		final Object played = ((Map<?, ?>) Mods.get(of, "clips")).get(motion);
		if (played == null) {
			throw new Cannot("no clip " + name);
		}
		fight(play, of, motion, null, played);
	}

	/** One stroke of a school of the east, as its swordsman's body makes it, by yours. */
	private static void school(final Play play, final String name) {
		final Object school = Mods.constant(POWERS + "fight.School", name.substring(0, name.indexOf('.')));
		for (Object each : (java.util.List<?>) Mods.field(POWERS + "fight.School", "STROKES")) {
			if (Mods.get(each, "school") == school && String.valueOf(Mods.get(each, "place")).equals(name.substring(name.indexOf('.') + 1))) {
				final Object move = Mods.get(each, "move");
				fight(play, null, Mods.on(move, "clip"), move, Mods.get(each, "clip"));
				return;
			}
		}
		throw new Cannot("no stroke " + name);
	}

	/** {@code of} null: whatever style what's held is fought with in. */
	private static void fight(final Play play, final Object of, final Object motion, final Object move, final Object played) {
		play.fight = true;
		final int length = Math.round((Float) Mods.on(played, "duration"));
		play.ticks = Math.clamp(length + 3, 10, LONGEST);
		final int[] began = {-1};
		play.client = t -> {
			final LocalPlayer self = Minecraft.getInstance().player;
			final Object anim = Mods.call(POWERS + "client.fight.SwingAnim", "get", self);
			if (Mods.get(anim, "style") == null || of != null && Mods.get(anim, "style") != of) {
				throw new Cannot("what's held is fought with as " + Mods.get(anim, "style"));
			}
			if (began[0] < 0) {
				began[0] = self.tickCount;
			}
			Mods.set(anim, "motion", motion);
			Mods.set(anim, "state", 1);
			Mods.set(anim, "move", move);
			Mods.set(anim, "guard", null);
			Mods.set(anim, "waits", false);
			Mods.set(anim, "blendTicks", 0);
			Mods.set(anim, "rate", 1.0F);
			Mods.set(anim, "ahead", 0.0F);
			// (its last moment held once it's over)
			Mods.set(anim, "started", self.tickCount - Math.min(self.tickCount - began[0], length));
		};
	}

	// ---- falling and getting up

	private static void fall(final Play play, final String name, final boolean isPlayer, final java.util.function.Supplier<LivingEntity> body) {
		play.ticks = MOST;
		switch (name) {
			case "limp", "ragdoll" -> play.server = once(() -> limp(body.get()));
			// (till it has got up, which three seconds seldom show)
			case "limp_up" -> {
				play.ticks = UP_BY;
				final int[] up = new int[1];
				final boolean[] fell = new boolean[1];
				play.server = t -> {
					if (t == 0) {
						limp(body.get());
					}
					final boolean down = Mods.state(body.get()).matches("limp|rising|down|dead");
					fell[0] |= down;
					up[0] = down ? 0 : up[0] + 1;
					play.note = !fell[0] ? "it never went limp" : up[0] == 0 ? "not up again in " + (t + 1) + " ticks" : "";
					if (up[0] == UP_FOR) {
						play.ticks = t + 1;
					}
				};
			}
			case "flop", "keel_over" -> {
				if (isPlayer) {
					throw new Cannot("a player's corpse is its own body");
				}
				play.server = once(() -> body.get().kill((ServerLevel) body.get().level()));
			}
			case "pinned" -> {
				if (isPlayer) {
					throw new Cannot("a player's corpse is its own body");
				}
				final boolean[] done = new boolean[1];
				play.server = once(() -> {
					for (BlockPos p : BlockPos.betweenClosed(body.get().blockPosition().offset(-2, 0, -2), body.get().blockPosition().offset(2, 4, -2))) {
						body.get().level().setBlock(p, Blocks.STONE.defaultBlockState(), 2);
					}
					body.get().kill((ServerLevel) body.get().level());
				});
				play.corpse = (t, it) -> {
					if (!done[0]) {
						done[0] = true;
						Mods.on(it, "pin", 0.0F);
					}
				};
			}
			case "rise_moves" -> play.server = once(() -> rise(body.get()));
			default -> throw new Cannot("a fall that needs its place (a wall, a pinning weapon)");
		}
	}

	/** Pushed back as by a bash that should only stagger; versions without the balance engine only move the body, as they do in play. */
	private static void shove(final Play play, final String name, final java.util.function.Supplier<LivingEntity> body) {
		if (!name.equals("stays_up")) {
			throw new Cannot("no shove called " + name);
		}
		play.ticks = MOST;
		play.server = once(() -> {
			final LivingEntity it = body.get();
			final String balance = KITCHEN + "ragdoll.BalanceShoves";
			it.push(0.0, 0.1, -0.45);
			it.syncVelocity = true;
			if (!Mods.has(balance)) {
				play.note = "no balance engine in this version";
			} else if (!Boolean.TRUE.equals(Mods.call(balance, "shove", it, 0.0, 0.1, -0.45, 0.6, 0.5F, 20))) {
				play.note = "the balance engine leaves this body alone";
			}
		});
	}

	private static void limp(final LivingEntity body) {
		if (body instanceof ServerPlayer player) {
			Mods.must(KITCHEN + "ragdoll.LivingRagdolls", "knock", player, 0.0, 0.25, -0.45);
		} else {
			Mods.must(KITCHEN + "ragdoll.MobRagdolls", "thrown", body, 0.0, 0.25, -0.45);
			if (!Mods.state(body).equals("limp")) {
				throw new Cannot("it never goes limp alive");
			}
		}
	}

	private static void rise(final LivingEntity body) {
		if (!Boolean.TRUE.equals(Mods.call(KITCHEN + "ragdoll.GetUp", "start", body, true, 180.0F))) {
			throw new Cannot("it doesn't get up");
		}
	}

	private static void getUp(final Play play, final String name, final java.util.function.Supplier<LivingEntity> body) {
		final String up = KITCHEN + "ragdoll.GetUp";
		final Object value;
		try {
			value = Mods.field(up, name.toUpperCase(Locale.ROOT));
		} catch (IllegalStateException e) {
			throw new Cannot("no way up called " + name);
		}
		if (name.matches(".*(_ticks|_lands|_wait)")) {
			throw new Cannot("a number of ticks, not a move");
		}
		play.ticks = MOST;
		final int kind = (Integer) value;
		play.server = t -> {
			if (t == 0) {
				rise(body.get());
				if (name.matches("tendrils|octo|nanite|rough_nanite")) {
					Mods.attach(body.get(), up, "RISE", Mods.on(Mods.call(up, "of", body.get()), "lifted", kind, 1.0F));
				}
			} else if (t == 12 && name.matches("stand|guard|low|mid|spring")) {
				if (!(body.get() instanceof ServerPlayer player)) {
					throw new Cannot("only a player picks how to get up");
				}
				if (!Boolean.TRUE.equals(Mods.call(up, "choose", player, kind, 0.0F))) {
					play.note = "the game didn't take the choice at 12 ticks";
				}
			}
		};
	}

	// ---- acts

	private static long started;

	private static void act(final Play play, final JsonObject move, final String rest, final boolean isPlayer, final java.util.function.Supplier<LivingEntity> body,
		final java.util.function.Supplier<ServerPlayer> me) {
		final int dot = rest.lastIndexOf('.');
		final String set = rest.substring(0, dot), name = rest.substring(dot + 1);
		final JsonObject row = set.equals("evade") ? FleshTable.row("class", POWERS + "client.fight.EvadePose") : FleshTable.row("act", set);
		if (row != null) {
			FleshTable.play(play, row, name, isPlayer, body, me);
			return;
		}
		switch (set) {
			case "finishers.kind" -> {
				final String in = POWERS + "core.finisher.Finishers";
				final Object kind = Mods.constant(in + "$Kind", name);
				play.ticks = MOST;
				play.server = once(() -> Mods.must(in, "play", me.get().level(), me.get(), victim(me.get(), 1.3), kind));
				play.note = "on a stand-in foe, which isn't in the dump";
			}
			case "web_executions.move" -> {
				final String in = POWERS + "power.web.WebExecutions";
				final Object kind = Mods.constant(in + "$Move", name);
				play.ticks = MOST;
				play.server = once(() -> Mods.attach(me.get(), in, "EXECUTING", Mods.make(in + "$Execution", ((Enum<?>) kind).ordinal(), me.get().level().getGameTime(),
					victim(me.get(), 1.3).getId(), 1.0F)));
				play.note = "the pose alone: the foe stands still";
			}
			case "crouch_pose.style" -> {
				play.ticks = 24;
				play.keys = new String[] {"sneak"};
				play.note = "the style is what's held decides";
			}
			case "casting.gesture" -> {
				final Object gesture = Mods.constant(KINGDOMS + "Casting$Gesture", name);
				play.ticks = 20;
				play.server = once(() -> Mods.must(KINGDOMS + "Casting", "hands", body.get(), gesture, false));
			}
			case "acrobatics.trick" -> {
				final Object trick = Mods.constant(POWERS + "freerun.moves.Acrobatics$Trick", name);
				play.ticks = 30;
				play.server = once(() -> {
					me.get().teleportTo(me.get().getX(), me.get().getY() + 5.0, me.get().getZ());
					Mods.must(POWERS + "power.web.WebPower", "pose", me.get(), Mods.get(trick, "kind"), 1);
				});
			}
			case "pet_poses.act" -> {
				final String in = POWERS + "client.pets.PetPoses";
				final Object act = Mods.constant(in + "$Act", name);
				play.client = t -> {
					final Object track = ((it.unimi.dsi.fastutil.ints.Int2ObjectMap<?>) Mods.field(in, "TRACKS")).get(body.get().getId());
					if (track == null) {
						throw new Cannot("only cats and wolves have these");
					}
					if (t == 0) {
						started = Minecraft.getInstance().level.getGameTime();
					}
					Mods.set(track, "act", act);
					Mods.set(track, "actFrom", started);
				};
			}
			case "shadowbox.move" -> {
				final Object boxing = Mods.constant(POWERS + "core.Shadowbox$Move", name);
				play.ticks = (Integer) Mods.on(boxing, "ticks") + 4;
				play.server = once(() -> Mods.attach(me.get(), POWERS + "core.Meditate", "STATE",
					Mods.make(POWERS + "core.Meditate$State", me.get().level().getGameTime() - 40, 1, 0, 0, Float.NaN)));
				play.client = t -> {
					Force.boxing = boxing;
					Force.seconds = t / 20.0F;
				};
			}
			case "chats.emote" -> {
				final Object emote = Mods.constant(KINGDOMS + "Chats$Emote", name);
				play.ticks = Math.min(LONGEST, (Integer) Mods.get(emote, "ticks"));
				play.client = t -> {
					if (t == 0) {
						Mods.must(KINGDOMS + "client.TalkPose", "play", Minecraft.getInstance().level.getEntity(body.get().getId()), emote, true);
					}
				};
			}
			case "scene_acts.act" -> {
				final Object act = Mods.constant(KINGDOMS + "SceneActs$Act", name);
				play.ticks = Math.min(LONGEST, (Integer) Mods.get(act, "ticks") + 16);
				play.server = once(() -> Mods.must(KINGDOMS + "SceneActs", "play", body.get(), act, 0));
			}
			case "dog_tricks.trick" -> {
				final Object trick = Mods.constant(KINGDOMS + "world.animals.DogTricks$Trick", name);
				play.server = once(() -> Mods.attach(body.get(), KINGDOMS + "world.animals.DogTricks", "DOING",
					body.get().level().getGameTime() * 16L + ((Enum<?>) trick).ordinal()));
			}
			case "postures.kind" -> {
				final Object kind = Mods.constant(KINGDOMS + "wild.Postures$Kind", name);
				play.server = once(() -> Mods.must(KINGDOMS + "wild.Postures", "hold", body.get(), kind, 60));
			}
			case "guard_stance" -> {
				final Object stance = Mods.constant(POWERS + "fight.GuardStance", name);
				play.ticks = 20;
				play.fight = true;
				play.client = t -> {
					final Object anim = Mods.call(POWERS + "client.fight.SwingAnim", "get", Minecraft.getInstance().player);
					Mods.on(anim, "setGuard", stance, Minecraft.getInstance().player.tickCount);
				};
			}
			case "downed_fight.act" -> throw new Cannot("made only by one who's down");
			default -> own(play, move, set, name, body, me);
		}
	}

	/** A creature's own move: its class takes it in one of the ways our creatures do. */
	private static void own(final Play play, final JsonObject move, final String set, final String name, final java.util.function.Supplier<LivingEntity> body,
		final java.util.function.Supplier<ServerPlayer> me) {
		final Class<?> in = type(move);
		Object constant = null;
		for (Class<?> each : in.isEnum() ? new Class<?>[] {in} : in.getDeclaredClasses()) {
			if (each.isEnum() && (in.isEnum() || Names.snake(each.getSimpleName()).equals(set.substring(set.indexOf('.') + 1)))) {
				constant = Mods.constant(each.getName(), name);
			}
		}
		final Object wanted = constant;
		if (wanted == null || !Entity.class.isAssignableFrom(in)) {
			throw new Cannot("begun only by " + in.getSimpleName() + "'s own doings");
		}
		Method found = null;
		for (String way : new String[] {"start", "begin", "setMove", "setAct", "setState", "setAnimationState", "setMood", "setPose"}) {
			for (Method each : in.getDeclaredMethods()) {
				if (found == null && each.getName().equals(way) && each.getParameterCount() == 1 && each.getParameterTypes()[0].isInstance(wanted) && !Modifier.isStatic(each.getModifiers())) {
					found = each;
				}
			}
		}
		if (found == null) {
			ownWays(play, in, wanted, name, body, me);
			return;
		}
		final String way = found.getName();
		play.ticks = MOST;
		play.server = once(() -> {
			if (!in.isInstance(body.get())) {
				throw new Cannot("not a " + in.getSimpleName());
			}
			Mods.on(body.get(), way, wanted);
		});
	}

	/** Ways that take more than the move, or are the move's own method. */
	private static void ownWays(final Play play, final Class<?> in, final Object wanted, final String name, final java.util.function.Supplier<LivingEntity> body,
		final java.util.function.Supplier<ServerPlayer> me) {
		Method found = null;
		for (Method each : in.getDeclaredMethods()) {
			final boolean takes = each.getParameterCount() > 0 && each.getParameterTypes()[0].isInstance(wanted) && List.of("begin", "start", "act", "pose", "setMood").contains(each.getName());
			final boolean itself = each.getParameterCount() > 0 && Names.snake(each.getName()).equals(name) && each.getParameterTypes()[0] == net.minecraft.server.level.ServerLevel.class;
			if (!Modifier.isStatic(each.getModifiers()) && (takes || found == null && itself)) {
				found = each;
			}
		}
		if (found == null) {
			throw new Cannot(in.getSimpleName() + " has no one way to begin a move");
		}
		final Method way = found;
		way.setAccessible(true);
		play.ticks = MOST;
		play.note = "begun by " + in.getSimpleName() + "." + way.getName() + ", its other numbers made up";
		play.server = once(() -> {
			if (!in.isInstance(body.get())) {
				throw new Cannot("not a " + in.getSimpleName());
			}
			final Object[] with = new Object[way.getParameterCount()];
			int ints = 0;
			for (int i = 0; i < with.length; i++) {
				final Class<?> wants = way.getParameterTypes()[i];
				if (wants.isInstance(wanted)) {
					with[i] = wanted;
				} else if (wants == net.minecraft.server.level.ServerLevel.class) {
					with[i] = me.get().level();
				} else if (wants.isAssignableFrom(ServerPlayer.class)) {
					with[i] = me.get();
				} else if (wants == int.class) {
					// (a pose's first tick and its length; else how long it lasts)
					with[i] = way.getName().equals("pose") && ints++ == 0 ? 0 : 30;
				} else if (wants == boolean.class) {
					with[i] = false;
				} else if (wants == String.class) {
					with[i] = clipOf(wanted);
				} else {
					throw new Cannot(in.getSimpleName() + "." + way.getName() + " wants a " + wants.getSimpleName());
				}
			}
			try {
				way.invoke(body.get(), with);
			} catch (ReflectiveOperationException e) {
				throw new Cannot(in.getSimpleName() + "." + way.getName() + " failed: " + e.getCause());
			}
		});
	}

	/** The clip a move of ours names, if it has such a field. */
	private static String clipOf(final Object move) {
		for (String field : new String[] {"clip", "anim", "animation"}) {
			try {
				return String.valueOf(Mods.get(move, field));
			} catch (IllegalStateException e) {
				// (not this one)
			}
		}
		return null;
	}

	/** Someone to do it to, standing still before {@code me}. */
	static LivingEntity victim(final ServerPlayer me, final double ahead) {
		final Mob foe = EntityTypes.VINDICATOR.create(me.level(), EntitySpawnReason.COMMAND);
		foe.snapTo(me.getX(), me.getY(), me.getZ() + ahead, 180.0F, 0.0F);
		foe.setNoAi(true);
		foe.setSilent(true);
		me.level().addFreshEntity(foe);
		return foe;
	}

	/** {@link Force#boxing}, begun when the move was. */
	public static Object boxingStep(final long ticks) {
		final int length = (Integer) Mods.on(Force.boxing, "ticks");
		return Mods.make(POWERS + "core.Shadowbox$Step", Force.boxing, Math.min(length, Math.round(Force.seconds * 20.0F)), length, -1);
	}
}
