package com.jaymoskingdoms;

import com.google.gson.JsonObject;
import com.jaymoskingdoms.barrow.Revenant;
import com.jaymoskingdoms.barrow.ZombieKnight;
import com.jaymoskingdoms.monsters.Werewolf;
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
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A tale's night watch ({@link TaleWays#vigil}) played out round you: each of its lines may have {@code play}, moves
 * ({@link TaleScenes}) done as that line comes, and those here bring people and creatures on, walk them about, and take
 * them off again. Nothing is taken from you meanwhile: you stand, walk or fight as you like. Andy's picks "Nights that
 * happen around you" and "One new rule at a time" (2026-12-30), after the nights of Vis's mod Lampblack.
 * <p>
 * Whoever is brought on does nothing of their own (they're on a stage, {@link Staging#enter}): where they are is a matter
 * of the clock, as in a cutscene, so nobody is ever late for their line. The moves:
 * <ul>
 * <li>{@code bring} (as, kind, role, count, at, ring, far, how, every, name, female, holds, head): {@code count} of
 * {@code kind}, or one of the tale's own people ({@code role}: they're put back where they were after), come to stand
 * {@code ring} blocks round {@code at}, from {@code far} blocks off. {@code how}: {@code rise} (up out of the ground
 * there, then walking in), {@code walk} or {@code stand}. They're {@code +as} from then on, and with more than one each is
 * {@code +as1}, {@code +as2} too. {@code every}: ticks between one and the next. {@code from}, {@code stand}:
 * two of the tale's places, to come from the one and stand at the other just there, in place of {@code far} and {@code ring}.</li>
 * <li>{@code go} (who, to, ring, pace, spot, came, side, every): they walk, all of them, to {@code ring} blocks from {@code to}; with
 * {@code spot}, back to where each first stood; with {@code came}, to where {@code to} (one brought on) came from; with {@code side}
 * {@code player}, to your side of it.</li>
 * <li>{@code stray} (who, to, far, pace): they walk off {@code far} blocks toward a place, however distant that is.</li>
 * <li>{@code turn} (who, at): they face it (a place, someone, the light), and keep facing it.</li>
 * <li>{@code sink} (who, back, every, here): they go back the way they came and down into the ground, {@code back}wards if it says
 * so; with {@code here}, down where they stand.</li>
 * <li>{@code off} (who): they walk off the way they came, and are gone.</li>
 * <li>{@code fell} (who, at): one of them strikes another who was brought on, dead.</li>
 * <li>{@code guards} (who, at): from now on whoever stands between them and {@code at} is struck, unless they carry a lit
 * lantern ({@link Revenant#keeper}): shown on something else first, always. With {@code near}, whoever comes that near {@code at} at
 * all (blocks), from any side, is struck by the nearest of all who guard it.</li>
 * <li>{@code lamp} (secs): the lantern the watch is kept by burns down and goes out in so many seconds, unless it's fed
 * ({@link Lanterns}: oil, coal, tallow). What comes of it is asked by the lines after: {@code lamp:settled} (fed, or out),
 * {@code lamp:fed}, {@code lamp:out} (out on its stone), {@code lamp:dark} (out, and nobody by it carries one lit),
 * {@code lamp:lit} (not dark), {@code lamp:relit} (it was dark, and there's a light again), {@code lamp:failed} (it was dark, if only for a
 * while). The step's {@code lamp} names the place it stands at, where that isn't the watch's own; any other lit near it when it
 * begins to burn down isn't it, and doesn't do instead.</li>
 * <li>{@code relight}: somebody lights it again, for good. {@code knock} (at): three knocks at the door nearest a place;
 * {@code door} (at, shut): that door opened, or shut.</li>
 * <li>{@code down} (who, secs, lost), {@code up} (who, secs, out): over the lip of the Marlows' well backwards and down the shaft of it
 * ({@link Steading}), and up again: to stand in the mouth of it, or with {@code out} right out of it, beside it. {@code lost}: one of the
 * tale's own who isn't put back after. Where there's no such well, into the ground and out of it.</li>
 * <li>{@code heeds} (who, secs, follows): from now on, as they walk, they stop for whoever stands in their way and look at them, and go on when
 * they've moved; stood in front of for so long, they stay stopped, and {@code stood:<as>} holds; {@code passed:<as>} holds then too, or
 * once they've got where they were going. With {@code follows} they only stop
 * when the one they walk behind does.</li>
 * <li>{@code shake} (who, ticks): doubled over, their bones cracking, as the moon has the cursed; {@code change} (who, into, at_once):
 * into the {@code beast} of it ({@link Werewolf}), a common {@code wolf} that sits, or back to their own {@code self}.</li>
 * <li>{@code nerve} (secs, far): everybody at the watch is to stay where they are now, within so far, for so long: {@code nerve:settled}
 * holds once that's decided, {@code nerve:broke} if anyone didn't. Said beforehand by somebody, always.</li>
 * <li>{@code silence} (ticks): music, wind and the night's sounds all stop.</li>
 * <li>{@code hours}: the night runs on to the morning ({@link Timelapse#hours}), if everybody in the world is at the watch.</li>
 * </ul>
 * {@code light}, wherever a move is aimed, is the lit lantern the watch is kept by. Kept in memory only: if the game stops
 * or everyone leaves, whoever was brought on is gone and the watch begins again from its first line.
 */
public final class NightPlay {
	/** How long one takes to come up out of the ground or go down into it (ticks), and how deep that is (blocks). */
	static final int RISE = 50;
	static final double DEEP = 2.3;
	/** How fast they walk (blocks a tick): the dead don't hurry. */
	static final double PACE = 0.07;
	/** The angle between one and the next round a light (degrees). */
	static final double SPREAD = 48.0;
	/** The lantern a watch is kept by is looked for this near its place (blocks). */
	static final int LIGHT_NEAR = 10, LIGHT_UP = 5;
	/** Standing between the guards and what they guard: how near the line (blocks), when they turn to you and when they strike (ticks). */
	static final double BETWEEN = 0.8, GUARD_REACH = 4.5;
	static final int GUARD_TURNS = 14, GUARD_STRIKES = 34, GUARD_AGAIN = -50;
	static final float GUARD_BLOW = 6.0F;
	/** When a guard's blow lands, from the start of it (ticks). */
	static final int BLOW_LANDS = 11, LORD_LANDS = 22;
	/** A lantern in someone's hand counts for the one on the stone this near it (blocks), and this long after it was last seen there (ticks). */
	static final double CARRIED_NEAR = 6.0;
	static final int CARRIED_FOR = 300;
	/** One of the tale's own this near where they're to stand walks there from where they are (blocks). */
	static final double NEAR_BY = 10.0;
	/** In front of one who stops for that: within this (blocks), and this far to either side of their way. */
	static final double IN_FRONT = 2.6, BESIDE = 1.1;
	/** Nobody of the party this near any more (blocks): whoever was brought on goes. */
	static final double ALONE = 96.0;

	/** One brought on. */
	private static final class Body {
		final String run, as;
		final ServerLevel level;
		Mob mob;
		/** The person inside, while they're changed. */
		@Nullable Mob inside;
		/** Doubled over from when till when. */
		long shakes = Long.MAX_VALUE, shakesTill;
		/** Left where they are when it's over (they were fetched out for it). */
		boolean stays;
		/** One of the tale's own, and where they were before: put back there after. */
		final @Nullable Vec3 home;
		/** Where they came from. */
		final Vec3 from;
		long riseAt = Long.MAX_VALUE, sinkAt = Long.MAX_VALUE, goneAt = Long.MAX_VALUE;
		@Nullable SceneRoute way;
		long wayAt;
		int wayTicks;
		boolean backwards;
		Vec3 stands;
		float yaw;
		@Nullable Entity lookAt;
		@Nullable Vec3 look;
		/** Where they first stood. */
		@Nullable Vec3 spot;
		/** What one of the tale's own had in hand before they were given something for the night: given back after. */
		net.minecraft.world.item.@Nullable ItemStack held;
		/** Not one to be put back where they were: they're lost. */
		boolean lost;
		/** Stops for whoever is in the way: how long they must be stood in front of (ticks; 0: walks on; -1: stops when another does), and how long they have been. */
		int heeds, stood;

		Body(String run, String as, ServerLevel level, Mob mob, @Nullable Vec3 home, Vec3 from) {
			this.run = run;
			this.as = as;
			this.level = level;
			this.mob = mob;
			this.home = home;
			this.from = from;
			this.stands = from;
			this.yaw = mob.getYRot();
		}

		boolean walking(long now) {
			return this.way != null && now >= this.wayAt && now < this.wayAt + this.wayTicks;
		}
	}

	/** Those of {@code run} called {@code as} keep what's at {@code at}; how long each player has stood in their way. */
	private record Guard(String run, String as, ServerLevel level, Vec3 at, double near, Map<UUID, Integer> between) {
	}

	/** Everybody at {@code run}'s watch is to stay where they were ({@code at}) till {@code until}. */
	private static final class Nerve {
		final Map<UUID, Vec3> at = new HashMap<>();
		final long until;
		final double far;
		boolean broke;

		Nerve(long until, double far) {
			this.until = until;
			this.far = far;
		}
	}

	/** Run → what's asked of those at its watch. */
	private static final Map<String, Nerve> NERVES = new HashMap<>();

	/** The lantern of a watch, burning down. */
	private static final class Lamp {
		final ServerLevel level;
		BlockPos at;
		/** When it runs out as things stand, when it would have if it had been left alone, and how long it was given (ticks). */
		long out;
		final long before;
		final int given;
		/** The other lanterns that already stood about, lit or not: only one brought there will do instead of it. */
		final Set<BlockPos> stood;
		boolean burning = true, fed, wasDark, low;
		long flipAt, carried = Long.MIN_VALUE / 2;

		Lamp(ServerLevel level, BlockPos at, long out, long before, int given) {
			this.level = level;
			this.at = at;
			this.out = out;
			this.before = before;
			this.given = given;
			this.stood = lanterns(level, at);
		}

		boolean dark() {
			return !this.burning && this.level.getGameTime() - this.carried > CARRIED_FOR;
		}
	}

	/** Run → the lamp of its watch, once it has begun to burn down. */
	private static final Map<String, Lamp> LAMPS = new HashMap<>();
	private static final List<Body> BODIES = new ArrayList<>();
	private static final List<Guard> GUARDS = new ArrayList<>();
	/** Run → the watch (its step) that has begun, as far as this game knows. */
	private static final Map<String, String> BEGUN = new HashMap<>();
	/** Run → the lantern its watch is kept by. */
	private static final Map<String, BlockPos> LIGHTS = new HashMap<>();

	private NightPlay() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(NightPlay::tick);
		// (nobody is saved as they were on the stage: hidden in a beast, or halfway down a well)
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> List.copyOf(BODIES).forEach(NightPlay::gone));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			NERVES.clear();
			BODIES.clear();
			GUARDS.clear();
			BEGUN.clear();
			LIGHTS.clear();
			LAMPS.clear();
		});
	}

	// ---- the watch ---------------------------------------------------------------------------------------------------------

	/** Whether {@code step}'s watch is played out round you. */
	static boolean played(JsonObject step) {
		return step.has("lines") && step.get("lines").toString().contains("\"play\"");
	}

	/** Whether {@code run}'s watch has begun in this game (or not: it was stopped halfway, and begins again). */
	static boolean begun(Tales.Run run) {
		return run.step.equals(BEGUN.get(run.instance));
	}

	static void begin(Tales.Run run) {
		BEGUN.put(run.instance, run.step);
	}

	/** The watch of {@code instance} is over, or broken off: whoever was brought on for it is gone. */
	static void over(String instance) {
		BEGUN.remove(instance);
		LIGHTS.remove(instance);
		NERVES.remove(instance);
		Lamp lamp = LAMPS.remove(instance);
		if (lamp != null && lamp.level.isLoaded(lamp.at) && Lanterns.burns(lamp.level.getBlockState(lamp.at))) {
			steady(lamp);
			if (!lamp.fed) {
				// (broken off before it ran out: it has what was in it before)
				Lanterns.lasts(lamp.level, lamp.at, Math.max(lamp.before, lamp.level.getGameTime() + Lanterns.TALLOW_TICKS));
			}
		}
		GUARDS.removeIf(g -> g.run.equals(instance));
		for (Body b : List.copyOf(BODIES)) {
			if (b.run.equals(instance)) {
				gone(b);
			}
		}
	}

	/** Where the lantern of {@code step}'s watch stands: its {@code lamp}, or where it's kept. */
	static String lampAt(@Nullable JsonObject step, java.util.function.Predicate<String> facts) {
		String key = step == null ? "" : Tale.pickString(step, "lamp", facts, "");
		return step == null || !key.isEmpty() ? key : Tale.pickString(step, "at", facts, "");
	}

	/** The lit lantern {@code run}'s watch at {@code at} is kept by: the nearest to its place; null if there's none. */
	static @Nullable BlockPos light(ServerLevel level, Tales.Run run, BlockPos at) {
		Lamp lamp = LAMPS.get(run.instance);
		if (lamp != null) {
			return level.isLoaded(lamp.at) && lit(level.getBlockState(lamp.at)) ? lamp.at : null;
		}
		BlockPos known = LIGHTS.get(run.instance);
		if (known != null && level.isLoaded(known) && lit(level.getBlockState(known))) {
			return known;
		}
		BlockPos best = lantern(level, at, Set.of());
		if (best != null) {
			LIGHTS.put(run.instance, best);
		}
		return best;
	}

	/** Whether the lantern at {@code pos} is one a watch is kept by, burning down or out: the townsfolk leave it be ({@link Lamplight}). */
	static boolean keeps(ServerLevel level, BlockPos pos) {
		return !LAMPS.isEmpty() && LAMPS.values().stream().anyMatch(lamp -> lamp.level == level && lamp.at.equals(pos));
	}

	/** Every lantern near {@code at}, lit or not, but the one there. */
	private static Set<BlockPos> lanterns(ServerLevel level, BlockPos at) {
		if (!Loaded.made(level, at.getX() - LIGHT_NEAR, at.getZ() - LIGHT_NEAR, at.getX() + LIGHT_NEAR, at.getZ() + LIGHT_NEAR)) {
			return Set.of();
		}
		Set<BlockPos> out = new HashSet<>();
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-LIGHT_NEAR, -LIGHT_UP, -LIGHT_NEAR), at.offset(LIGHT_NEAR, LIGHT_UP, LIGHT_NEAR))) {
			BlockState state = level.getBlockState(p);
			if (!p.equals(at) && (lit(state) || state.is(Lanterns.BURNT_LANTERN))) {
				out.add(p.immutable());
			}
		}
		return out;
	}

	/** The lit lantern nearest {@code at} that isn't one of {@code but}, or null. */
	private static @Nullable BlockPos lantern(ServerLevel level, BlockPos at, Set<BlockPos> but) {
		if (!Loaded.made(level, at.getX() - LIGHT_NEAR, at.getZ() - LIGHT_NEAR, at.getX() + LIGHT_NEAR, at.getZ() + LIGHT_NEAR)) {
			return null;
		}
		BlockPos best = null;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-LIGHT_NEAR, -LIGHT_UP, -LIGHT_NEAR), at.offset(LIGHT_NEAR, LIGHT_UP, LIGHT_NEAR))) {
			if (lit(level.getBlockState(p)) && (best == null || p.distSqr(at) < best.distSqr(at)) && !but.contains(p)) {
				best = p.immutable();
			}
		}
		return best;
	}

	private static boolean lit(BlockState state) {
		return Lanterns.burns(state) || state.is(net.minecraft.world.level.block.Blocks.SOUL_LANTERN);
	}

	/** Where {@code light} is for a move of {@code run}'s open step: the lantern's flame, or its place if there's no lantern. */
	static @Nullable Vec3 lightAt(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale) {
		JsonObject step = tale.step(run.step);
		String key = lampAt(step, Tales.facts(player, run));
		if (key.isEmpty()) {
			return null;
		}
		BlockPos place = Tales.place(level, run, tale, key), light = light(level, run, place);
		if (light == null) {
			// (it has gone out: where it stood)
			light = LIGHTS.get(run.instance);
		}
		return Vec3.atCenterOf(light != null ? light : Construction.standable(level, place, 4));
	}

	/** One brought on for {@code run} as {@code as} (the first of them, if there are more), or null. */
	static @Nullable Mob body(Tales.Run run, String as) {
		for (Body b : BODIES) {
			if (b.run.equals(run.instance) && named(b, as)) {
				return b.mob;
			}
		}
		return null;
	}

	private static boolean named(Body b, String as) {
		return b.as.equals(as) || b.as.startsWith(as) && b.as.substring(as.length()).chars().allMatch(Character::isDigit);
	}

	/** {@code who} isn't put back where they were when {@code run}'s watch is over: they're lost. */
	static void lose(Tales.Run run, Mob who) {
		for (Body b : BODIES) {
			b.lost |= b.run.equals(run.instance) && b.mob == who;
		}
	}

	private static List<Body> all(Tales.Run run, String who) {
		String as = who.startsWith("+") ? who.substring(1) : who;
		return BODIES.stream().filter(b -> b.run.equals(run.instance) && named(b, as)).toList();
	}

	// ---- the moves ---------------------------------------------------------------------------------------------------------

	/** {@code m}, if it's one of the moves here; false if it's none of them. */
	static boolean move(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject m) {
		String who = Tale.string(m, "who", "");
		long now = level.getGameTime();
		switch (Tale.string(m, "op", "")) {
			case "bring" -> bring(level, player, run, tale, m);
			case "go" -> {
				String key = Tale.string(m, "to", "light");
				List<Body> came = Tale.flag(m, "came") ? all(run, key) : List.of();
				Vec3 to = came.isEmpty() ? aim(level, player, run, tale, key) : came.getFirst().from;
				int after = 0;
				for (Body b : all(run, who)) {
					Vec3 spot = Tale.flag(m, "spot") && b.spot != null ? b.spot : to == null ? null : round(level, to,
						Tale.string(m, "side", "").equals("player") ? player.position() : where(b, now), Tale.decimal(m, "ring", 1.6));
					if (spot != null) {
						walk(b, spot, now + after, Tale.decimal(m, "pace", PACE), false);
					}
					after += Tale.number(m, "every", 0);
				}
			}
			case "stray" -> {
				BlockPos far = Tales.place(level, run, tale, Tale.string(m, "to", "home"));
				for (Body b : all(run, who)) {
					Vec3 from = where(b, now), way = Vec3.atCenterOf(far).subtract(from).multiply(1.0, 0.0, 1.0);
					way = way.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : way.normalize();
					walk(b, floor(level, from.add(way.scale(Tale.decimal(m, "far", 20.0)))), now, Tale.decimal(m, "pace", PACE), false);
				}
			}
			case "turn" -> {
				String key = Tale.string(m, "at", "light");
				boolean place = key.equals("home") || tale.place(key) != null;
				Vec3 at = place ? null : aim(level, player, run, tale, key);
				Entity on = place || key.equals("light") ? null : TaleScenes.who(level, player, run, key);
				for (Body b : all(run, who)) {
					// (a place may be far off, its ground not even loaded: that way, level with their eyes)
					Vec3 far = place ? Vec3.atCenterOf(Tales.place(level, run, tale, key)).subtract(b.stands).multiply(1.0, 0.0, 1.0) : Vec3.ZERO;
					b.look = place ? b.stands.add(far.normalize().scale(40.0)).add(0.0, b.mob.getEyeHeight(), 0.0) : at;
					b.lookAt = on;
				}
			}
			case "sink", "off" -> {
				boolean sinks = Tale.string(m, "op", "").equals("sink");
				int after = 0;
				for (Body b : all(run, who)) {
					walk(b, Tale.flag(m, "here") ? where(b, now) : b.from, now + after, sinks ? PACE : Tale.decimal(m, "pace", 0.12), Tale.flag(m, "back"));
					long there = b.wayAt + b.wayTicks;
					if (sinks) {
						b.sinkAt = there;
						b.goneAt = there + RISE;
					} else {
						b.goneAt = there;
					}
					after += Tale.number(m, "every", 20);
				}
				// (once one of them goes, none strikes any more)
				String as = (who.startsWith("+") ? who.substring(1) : who).replaceAll("\\d+$", "");
				GUARDS.removeIf(g -> g.run.equals(run.instance) && g.as.equals(as));
			}
			case "down", "up" -> {
				Steading.Farm farm = Steading.of(level, BlockPos.of(run.home));
				boolean down = Tale.string(m, "op", "").equals("down");
				for (Body b : all(run, who)) {
					b.lost |= Tale.flag(m, "lost");
					int ticks = Math.max(20, Tale.number(m, "secs", 10) * 20);
					if (farm == null || !farm.stands() || where(b, now).distanceToSqr(Vec3.atCenterOf(farm.at())) > ALONE * ALONE) {
						// (no well was ever sunk here: into the ground, and out)
						if (down) {
							b.sinkAt = now;
						} else {
							b.riseAt = now;
							b.sinkAt = Long.MAX_VALUE;
						}
						continue;
					}
					shaft(b, farm, down, Tale.flag(m, "out"), now, ticks);
				}
			}
			case "shake" -> all(run, who).forEach(b -> {
				GroundSeats.standUp(b.mob);
				b.shakes = now;
				b.shakesTill = now + Tale.number(m, "ticks", 160);
			});
			case "change" -> all(run, who).forEach(b -> change(b, Tale.string(m, "into", "beast"), Tale.flag(m, "at_once")));
			case "nerve" -> {
				Nerve nerve = new Nerve(now + Tale.number(m, "secs", 8) * 20L, Tale.decimal(m, "far", 2.0));
				for (ServerPlayer p : Tales.sharers(player, run)) {
					if (p.level() == level && p.distanceToSqr(player) < 24.0 * 24.0) {
						nerve.at.put(p.getUUID(), p.position());
					}
				}
				NERVES.put(run.instance, nerve);
			}
			case "heeds" -> all(run, who).forEach(b -> {
				b.heeds = Tale.flag(m, "follows") ? -1 : Tale.number(m, "secs", 8) * 20;
				b.stood = 0;
			});
			case "fell" -> {
				List<Body> hands = all(run, who), prey = all(run, Tale.string(m, "at", ""));
				if (!hands.isEmpty() && !prey.isEmpty()) {
					Body struck = prey.getFirst();
					Body by = hands.stream().min(java.util.Comparator.comparingDouble(b -> b.mob.distanceToSqr(struck.mob))).orElseThrow();
					ErrandScenes.later(level, hew(by), () -> {
						if (BODIES.remove(struck)) {
							Staging.exit(struck.mob);
							struck.mob.hurtServer(level, level.damageSources().mobAttack(by.mob), 1000.0F);
						}
					});
				}
			}
			case "guards" -> {
				Vec3 at = aim(level, player, run, tale, Tale.string(m, "at", "light"));
				if (at != null) {
					GUARDS.add(new Guard(run.instance, who.startsWith("+") ? who.substring(1) : who, level, at, Tale.decimal(m, "near", 0.0), new HashMap<>()));
				}
			}
			case "silence" -> {
				for (ServerPlayer p : Tales.sharers(player, run)) {
					ErrandsAfield.film(p, ErrandsAfield.Film.SILENCE, null, Vec3.ZERO, Tale.number(m, "ticks", 60));
				}
			}
			case "lamp" -> lamp(level, run, tale, player, Tale.number(m, "secs", 60) * 20);
			case "relight" -> relight(level, run);
			case "knock", "door" -> {
				Vec3 at = aim(level, player, run, tale, Tale.string(m, "at", "home"));
				if (at != null && Tale.string(m, "op", "").equals("knock")) {
					knock(level, at);
				} else if (at != null) {
					BlockPos door = door(level, at);
					if (door != null && level.getBlockState(door).getBlock() instanceof DoorBlock d) {
						d.setOpen(null, level, level.getBlockState(door), door, !Tale.flag(m, "shut"));
					}
				}
			}
			case "hours" -> Timelapse.hours(level, Tales.sharers(player, run));
			default -> {
				return false;
			}
		}
		return true;
	}

	private static @Nullable Vec3 aim(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, String key) {
		return TaleScenes.where(level, player, run, tale, key);
	}

	private static void bring(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject m) {
		Vec3 at = aim(level, player, run, tale, Tale.string(m, "at", "light"));
		if (at == null) {
			return;
		}
		String as = Tale.string(m, "as", Tale.string(m, "role", "one")), how = Tale.string(m, "how", "walk");
		int count = Mth.clamp(Tale.number(m, "count", 1), 1, 8), every = Tale.number(m, "every", 30);
		double ring = Tale.decimal(m, "ring", 2.4), far = Tale.decimal(m, "far", 6.0);
		// (they come from the far side of it, so what's between you and them is the light)
		Vec3 off = at.subtract(player.position()).multiply(1.0, 0.0, 1.0);
		double middle = off.lengthSqr() < 0.04 ? 0.0 : Mth.atan2(off.z, off.x);
		middle += Math.toRadians(Tale.decimal(m, "side", 0.0));
		long now = level.getGameTime();
		for (int i = 0; i < count; i++) {
			double angle = middle + Math.toRadians((i - (count - 1) / 2.0) * SPREAD);
			Vec3 way = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
			Vec3 spot = floor(level, at.add(way.scale(ring))), from = floor(level, at.add(way.scale(Math.max(ring, far))));
			Vec3 stand = spot(level, run, tale, m, "stand"), comes = spot(level, run, tale, m, "from");
			spot = stand != null ? stand : spot;
			String role = Tale.string(m, "role", "");
			Mob mob = !role.isEmpty() && TaleScenes.who(level, player, run, role) instanceof Mob own && own.isAlive() ? own : null;
			boolean fetched = mob != null && TaleCast.away(mob);
			if (fetched) {
				// (not about at this hour: out for this, and in again after)
				TaleCast.back(mob);
			}
			Vec3 home = mob == null ? null : mob.position();
			if (comes != null) {
				from = comes;
			} else if (stand != null && how.equals("stand")) {
				from = stand;
			} else if (home != null && !fetched && how.equals("walk") && home.distanceToSqr(spot) < NEAR_BY * NEAR_BY) {
				// (here already: from where they are)
				from = home;
			}
			boolean theirs = mob != null;
			if (mob == null) {
				mob = made(level, run, m, role, from);
			}
			if (mob == null) {
				JaymosKingdoms.LOGGER.warn("Tale {}: nobody to bring on as {}", run.tale, as);
				return;
			}
			Body b = new Body(run.instance, count == 1 ? as : as + (i + 1), level, mob, home, from);
			b.yaw = facing(from, at);
			b.look = at;
			b.spot = spot;
			b.stays = fetched;
			if (theirs && m.has("holds")) {
				b.held = mob.getMainHandItem().copy();
			}
			dress(mob, m);
			long begins = now + (long)i * every;
			switch (how) {
				case "rise" -> {
					b.riseAt = begins;
					walk(b, spot, begins + RISE, PACE, false);
				}
				case "stand" -> b.stands = spot;
				default -> walk(b, spot, begins, Tale.decimal(m, "pace", 0.13), false);
			}
			Staging.enter(mob, home == null);
			BODIES.add(b);
			stand(b, now);
		}
	}

	/** Whether those at {@code run}'s watch have stayed where they were ({@code settled}, {@code held}, {@code broke}: the {@code nerve:} conditions). */
	static boolean nerve(ServerLevel level, Tales.Run run, String what) {
		Nerve n = NERVES.get(run.instance);
		boolean over = n != null && (n.broke || level.getGameTime() >= n.until);
		return switch (what) {
			case "broke" -> n != null && n.broke;
			case "held" -> over && !n.broke;
			default -> n == null || over;
		};
	}

	private static void nerves(MinecraftServer server) {
		for (Nerve n : NERVES.values()) {
			if (n.broke || Factions.level(server).getGameTime() >= n.until) {
				continue;
			}
			for (Map.Entry<UUID, Vec3> e : n.at.entrySet()) {
				ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
				n.broke |= p != null && p.position().subtract(e.getValue()).horizontalDistanceSqr() > n.far * n.far;
			}
		}
	}

	/** {@code b} changed: the person hidden inside it, and it stood where they are; or the person again. */
	private static void change(Body b, String into, boolean atOnce) {
		Mob person = b.inside != null ? b.inside : b.mob;
		b.shakes = Long.MAX_VALUE;
		GroundSeats.standUp(b.mob);
		if (into.equals("self")) {
			if (b.mob instanceof Werewolf w && !atOnce) {
				// (it goes back the way it came: they're themselves again when it's done)
				w.changeBack();
			} else {
				self(b);
			}
			return;
		}
		Mob beast;
		if (into.equals("wolf")) {
			net.minecraft.world.entity.animal.wolf.Wolf wolf = net.minecraft.world.entity.EntityTypes.WOLF.create(b.level, EntitySpawnReason.EVENT);
			if (wolf != null) {
				wolf.setInSittingPose(true);
			}
			beast = wolf;
		} else {
			beast = Lycans.beast(b.level, person, new Lycans.Curse(2, 0.96F, 0, -1L, 0, false));
		}
		if (beast == null) {
			return;
		}
		beast.snapTo(b.mob.getX(), b.mob.getY(), b.mob.getZ(), b.yaw, 0.0F);
		beast.setPermanentlyInvulnerable(true);
		beast.setPersistenceRequired();
		b.level.addFreshEntity(beast);
		if (beast instanceof Werewolf w) {
			// (only once it's in the world: one that comes in with somebody inside it is taken for a night cut short)
			w.curse(person.getUUID(), 0, Lycans.look(person), Lycans.clothes(person));
			w.setLean(true);
			for (int i = 0; atOnce && w.change() != 0 && i < 200; i++) {
				w.stepChange();
			}
		}
		Staging.enter(beast, true);
		if (b.inside != null) {
			Staging.exit(b.mob);
			McaCompat.vanish(b.mob);
		}
		if (!atOnce) {
			Lycans.tearFx(b.level, person);
		}
		b.inside = person;
		b.mob = beast;
		person.setInvisible(true);
		person.setNoGravity(true);
	}

	/** The person inside {@code b} again, where it stands. */
	private static void self(Body b) {
		if (b.inside == null) {
			return;
		}
		Mob beast = b.mob;
		b.mob = b.inside;
		b.inside = null;
		b.mob.setInvisible(false);
		b.mob.setNoGravity(false);
		b.mob.snapTo(beast.getX(), beast.getY(), beast.getZ(), b.yaw, 0.0F);
		b.level.sendParticles(ParticleTypes.LARGE_SMOKE, beast.getX(), beast.getY() + 0.6, beast.getZ(), 12, 0.3, 0.4, 0.3, 0.02);
		Staging.exit(beast);
		McaCompat.vanish(beast);
	}

	/** Over the edge of {@code farm}'s well and down it, or up it and (with {@code out}) over the edge, in {@code ticks}. */
	private static void shaft(Body b, Steading.Farm farm, boolean down, boolean out, long now, int ticks) {
		Vec3 lip = Vec3.atBottomCenterOf(Steading.mark(farm, "lip")), mouth = Vec3.atBottomCenterOf(Steading.mark(farm, "mouth"));
		Vec3 deep = Vec3.atBottomCenterOf(Steading.mark(farm, "deep")), beside = Vec3.atBottomCenterOf(Steading.mark(farm, "lip").offset(1, -1, 0));
		// (hung close to the edge of it, not out in the middle)
		double hang = mouth.x + 0.15;
		List<Vec3> way = new ArrayList<>();
		way.add(where(b, now));
		if (down) {
			if (way.getFirst().y > lip.y - 1.5 && way.getFirst().x > lip.x) {
				way.add(beside);
				way.add(new Vec3(beside.x - 0.3, lip.y, beside.z));
				way.add(lip);
			}
			way.add(new Vec3(hang, way.size() > 1 ? lip.y : way.getFirst().y, mouth.z));
			way.add(new Vec3(hang, deep.y, deep.z));
		} else if (out) {
			way.add(new Vec3(hang, lip.y, mouth.z));
			way.add(lip);
			way.add(new Vec3(beside.x - 0.3, lip.y, beside.z));
			way.add(beside);
		} else {
			way.add(new Vec3(hang, mouth.y, mouth.z));
		}
		b.way = SceneRoute.of(way.stream().map(v -> new double[] {v.x, v.y, v.z}).toList());
		b.wayAt = now;
		b.wayTicks = ticks;
		b.heeds = 0;
		// (they face out of it, the house way, going down and coming up)
		b.backwards = true;
		b.stands = way.getLast();
	}

	/** One of the tale's places {@code m} names in {@code field}, just there; null if it names none. */
	private static @Nullable Vec3 spot(ServerLevel level, Tales.Run run, Tale tale, JsonObject m, String field) {
		String key = Tale.string(m, field, "");
		return key.isEmpty() || tale.place(key) == null ? null : Vec3.atBottomCenterOf(Tales.place(level, run, tale, key));
	}

	/** Somebody or something new for {@code m}, in the world at {@code at}. */
	private static @Nullable Mob made(ServerLevel level, Tales.Run run, JsonObject m, String role, Vec3 at) {
		Identifier id = Identifier.tryParse(Tale.string(m, "kind", ""));
		EntityType<?> type = Tale.string(m, "kind", "").isEmpty() || id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
		Mob mob;
		if (type == null) {
			String name = role.isEmpty() ? Tale.string(m, "name", "") : run.names.getOrDefault(role, "");
			mob = McaCompat.talePerson(level, at, null, m.has("female") ? (Boolean)Tale.flag(m, "female") : null, name, false);
		} else {
			Entity e = type.create(level, EntitySpawnReason.EVENT);
			if (!(e instanceof Mob made)) {
				return null;
			}
			mob = made;
			mob.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
			mob.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(at)), EntitySpawnReason.EVENT, null);
			// (stood where they begin before anyone sees them)
			mob.setPos(at.x, at.y - (Tale.string(m, "how", "").equals("rise") ? DEEP : 0.0), at.z);
			String name = run.names.getOrDefault(role, Tale.string(m, "name", ""));
			if (!name.isEmpty()) {
				mob.setCustomName(net.minecraft.network.chat.Component.literal(name));
			}
			level.addFreshEntity(mob);
		}
		if (mob != null) {
			mob.setPersistenceRequired();
			if (m.has("head")) {
				mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(TaleScenes.item(Tale.string(m, "head", ""))));
			}
		}
		return mob;
	}

	/** What {@code m} has them carry. */
	private static void dress(Mob mob, JsonObject m) {
		if (m.has("holds")) {
			mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(TaleScenes.item(Tale.string(m, "holds", ""))));
		}
	}

	/** The spot {@code ring} blocks from {@code to}, on the side {@code from} is. */
	private static Vec3 round(ServerLevel level, Vec3 to, Vec3 from, double ring) {
		Vec3 off = from.subtract(to).multiply(1.0, 0.0, 1.0);
		return floor(level, off.lengthSqr() < 0.01 ? to : to.add(off.normalize().scale(ring)));
	}

	/** {@code at}, on the ground there; the nearest ground that will do if there's none. */
	static Vec3 floor(ServerLevel level, Vec3 at) {
		SceneRoute.Ground ground = Staging.ground(level);
		int x = Mth.floor(at.x), z = Mth.floor(at.z);
		for (int dy : new int[] {0, -1, 1, -2, 2, -3, 3}) {
			double floor = ground.floor(x, Mth.floor(at.y) + dy, z);
			if (!Double.isNaN(floor)) {
				return new Vec3(at.x, floor, at.z);
			}
		}
		return Vec3.atBottomCenterOf(Construction.standable(level, BlockPos.containing(at), 3));
	}

	private static float facing(Vec3 from, Vec3 to) {
		return (float)(Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90.0F;
	}

	private static void walk(Body b, Vec3 to, long at, double pace, boolean backwards) {
		Vec3 from = where(b, b.level.getGameTime());
		GroundSeats.standUp(b.mob);
		SceneRoute way = SceneRoute.find(Staging.ground(b.level), from.x, from.y, from.z, to.x, to.y, to.z);
		if (way == null) {
			// (no way on foot: straight there, over the ground, through whatever stands on it; they're dead, or it's a bush)
			List<double[]> steps = new ArrayList<>();
			steps.add(new double[] {from.x, from.y, from.z});
			int legs = Math.min(64, Mth.floor(Math.sqrt(to.subtract(from).multiply(1.0, 0.0, 1.0).lengthSqr()) / 1.5));
			for (int i = 1; i < legs; i++) {
				Vec3 leg = from.lerp(to, (double)i / legs);
				Vec3 on = floor(b.level, new Vec3(leg.x, steps.getLast()[1] + 0.01, leg.z));
				if (on.distanceToSqr(leg.x, on.y, leg.z) < 0.01 && Math.abs(on.y - steps.getLast()[1]) < 3.5) {
					steps.add(new double[] {on.x, on.y, on.z});
				}
			}
			steps.add(new double[] {to.x, to.y, to.z});
			way = SceneRoute.of(steps);
		}
		b.way = way;
		b.wayAt = at;
		b.wayTicks = Math.max(1, Mth.ceil(way.length() / Math.max(0.02, pace)));
		b.backwards = backwards;
		b.stands = to;
	}

	/** Its blow: the knights' own hew, their lord's cleave, or a swing of the arm. How long till it lands (ticks). */
	private static int hew(Body b) {
		if (b.mob instanceof ZombieKnight knight) {
			knight.hew();
		} else if (b.mob instanceof Revenant lord) {
			lord.hew();
			return LORD_LANDS;
		} else {
			b.mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
		return BLOW_LANDS;
	}

	// ---- the lamp ----------------------------------------------------------------------------------------------------------

	/** The lantern {@code run}'s watch is kept by has {@code ticks} left in it. */
	private static void lamp(ServerLevel level, Tales.Run run, Tale tale, ServerPlayer player, int ticks) {
		JsonObject step = tale.step(run.step);
		BlockPos place = Tales.place(level, run, tale, lampAt(step, Tales.facts(player, run)));
		BlockPos at = light(level, run, place);
		long now = level.getGameTime();
		if (at == null) {
			// (taken away already)
			Lamp lamp = new Lamp(level, LIGHTS.getOrDefault(run.instance, place), now, now, ticks);
			went(lamp);
			LAMPS.put(run.instance, lamp);
			return;
		}
		if (!Lanterns.burns(level.getBlockState(at))) {
			// (a soul lantern never burns down)
			Lamp lamp = new Lamp(level, at, Long.MAX_VALUE, Long.MAX_VALUE, ticks);
			lamp.fed = true;
			LAMPS.put(run.instance, lamp);
			return;
		}
		Lamp lamp = new Lamp(level, at, now + ticks, Lanterns.end(level, at), ticks);
		Lanterns.lasts(level, at, lamp.out);
		LAMPS.put(run.instance, lamp);
	}

	/** Somebody has lit {@code run}'s lamp again (or set another where it stood), and it lasts. */
	private static void relight(ServerLevel level, Tales.Run run) {
		Lamp lamp = LAMPS.get(run.instance);
		if (lamp == null || !level.isLoaded(lamp.at) || lit(level.getBlockState(lamp.at))) {
			return;
		}
		BlockState state = level.getBlockState(lamp.at);
		if (state.is(Lanterns.BURNT_LANTERN)) {
			Lanterns.relight(level, lamp.at, state);
		} else if (Lanterns.burns(state)) {
			Lanterns.unsnuff(level, lamp.at, state);
		} else if (state.canBeReplaced()) {
			level.setBlockAndUpdate(lamp.at, net.minecraft.world.level.block.Blocks.LANTERN.defaultBlockState());
		} else {
			return;
		}
		Lanterns.lasts(level, lamp.at, level.getGameTime() + Lanterns.KEPT_FILL);
		lamp.burning = lamp.fed = true;
		level.playSound(null, lamp.at, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.6F, 0.8F);
		level.sendParticles(ParticleTypes.SMALL_FLAME, lamp.at.getX() + 0.5, lamp.at.getY() + 0.4, lamp.at.getZ() + 0.5, 4, 0.05, 0.05, 0.05, 0.01);
	}

	/** The lower half of the door nearest {@code at}, or null. */
	private static @Nullable BlockPos door(ServerLevel level, Vec3 at) {
		BlockPos mid = BlockPos.containing(at), best = null;
		for (BlockPos p : BlockPos.betweenClosed(mid.offset(-3, -2, -3), mid.offset(3, 1, 3))) {
			BlockState s = level.getBlockState(p);
			if (s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && (best == null || p.distSqr(mid) < best.distSqr(mid))) {
				best = p.immutable();
			}
		}
		return best;
	}

	/** Three knocks at the door nearest {@code at}, slow. */
	private static void knock(ServerLevel level, Vec3 at) {
		BlockPos door = door(level, at);
		Vec3 on = door == null ? at : Vec3.atCenterOf(door);
		for (int i = 0; i < 3; i++) {
			ErrandScenes.later(level, 1 + i * 16, () -> {
				level.playSound(null, on.x, on.y, on.z, SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, 1.6F, 0.7F);
				if (door != null) {
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(door)), on.x, on.y + 0.5, on.z, 3, 0.1, 0.1, 0.1, 0.02);
				}
			});
		}
	}

	/** Whether the lamp of {@code run}'s watch is {@code what} (the {@code lamp:} conditions); with none burning down, it's lit and that's all. */
	static boolean lamp(Tales.Run run, String what) {
		Lamp lamp = LAMPS.get(run.instance);
		return switch (what) {
			case "lit" -> lamp == null || !lamp.dark();
			case "dark" -> lamp != null && lamp.dark();
			case "out" -> lamp != null && !lamp.burning;
			case "fed" -> lamp != null && lamp.fed;
			case "relit" -> lamp != null && lamp.wasDark && !lamp.dark();
			case "failed" -> lamp != null && lamp.wasDark;
			case "settled" -> lamp == null || lamp.fed || !lamp.burning;
			default -> false;
		};
	}

	/** It has gone out: whoever stands by it with a lantern lit has the light now. */
	private static void went(Lamp lamp) {
		lamp.burning = false;
		lamp.carried = Long.MIN_VALUE / 2;
		carried(lamp);
		lamp.wasDark |= lamp.dark();
	}

	private static void carried(Lamp lamp) {
		Vec3 at = Vec3.atCenterOf(lamp.at);
		if (lamp.level.players().stream().anyMatch(p -> p.isAlive() && !p.isSpectator() && p.position().distanceToSqr(at) < CARRIED_NEAR * CARRIED_NEAR && Revenant.carries(p))) {
			lamp.carried = lamp.level.getGameTime();
		}
	}

	/** It burns steady again. */
	private static void steady(Lamp lamp) {
		BlockState state = lamp.level.getBlockState(lamp.at);
		if (state.is(GutteringLamps.LANTERN)) {
			lamp.level.setBlockAndUpdate(lamp.at, as(net.minecraft.world.level.block.Blocks.LANTERN.defaultBlockState(), state));
		}
	}

	private static BlockState as(BlockState lantern, BlockState was) {
		return lantern.setValue(LanternBlock.HANGING, was.getValue(LanternBlock.HANGING)).setValue(LanternBlock.WATERLOGGED, was.getValue(LanternBlock.WATERLOGGED));
	}

	private static void burn(String run, Lamp lamp) {
		ServerLevel level = lamp.level;
		if (!level.isLoaded(lamp.at)) {
			return;
		}
		long now = level.getGameTime();
		BlockState state = level.getBlockState(lamp.at);
		if (lamp.burning && !lit(state)) {
			// (snuffed, or taken away)
			went(lamp);
		} else if (!lamp.burning && lit(state)) {
			lamp.burning = true;
			if (Lanterns.burns(state) && Lanterns.end(level, lamp.at) - now <= lamp.given) {
				// (only lit again, on what little it had)
				lamp.out = Lanterns.end(level, lamp.at);
			}
		}
		if (!lamp.burning) {
			if (now % 10 == 0) {
				carried(lamp);
				lamp.wasDark |= lamp.dark();
				BlockPos other = lantern(level, lamp.at, lamp.stood);
				if (other != null) {
					// (another one set down there does as well)
					lamp.at = other;
					lamp.burning = true;
					lamp.fed = true;
					LIGHTS.put(run, other);
				}
			}
			return;
		}
		if (lamp.fed || !Lanterns.burns(state)) {
			return;
		}
		long end = Lanterns.end(level, lamp.at);
		if (end > lamp.out + 20) {
			lamp.fed = true;
			steady(lamp);
			return;
		}
		if (now >= end) {
			Lanterns.goOut(level, lamp.at, state);
			went(lamp);
			return;
		}
		if (now >= lamp.flipAt) {
			// (it gutters, oftener and longer the less there is in it)
			float left = Mth.clamp((end - now) / (float)Math.max(1, lamp.given), 0.0F, 1.0F);
			lamp.low = !lamp.low;
			lamp.flipAt = now + (lamp.low ? 3 + Math.round((1.0F - left) * 16.0F) : 6 + Math.round(left * 60.0F)) + level.getRandom().nextInt(5);
			level.setBlockAndUpdate(lamp.at, as(GutteringLamps.LANTERN.defaultBlockState().setValue(GutteringLamps.LIT, !lamp.low), state));
			if (lamp.low) {
				level.playSound(null, lamp.at, SoundEvents.CANDLE_AMBIENT, SoundSource.BLOCKS, 1.6F, 0.7F);
			}
		}
	}

	// ---- the clock ---------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		LAMPS.forEach(NightPlay::burn);
		nerves(server);
		if (BODIES.isEmpty() && GUARDS.isEmpty()) {
			return;
		}
		Set<String> left = new HashSet<>();
		for (Iterator<Body> it = BODIES.iterator(); it.hasNext();) {
			Body b = it.next();
			long now = b.level.getGameTime();
			if (b.mob.isRemoved()) {
				it.remove();
				Staging.exit(b.mob);
				continue;
			}
			if (now % 40 == 0 && b.level.players().stream().noneMatch(p -> p.distanceToSqr(b.mob) < ALONE * ALONE)) {
				left.add(b.run);
			}
			stand(b, now);
		}
		for (Body b : List.copyOf(BODIES)) {
			if (b.level.getGameTime() >= b.goneAt) {
				gone(b);
			}
		}
		left.forEach(NightPlay::over);
		for (Guard g : List.copyOf(GUARDS)) {
			guard(g);
		}
	}

	/** Where {@code b} is at {@code now}, on the ground. */
	private static Vec3 where(Body b, long now) {
		if (b.way == null) {
			return b.stands;
		}
		double[] p = b.way.at(b.way.length() * SceneTrack.gone(now - b.wayAt, b.wayTicks));
		return new Vec3(p[0], p[1], p[2]);
	}

	/** How deep in the ground {@code b} is at {@code now} (blocks). */
	private static double sunk(Body b, long now) {
		double up = b.riseAt == Long.MAX_VALUE ? 1.0 : Mth.clamp((now - b.riseAt) / (double)RISE, 0.0, 1.0);
		double down = now < b.sinkAt ? 0.0 : Mth.clamp((now - b.sinkAt) / (double)RISE, 0.0, 1.0);
		return DEEP * Math.max(1.0 - up * up * (3.0 - 2.0 * up), down * down * (3.0 - 2.0 * down));
	}

	/** Whether somebody of the watch stands in {@code b}'s way as they walk: the nearest, within {@link #IN_FRONT} and ahead of them. */
	private static @Nullable ServerPlayer ahead(Body b, long now) {
		Vec3 at = where(b, now), on = where(b, now + 20).subtract(at).multiply(1.0, 0.0, 1.0);
		if (on.lengthSqr() < 1.0E-4) {
			return null;
		}
		Vec3 way = on.normalize();
		ServerPlayer best = null;
		for (ServerPlayer p : b.level.players()) {
			Vec3 off = p.position().subtract(at);
			Vec3 flat = off.multiply(1.0, 0.0, 1.0);
			if (p.isAlive() && !p.isSpectator() && Math.abs(off.y) < 2.5 && flat.lengthSqr() < IN_FRONT * IN_FRONT && flat.dot(way) > 0.3
				&& flat.subtract(way.scale(flat.dot(way))).lengthSqr() < BESIDE * BESIDE && (best == null || p.distanceToSqr(at) < best.distanceToSqr(at))) {
				best = p;
			}
		}
		return best;
	}

	/** Whether the one brought on for {@code run} as {@code as} is where they were walking to, or has been stopped for good (the {@code passed:} conditions). */
	static boolean passed(Tales.Run run, String as) {
		return stood(run, as) || BODIES.stream().noneMatch(b -> b.run.equals(run.instance) && named(b, as) && b.walking(b.level.getGameTime()));
	}

	/** Whether the one brought on for {@code run} as {@code as} has been stood in front of long enough (the {@code stood:} conditions). */
	static boolean stood(Tales.Run run, String as) {
		return BODIES.stream().anyMatch(b -> b.run.equals(run.instance) && named(b, as) && b.heeds > 0 && b.stood >= b.heeds);
	}

	/** {@code b} put where the clock has them. */
	private static void stand(Body b, long now) {
		if (b.heeds > 0 && b.walking(now)) {
			ServerPlayer p = b.stood >= b.heeds ? null : ahead(b, now);
			if (p != null) {
				if (b.stood == 0) {
					b.lookAt = p;
				}
				b.stood++;
			} else if (b.stood < b.heeds) {
				b.stood = Math.max(0, b.stood - 2);
			}
			if (p != null || b.stood >= b.heeds) {
				// (stopped: the clock of their walk stops with them, and whoever walks behind them)
				b.wayAt++;
				for (Body with : BODIES) {
					if (with != b && with.run.equals(b.run) && with.way != null && now < with.wayAt + with.wayTicks && with.heeds < 0) {
						with.wayAt++;
					}
				}
			}
		}
		Vec3 at = where(b, now);
		double sunk = sunk(b, now);
		Vec3 look = b.lookAt != null && !b.lookAt.isRemoved() ? b.lookAt.getEyePosition() : b.look;
		boolean stopped = b.heeds > 0 && b.stood > 0;
		float want = b.walking(now) && !b.backwards && !stopped && b.way != null
			? b.way.yaw(b.way.length() * SceneTrack.gone(now - b.wayAt, b.wayTicks), b.yaw) : look == null ? b.yaw : facing(at, look);
		b.yaw = SceneTrack.turned(b.yaw, want, 0.18);
		float pitch = 0.0F;
		if (look != null && (stopped || !b.walking(now))) {
			double flat = Math.sqrt((look.x - at.x) * (look.x - at.x) + (look.z - at.z) * (look.z - at.z));
			pitch = Mth.clamp((float)-(Mth.atan2(look.y - at.y - b.mob.getEyeHeight(), flat) * Mth.RAD_TO_DEG), -50.0F, 50.0F);
		}
		if (b.mob.isPassenger()) {
			// (sat down)
			b.mob.setYHeadRot(b.yaw);
			return;
		}
		b.mob.setPos(at.x, at.y - sunk, at.z);
		b.mob.setOnGround(sunk < 0.01);
		if (b.inside != null) {
			b.inside.setPos(at.x, at.y - sunk, at.z);
			b.inside.setDeltaMovement(Vec3.ZERO);
		}
		b.mob.setDeltaMovement(Vec3.ZERO);
		b.mob.resetFallDistance();
		b.mob.setYRot(b.yaw);
		b.mob.setYHeadRot(b.yaw);
		b.mob.setYBodyRot(b.yaw);
		b.mob.setXRot(pitch);
		if (now >= b.shakes && now < b.shakesTill) {
			Lycans.convulse(b.level, b.mob, now - b.shakes);
		}
		if (b.mob instanceof Werewolf w && w.change() != 0) {
			w.stepChange();
			if (w.change() > 0) {
				Lycans.changingIn(b.level, w, w.change());
			} else if (w.change() == 0) {
				self(b);
			}
		}
		if (sunk > 0.05 && sunk < DEEP - 0.02 && now % 4 == 0) {
			// (the ground broken as they come through it)
			BlockState ground = b.level.getBlockState(BlockPos.containing(at.x, at.y - 0.5, at.z));
			if (!ground.isAir()) {
				b.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.1, at.z, 6, 0.3, 0.05, 0.3, 0.02);
				if (now % 12 == 0) {
					b.level.playSound(null, at.x, at.y, at.z, ground.getSoundType().getHitSound(), SoundSource.HOSTILE, 0.7F, 0.6F);
				}
			}
		}
	}

	private static void gone(Body b) {
		if (!BODIES.remove(b)) {
			return;
		}
		self(b);
		Staging.exit(b.mob);
		GroundSeats.standUp(b.mob);
		if (b.home != null && !b.lost) {
			if (b.held != null) {
				b.mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, b.held);
			}
			if (!b.stays) {
				b.mob.setPos(b.home.x, b.home.y, b.home.z);
			}
		} else {
			McaCompat.vanish(b.mob);
		}
	}

	/** Those who keep a light strike whoever stands between them and it; one who carries a light is let by. */
	private static void guard(Guard g) {
		long now = g.level.getGameTime();
		List<Body> them = BODIES.stream().filter(b -> b.run.equals(g.run) && named(b, g.as) && !b.walking(now) && sunk(b, now) < 0.05).toList();
		for (ServerPlayer p : g.level.players()) {
			if (p.isSpectator() || p.isCreative() || !p.isAlive() || p.position().distanceToSqr(g.at) > GUARD_REACH * GUARD_REACH) {
				g.between.remove(p.getUUID());
				continue;
			}
			Body whose = null;
			if (g.near > 0.0) {
				if (p.position().subtract(g.at).horizontalDistanceSqr() < g.near * g.near) {
					whose = BODIES.stream().filter(b -> b.run.equals(g.run) && !b.walking(now) && sunk(b, now) < 0.05
						&& GUARDS.stream().anyMatch(o -> o.run.equals(g.run) && named(b, o.as))).min(java.util.Comparator.comparingDouble(b -> b.mob.distanceToSqr(p))).orElse(null);
				}
			} else {
				for (Body b : them) {
					if (between(p.position(), b.mob.position(), g.at)) {
						whose = b;
						break;
					}
				}
			}
			int had = g.between.getOrDefault(p.getUUID(), 0);
			if (had < 0) {
				g.between.put(p.getUUID(), had + 1);
				continue;
			}
			if (whose == null || Revenant.keeper(p)) {
				g.between.put(p.getUUID(), Math.max(0, had - 2));
				continue;
			}
			g.between.put(p.getUUID(), had + 1);
			if (had + 1 == GUARD_TURNS) {
				g.level.playSound(null, whose.mob.blockPosition(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.HOSTILE, 1.0F, 0.6F);
			} else if (had + 1 >= GUARD_STRIKES) {
				g.between.put(p.getUUID(), GUARD_AGAIN);
				Body by = whose;
				ErrandScenes.later(g.level, hew(by), () -> {
					if (p.isAlive() && !by.mob.isRemoved() && p.distanceToSqr(by.mob) < GUARD_REACH * GUARD_REACH) {
						p.hurtServer(g.level, g.level.damageSources().mobAttack(by.mob), GUARD_BLOW);
						p.knockback(0.8, by.mob.getX() - p.getX(), by.mob.getZ() - p.getZ(), g.level.damageSources().mobAttack(by.mob), GUARD_BLOW);
					}
				});
			}
		}
	}

	/** Whether {@code p} stands between {@code from} and {@code to}, seen from above. */
	static boolean between(Vec3 p, Vec3 from, Vec3 to) {
		double x = to.x - from.x, z = to.z - from.z, l = x * x + z * z;
		if (l < 0.01) {
			return false;
		}
		double k = ((p.x - from.x) * x + (p.z - from.z) * z) / l;
		if (k < 0.1 || k > 0.95) {
			return false;
		}
		double dx = from.x + x * k - p.x, dz = from.z + z * k - p.z;
		return dx * dx + dz * dz < BETWEEN * BETWEEN;
	}
}
