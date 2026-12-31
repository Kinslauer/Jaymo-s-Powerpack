package com.jaymoskingdoms;

import com.google.gson.JsonObject;
import com.jaymoskingdoms.barrow.Revenant;
import com.jaymoskingdoms.barrow.ZombieKnight;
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
import net.minecraft.world.level.block.state.BlockState;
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
 * {@code +as1}, {@code +as2} too. {@code every}: ticks between one and the next.</li>
 * <li>{@code go} (who, to, ring, pace): they walk, all of them, to {@code ring} blocks from {@code to}.</li>
 * <li>{@code turn} (who, at): they face it, and keep facing it.</li>
 * <li>{@code sink} (who, back, every): they go back the way they came and down into the ground, {@code back}wards if it says so.</li>
 * <li>{@code off} (who): they walk off the way they came, and are gone.</li>
 * <li>{@code fell} (who, at): one of them strikes another who was brought on, dead.</li>
 * <li>{@code guards} (who, at): from now on whoever stands between them and {@code at} is struck, unless they carry a lit
 * lantern ({@link Revenant#keeper}): shown on something else first, always.</li>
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
	static final int BLOW_LANDS = 11;
	/** Nobody of the party this near any more (blocks): whoever was brought on goes. */
	static final double ALONE = 96.0;

	/** One brought on. */
	private static final class Body {
		final String run, as;
		final ServerLevel level;
		final Mob mob;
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
	private record Guard(String run, String as, ServerLevel level, Vec3 at, Map<UUID, Integer> between) {
	}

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
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BODIES.clear();
			GUARDS.clear();
			BEGUN.clear();
			LIGHTS.clear();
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
		GUARDS.removeIf(g -> g.run.equals(instance));
		for (Body b : List.copyOf(BODIES)) {
			if (b.run.equals(instance)) {
				gone(b);
			}
		}
	}

	/** The lit lantern {@code run}'s watch at {@code at} is kept by: the nearest to its place; null if there's none. */
	static @Nullable BlockPos light(ServerLevel level, Tales.Run run, BlockPos at) {
		BlockPos known = LIGHTS.get(run.instance);
		if (known != null && level.isLoaded(known) && lit(level.getBlockState(known))) {
			return known;
		}
		if (!Loaded.made(level, at.getX() - LIGHT_NEAR, at.getZ() - LIGHT_NEAR, at.getX() + LIGHT_NEAR, at.getZ() + LIGHT_NEAR)) {
			return null;
		}
		BlockPos best = null;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-LIGHT_NEAR, -LIGHT_UP, -LIGHT_NEAR), at.offset(LIGHT_NEAR, LIGHT_UP, LIGHT_NEAR))) {
			if (lit(level.getBlockState(p)) && (best == null || p.distSqr(at) < best.distSqr(at))) {
				best = p.immutable();
			}
		}
		if (best != null) {
			LIGHTS.put(run.instance, best);
		}
		return best;
	}

	private static boolean lit(BlockState state) {
		return Lanterns.burns(state) || state.is(net.minecraft.world.level.block.Blocks.SOUL_LANTERN);
	}

	/** Where {@code light} is for a move of {@code run}'s open step: the lantern's flame, or its place if there's no lantern. */
	static @Nullable Vec3 lightAt(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale) {
		JsonObject step = tale.step(run.step);
		String key = step == null ? "" : Tale.pickString(step, "at", Tales.facts(player, run), "");
		if (key.isEmpty()) {
			return null;
		}
		BlockPos place = Tales.place(level, run, tale, key), light = light(level, run, place);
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
				Vec3 to = aim(level, player, run, tale, Tale.string(m, "to", "light"));
				List<Body> them = all(run, who);
				for (int i = 0; to != null && i < them.size(); i++) {
					Body b = them.get(i);
					walk(b, round(level, to, b.stands, Tale.decimal(m, "ring", 1.6)), now, Tale.decimal(m, "pace", PACE), false);
				}
			}
			case "turn" -> {
				Vec3 at = aim(level, player, run, tale, Tale.string(m, "at", "light"));
				Entity on = Tale.string(m, "at", "light").equals("light") ? null : TaleScenes.who(level, player, run, Tale.string(m, "at", ""));
				for (Body b : all(run, who)) {
					b.look = at;
					b.lookAt = on;
				}
			}
			case "sink", "off" -> {
				boolean sinks = Tale.string(m, "op", "").equals("sink");
				int after = 0;
				for (Body b : all(run, who)) {
					walk(b, b.from, now + after, sinks ? PACE : Tale.decimal(m, "pace", 0.12), Tale.flag(m, "back"));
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
			case "fell" -> {
				List<Body> hands = all(run, who), prey = all(run, Tale.string(m, "at", ""));
				if (!hands.isEmpty() && !prey.isEmpty()) {
					Body struck = prey.getFirst();
					Body by = hands.stream().min(java.util.Comparator.comparingDouble(b -> b.mob.distanceToSqr(struck.mob))).orElseThrow();
					hew(by);
					ErrandScenes.later(level, BLOW_LANDS, () -> {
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
					GUARDS.add(new Guard(run.instance, who.startsWith("+") ? who.substring(1) : who, level, at, new HashMap<>()));
				}
			}
			case "silence" -> {
				for (ServerPlayer p : Tales.sharers(player, run)) {
					ErrandsAfield.film(p, ErrandsAfield.Film.SILENCE, null, Vec3.ZERO, Tale.number(m, "ticks", 60));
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
			Vec3 home = null;
			Mob mob = null;
			String role = Tale.string(m, "role", "");
			if (!role.isEmpty() && TaleScenes.who(level, player, run, role) instanceof Mob own && own.isAlive() && !TaleCast.away(own)) {
				mob = own;
				home = own.position();
			}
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

	/** Somebody or something new for {@code m}, in the world at {@code at}. */
	private static @Nullable Mob made(ServerLevel level, Tales.Run run, JsonObject m, String role, Vec3 at) {
		Identifier id = Identifier.tryParse(Tale.string(m, "kind", ""));
		EntityType<?> type = Tale.string(m, "kind", "").isEmpty() || id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
		Mob mob;
		if (type == null) {
			String name = role.isEmpty() ? Tale.string(m, "name", "") : run.names.getOrDefault(role, "");
			mob = McaCompat.talePerson(level, at, null, Tale.flag(m, "female") ? Boolean.TRUE : null, name, false);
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
			level.addFreshEntity(mob);
		}
		if (mob != null) {
			mob.setPersistenceRequired();
			if (m.has("holds")) {
				mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(TaleScenes.item(Tale.string(m, "holds", ""))));
			}
			if (m.has("head")) {
				mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(TaleScenes.item(Tale.string(m, "head", ""))));
			}
		}
		return mob;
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
		SceneRoute way = SceneRoute.find(Staging.ground(b.level), from.x, from.y, from.z, to.x, to.y, to.z);
		if (way == null) {
			// (no way on foot: straight there, through whatever it is; they're dead, or it's a bush)
			way = SceneRoute.of(List.of(new double[] {from.x, from.y, from.z}, new double[] {to.x, to.y, to.z}));
		}
		b.way = way;
		b.wayAt = at;
		b.wayTicks = Math.max(1, Mth.ceil(way.length() / Math.max(0.02, pace)));
		b.backwards = backwards;
		b.stands = to;
	}

	/** Its blow: the knights' own hew, or a swing of the arm. */
	private static void hew(Body b) {
		if (b.mob instanceof ZombieKnight knight) {
			knight.hew();
		} else {
			b.mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
	}

	// ---- the clock ---------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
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

	/** {@code b} put where the clock has them. */
	private static void stand(Body b, long now) {
		Vec3 at = where(b, now);
		double sunk = sunk(b, now);
		Vec3 look = b.lookAt != null && !b.lookAt.isRemoved() ? b.lookAt.getEyePosition() : b.look;
		float want = b.walking(now) && !b.backwards && b.way != null
			? b.way.yaw(b.way.length() * SceneTrack.gone(now - b.wayAt, b.wayTicks), b.yaw) : look == null ? b.yaw : facing(at, look);
		b.yaw = SceneTrack.turned(b.yaw, want, 0.18);
		float pitch = 0.0F;
		if (look != null && !b.walking(now)) {
			double flat = Math.sqrt((look.x - at.x) * (look.x - at.x) + (look.z - at.z) * (look.z - at.z));
			pitch = Mth.clamp((float)-(Mth.atan2(look.y - at.y - b.mob.getEyeHeight(), flat) * Mth.RAD_TO_DEG), -50.0F, 50.0F);
		}
		b.mob.setPos(at.x, at.y - sunk, at.z);
		b.mob.setDeltaMovement(Vec3.ZERO);
		b.mob.resetFallDistance();
		b.mob.setYRot(b.yaw);
		b.mob.setYHeadRot(b.yaw);
		b.mob.setYBodyRot(b.yaw);
		b.mob.setXRot(pitch);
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
		Staging.exit(b.mob);
		if (b.home != null) {
			b.mob.setPos(b.home.x, b.home.y, b.home.z);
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
			for (Body b : them) {
				if (between(p.position(), b.mob.position(), g.at)) {
					whose = b;
					break;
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
				hew(by);
				ErrandScenes.later(g.level, BLOW_LANDS, () -> {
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
