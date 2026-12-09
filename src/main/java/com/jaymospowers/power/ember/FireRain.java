package com.jaymospowers.power.ember;

import com.jaymospowers.core.Flames;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.smoke.SmokeField;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A storm of fire (Andy, 2026-12-09, from a clip of a blaze's fire volley): a column of fire goes up from the caster, blooms
 * into a cloud of burning, smoking fireballs that hangs in the air for a moment ({@link #HANG_TICKS}: Andy, "the smoke and flames
 * linger in midair before the volley", done without hidden blazes), then the fireballs come down in waves over
 * {@link #VOLLEY_TICKS}, each on its own arc, spread over a disc round the aimed point. Every fireball bursts where it lands: fire
 * damage and burning to everything within {@link #BURST_RADIUS} but the caster (Andy: "only you"; a player caster still can't
 * harm players with PvP off), and now and then a real fire where fire may be set ({@link #mayBurn}). Nothing is an entity: the
 * server moves and draws each fireball with particles, so nothing is saved.
 * <p>
 * Three sizes ({@link Kind}):
 * <ul>
 * <li>{@link Kind#RAIN}: Rain of Fire, Jaymo's Kingdoms' fire Sorcerer's fifth art (and the Magma Titan's), through
 * {@link #SHARE}.</li>
 * <li>{@link Kind#CINDER}: Cinderfall for an Emberborn with the Smoke power ({@link Cinderfall}), and a gifted Smoke
 * Emberborn ruler: the same storm wrapped in real smoke. Each fireball trails smoke and leaves a cloud of the caster's own
 * Smoke gas ({@link SmokeField}) where it lands; a later fireball bursting in that thick smoke flashes it over
 * ({@link EmberFlashover}).</li>
 * <li>{@link Kind#CINDER_SMALL}: Cinderfall for every other Emberborn: half the reach, fewer fireballs, no Smoke gas.</li>
 * </ul>
 */
public final class FireRain {
	/** How big a storm is: its reach round the aimed point, how many fireballs, each one's blow, and whether it's Smoke's. */
	public enum Kind {
		RAIN("rain", 16.0, 100, 5.0F, false),
		CINDER("cinder", 16.0, 100, 5.0F, true),
		CINDER_SMALL("cinder_small", 8.0, 40, 4.0F, false);

		final String id;
		final double radius;
		final int balls;
		final float damage;
		final boolean smoky;

		Kind(String id, double radius, int balls, float damage, boolean smoky) {
			this.id = id;
			this.radius = radius;
			this.balls = balls;
			this.damage = damage;
			this.smoky = smoky;
		}

		static @Nullable Kind of(String id) {
			for (Kind kind : values()) {
				if (kind.id.equals(id)) {
					return kind;
				}
			}
			return null;
		}
	}

	// ---- tuning ----
	/** How far a caster can aim it (blocks). */
	public static final double REACH = 32.0;
	/** The column rising, then the cloud blooming and hanging, then the volley (ticks). */
	static final int RISE_TICKS = 14, HANG_TICKS = 26, VOLLEY_TICKS = 80;
	/** How high over the caster (or the aimed point, if higher) the cloud hangs, and how deep it is (blocks). */
	static final double HANG_HEIGHT = 18.0, HANG_DEPTH = 2.5;
	/** The cloud's width, as a share of the storm's reach, and how far past the caster toward the mark it sits (0 over the caster, 1 over the mark). */
	static final double HANG_SPREAD = 0.45, HANG_TOWARD = 0.5;
	/** Each fireball's fall: the shortest and longest (ticks), and the pull down (blocks a tick, a tick). */
	static final int FALL_MIN = 18, FALL_MAX = 28;
	static final double GRAVITY = 0.06;
	/** A fireball's burst: reach (blocks), burning (seconds), the chance it sets a real fire. */
	static final double BURST_RADIUS = 2.0;
	static final int BURN_SECONDS = 4;
	static final float IGNITE_CHANCE = 0.4F;
	/** Smoke's version: the gas each landing fireball leaves. */
	static final float SMOKE_PUFF = 6.0F;
	/** The caster's film (ticks) and how far off players see its bars (blocks). */
	public static final int FILM_TICKS = 60;
	static final double FILM_WITNESSES = 48.0;
	/** How far the volley's thud shakes screens past the storm's edge (blocks). */
	static final double SHAKE_PAST = 10.0;
	static final int FIRE = 0xFF7A1A, WHITE = 0xFFE9B0, SOOT = 0x2E2A28;

	/**
	 * The storm for Jaymo's Kingdoms (and anything else without a compile-time tie), in the {@code FabricLoader} object share: a
	 * {@code Predicate<Object[]>} taking {caster (LivingEntity), kind ("rain", "cinder", "cinder_small"), power (Float, the blow's
	 * scale), film (Boolean: a player caster's own film)}, aimed where the caster looks or at a mob's target. True if it started.
	 */
	public static final String SHARE = "jaymospowers:fire_rain";
	/**
	 * Where fire may be set, from Jaymo's Kingdoms when it's loaded: a {@code BiPredicate<Entity, BlockPos>} (the caster, the
	 * spot) that says no inside a realm's settlement and where a player caster may not build, as its fire arts' own fires.
	 */
	static final String MAY_KINDLE = "jaymoskingdoms:may_kindle";

	private static final class Ball {
		final Vec3 hang;
		Vec3 pos;
		Vec3 velocity = Vec3.ZERO;
		/** The storm's age it lets go at; -1 once it's falling. */
		final int release;
		int falling;

		Ball(Vec3 hang, int release) {
			this.hang = hang;
			this.pos = hang;
			this.release = release;
		}
	}

	private static final class Storm {
		final ServerLevel level;
		final LivingEntity caster;
		final Kind kind;
		final float power;
		final Vec3 origin, mark, top;
		final List<Ball> balls = new ArrayList<>();
		final RandomSource random;
		int age;

		Storm(ServerLevel level, LivingEntity caster, Kind kind, float power, Vec3 origin, Vec3 mark, Vec3 top) {
			this.level = level;
			this.caster = caster;
			this.kind = kind;
			this.power = power;
			this.origin = origin;
			this.mark = mark;
			this.top = top;
			this.random = level.getRandom();
		}
	}

	private static final List<Storm> STORMS = new ArrayList<>();

	private FireRain() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(FireRain::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STORMS.clear());
		FabricLoader.getInstance().getObjectShare().put(SHARE, (Predicate<Object[]>) FireRain::shared);
	}

	private static boolean shared(Object[] args) {
		if (args.length < 3 || !(args[0] instanceof LivingEntity caster) || !(args[1] instanceof String id) || !(args[2] instanceof Float power)) {
			return false;
		}
		Kind kind = Kind.of(id);
		boolean film = args.length > 3 && Boolean.TRUE.equals(args[3]);
		return kind != null && start(caster, aim(caster), kind, power, film);
	}

	/** Whether {@code caster} has a storm in the air already (one at a time). */
	public static boolean raining(LivingEntity caster) {
		for (Storm storm : STORMS) {
			if (storm.caster == caster) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Where {@code caster}'s storm comes down: a mob's target if it has one, otherwise the first block or creature along the
	 * look within {@link #REACH}, or the ground under the look's end.
	 */
	public static Vec3 aim(LivingEntity caster) {
		if (caster instanceof Mob mob && mob.getTarget() != null) {
			return mob.getTarget().position();
		}
		ServerLevel level = (ServerLevel) caster.level();
		Vec3 eye = caster.getEyePosition();
		Vec3 end = eye.add(caster.getLookAngle().scale(REACH));
		HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, caster));
		Vec3 stop = wall.getType() == HitResult.Type.MISS ? end : wall.getLocation();
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(caster, eye, stop, new AABB(eye, stop).inflate(1.0),
			e -> e != caster && e.isAlive() && !e.isSpectator() && e.isPickable(), eye.distanceToSqr(stop));
		if (hit != null) {
			return hit.getEntity().position();
		}
		if (wall.getType() != HitResult.Type.MISS) {
			return stop;
		}
		return ground(level, stop.x, stop.z, stop.y);
	}

	/**
	 * Starts {@code caster}'s storm over {@code mark} ({@code power} scales each fireball's blow; {@code film}: a player caster's own
	 * film, the shot looking up the column). False if they already have one in the air.
	 */
	public static boolean start(LivingEntity caster, Vec3 mark, Kind kind, float power, boolean film) {
		if (!(caster.level() instanceof ServerLevel level) || raining(caster)) {
			return false;
		}
		Vec3 origin = caster.position();
		double hangY = Math.max(origin.y, mark.y) + HANG_HEIGHT;
		Vec3 top = new Vec3(origin.x, hangY, origin.z);
		Storm storm = new Storm(level, caster, kind, power, origin, mark, top);
		Vec3 hub = new Vec3(Mth.lerp(HANG_TOWARD, origin.x, mark.x), hangY, Mth.lerp(HANG_TOWARD, origin.z, mark.z));
		double spread = kind.radius * HANG_SPREAD;
		for (int i = 0; i < kind.balls; i++) {
			Vec3 hang = hub.add(disc(storm.random, spread).add(0.0, (storm.random.nextDouble() - 0.5) * 2.0 * HANG_DEPTH, 0.0));
			// waves: the volley's ticks shared out in order, a little jitter on each
			int release = RISE_TICKS + HANG_TICKS + i * VOLLEY_TICKS / kind.balls + storm.random.nextInt(4);
			Ball ball = new Ball(hang, release);
			ball.pos = top;
			storm.balls.add(ball);
		}
		STORMS.add(storm);
		SoundSource source = source(caster);
		level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.BLAZE_SHOOT, source, 2.0F, 0.55F);
		level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.FIRECHARGE_USE, source, 1.6F, 0.5F);
		// the HD flash where the column leaves the ground (falls back to a plain blast where Effekseer is off)
		MagicFx.spectacle("F1", level, origin.add(0.0, 0.3, 0.0), "pierre01/flame", 0.14F, FIRE, 30, MagicFx.BLAST, Vec3.ZERO, 2.4F); // F1
		MagicFx.ring(level, origin.add(0.0, 0.1, 0.0), 3.0F, FIRE);
		if (film && caster instanceof ServerPlayer player) {
			UltimateFilm.play(player, UltimateFilm.SKYWARD, FILM_TICKS, origin, null, FILM_WITNESSES);
		}
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (STORMS.isEmpty()) {
			return;
		}
		for (Iterator<Storm> it = STORMS.iterator(); it.hasNext();) {
			Storm storm = it.next();
			if (step(storm)) {
				it.remove();
			}
		}
	}

	/** One tick of a storm; true once it's over. */
	private static boolean step(Storm storm) {
		ServerLevel level = storm.level;
		int age = ++storm.age;
		if (!storm.caster.isAlive() && age <= RISE_TICKS || storm.caster.level() != level && age <= RISE_TICKS) {
			// the caster fell before the column was up: it gutters out
			return true;
		}
		if (age <= RISE_TICKS) {
			column(storm, age);
		} else if (age == RISE_TICKS + 1) {
			level.playSound(null, storm.top.x, storm.top.y, storm.top.z, SoundEvents.GENERIC_EXPLODE.value(), source(storm.caster), 1.4F, 0.6F);
			MagicFx.blast(level, storm.top, 3.0F, WHITE);
		}
		boolean any = false;
		for (Iterator<Ball> it = storm.balls.iterator(); it.hasNext();) {
			Ball ball = it.next();
			if (age < ball.release) {
				hang(storm, ball, age);
				any = true;
				continue;
			}
			if (age == ball.release) {
				let(storm, ball);
			}
			if (fall(storm, ball)) {
				it.remove();
			} else {
				any = true;
			}
		}
		if (age > RISE_TICKS && age <= RISE_TICKS + HANG_TICKS && age % 10 == 0) {
			Vec3 hub = hub(storm);
			level.playSound(null, hub.x, hub.y, hub.z, SoundEvents.FIRE_AMBIENT, SoundSource.AMBIENT, 4.0F, 0.5F);
		}
		int volley = age - RISE_TICKS - HANG_TICKS;
		if (volley > 0 && volley % 12 == 0 && volley <= VOLLEY_TICKS + FALL_MAX) {
			Shakes.around(level, storm.mark, storm.kind.radius + SHAKE_PAST, 0.6F);
		}
		return !any;
	}

	/** The column of fire going up from the caster to where the cloud will hang. */
	private static void column(Storm storm, int age) {
		ServerLevel level = storm.level;
		double share = age / (double) RISE_TICKS;
		double height = (storm.top.y - storm.origin.y) * share;
		Vec3 base = storm.caster.isAlive() ? storm.caster.position() : storm.origin;
		Vec3 mid = new Vec3(base.x, base.y + height * 0.5, base.z);
		level.sendParticles(ParticleTypes.FLAME, mid.x, mid.y, mid.z, 26, 0.35, height * 0.5, 0.35, 0.04);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, mid.x, mid.y, mid.z, 8, 0.45, height * 0.5, 0.45, 0.02);
		level.sendParticles(MagicFx.mote(WHITE, 1.2F), base.x, base.y + height, base.z, 4, 0.2, 0.2, 0.2, 0.02);
		if (storm.kind.smoky) {
			level.sendParticles(MagicFx.miasma(SOOT, 1.6F), mid.x, mid.y, mid.z, 6, 0.6, height * 0.5, 0.6, 0.02);
		}
		if (age % 4 == 1) {
			level.playSound(null, base.x, base.y, base.z, SoundEvents.BLAZE_SHOOT, source(storm.caster), 1.2F, 0.6F + 0.3F * (float) share);
		}
	}

	/** A fireball before it falls: it blooms out of the column's top to its place in the cloud, then roils there, burning and smoking. */
	private static void hang(Storm storm, Ball ball, int age) {
		if (age <= RISE_TICKS) {
			return;
		}
		double bloom = Math.min(1.0, (age - RISE_TICKS) / (HANG_TICKS * 0.6));
		double ease = 1.0 - (1.0 - bloom) * (1.0 - bloom);
		RandomSource random = storm.random;
		Vec3 roil = new Vec3(random.nextGaussian() * 0.06, random.nextGaussian() * 0.04, random.nextGaussian() * 0.06);
		ball.pos = storm.top.add(ball.hang.subtract(storm.top).scale(ease)).add(roil);
		// drawn every other tick (half the cloud on each), so a hundred hanging fireballs don't flood the clients
		if ((age + ball.release) % 2 != 0) {
			return;
		}
		ServerLevel level = storm.level;
		Vec3 p = ball.pos;
		level.sendParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 2, 0.18, 0.18, 0.18, 0.005);
		if (random.nextInt(3) == 0) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, p.x, p.y + 0.2, p.z, 1, 0.25, 0.2, 0.25, 0.003);
		}
		if (storm.kind.smoky && random.nextInt(2) == 0) {
			level.sendParticles(MagicFx.miasma(SOOT, 1.8F), p.x, p.y + 0.3, p.z, 1, 0.3, 0.25, 0.3, 0.003);
		}
	}

	/** It lets go: an arc from where it hung to a spot in the disc round the mark, landing in {@link #FALL_MIN} to {@link #FALL_MAX} ticks. */
	private static void let(Storm storm, Ball ball) {
		RandomSource random = storm.random;
		Vec3 spot = storm.mark.add(disc(random, storm.kind.radius));
		Vec3 land = ground(storm.level, spot.x, spot.z, storm.mark.y);
		int ticks = FALL_MIN + random.nextInt(FALL_MAX - FALL_MIN + 1);
		Vec3 d = land.subtract(ball.pos);
		ball.velocity = new Vec3(d.x / ticks, (d.y + 0.5 * GRAVITY * ticks * ticks) / ticks, d.z / ticks);
		if (random.nextInt(6) == 0) {
			storm.level.playSound(null, ball.pos.x, ball.pos.y, ball.pos.z, SoundEvents.BLAZE_SHOOT, source(storm.caster), 1.5F,
				0.7F + random.nextFloat() * 0.4F);
		}
	}

	/** One tick of a falling fireball; true once it's burst. */
	private static boolean fall(Storm storm, Ball ball) {
		ServerLevel level = storm.level;
		Vec3 from = ball.pos;
		Vec3 to = from.add(ball.velocity);
		ball.velocity = ball.velocity.subtract(0.0, GRAVITY, 0.0);
		ball.falling++;
		if (!Loaded.made(level, BlockPos.containing(to)) || ball.falling > FALL_MAX * 3) {
			return true;
		}
		if (level.getFluidState(BlockPos.containing(to)).is(FluidTags.WATER)) {
			level.sendParticles(ParticleTypes.CLOUD, to.x, to.y, to.z, 6, 0.2, 0.2, 0.2, 0.04);
			level.playSound(null, to.x, to.y, to.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.AMBIENT, 0.8F, 1.2F);
			return true;
		}
		HitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, storm.caster));
		Vec3 end = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(storm.caster, from, end, new AABB(from, end).inflate(0.4),
			e -> e != storm.caster && e.isAlive() && !e.isSpectator() && e.isPickable(), from.distanceToSqr(end) + 1.0);
		if (hit != null) {
			burst(storm, hit.getLocation());
			return true;
		}
		if (wall.getType() == HitResult.Type.BLOCK) {
			burst(storm, end.subtract(ball.velocity.normalize().scale(0.3)));
			return true;
		}
		ball.pos = to;
		// a burning ball with a smoke trail behind it
		level.sendParticles(ParticleTypes.FLAME, to.x, to.y, to.z, 3, 0.12, 0.12, 0.12, 0.01);
		level.sendParticles(MagicFx.LIGHT, to.x, to.y, to.z, 1, 0.05, 0.05, 0.05, 0.0);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, from.x, from.y, from.z, 1, 0.08, 0.08, 0.08, 0.0);
		if (storm.kind.smoky) {
			level.sendParticles(MagicFx.miasma(SOOT, 1.5F), from.x, from.y, from.z, 1, 0.15, 0.15, 0.15, 0.0);
		}
		return false;
	}

	/** It lands: a burst of fire that burns everything near but the caster, now and then a real fire, and Smoke's gas. */
	private static void burst(Storm storm, Vec3 at) {
		ServerLevel level = storm.level;
		LivingEntity caster = storm.caster;
		RandomSource random = storm.random;
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.3, at.z, 14, 0.7, 0.4, 0.7, 0.05);
		level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 0.2, at.z, 2, 0.4, 0.2, 0.4, 0.0);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.5, at.z, 4, 0.5, 0.4, 0.5, 0.02);
		MagicFx.shardBurst(level, at, 4, (float) BURST_RADIUS, 0.7F, FIRE, 10);
		if (random.nextInt(3) == 0) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.AMBIENT, 1.2F, 0.6F + random.nextFloat() * 0.3F);
		}
		double r2 = BURST_RADIUS * BURST_RADIUS;
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(BURST_RADIUS),
			e -> hurts(caster, e) && e.getBoundingBox().distanceToSqr(at) <= r2)) {
			double share = 1.0 - 0.5 * Math.sqrt(living.getBoundingBox().distanceToSqr(at)) / BURST_RADIUS;
			float blow = (float) (storm.kind.damage * storm.power * share);
			if (storm.kind != Kind.RAIN) {
				// an Emberborn's own fire: fiercer in summer, where there are seasons, and with the casting heat (EmberHeat)
				blow = EmberKindle.seasonal(caster, blow);
			}
			living.hurtServer(level, level.damageSources().source(DamageTypes.IN_FIRE, caster), blow);
			Flames.touch(level, living, BURN_SECONDS, caster);
		}
		SmokeField.thaw(level, at, BURST_RADIUS + 0.5);
		BlockPos spot = BlockPos.containing(at);
		if (random.nextFloat() < IGNITE_CHANCE && mayBurn(level, caster, spot)) {
			EmberKindle.ignite(level, spot);
		}
		if (!storm.kind.smoky) {
			return;
		}
		// Smoke's version: its gas where it lands, and fire bursting in the caster's own thick smoke flashes it over
		if (caster instanceof ServerPlayer player) {
			int r = (int) Math.ceil(BURST_RADIUS);
			for (BlockPos pos : BlockPos.betweenClosed(spot.offset(-r, -r, -r), spot.offset(r, r, r))) {
				if (SmokeField.ownedDensity(level, pos.asLong(), player.getId()) >= EmberKindle.FLASH_LEAST) {
					EmberFlashover.ignite(level, player, pos.immutable());
					break;
				}
			}
		}
		SmokeField.puff(level, at.add(0.0, 0.6, 0.0), SMOKE_PUFF, caster);
	}

	/** Whether the storm hurts {@code e}: anything alive but its caster (a player caster can't harm players PvP forbids). */
	static boolean hurts(LivingEntity caster, Entity e) {
		return e instanceof LivingEntity && e != caster && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand)
			&& !(caster instanceof ServerPlayer player && e instanceof Player other && !player.canHarmPlayer(other));
	}

	/**
	 * Whether a real fire may be set at {@code pos}: the game lets fire spread, and Jaymo's Kingdoms (when it's loaded) says it's
	 * outside every settlement and somewhere a player caster may build; without Kingdoms, only where a player caster may build.
	 */
	@SuppressWarnings("unchecked")
	static boolean mayBurn(ServerLevel level, LivingEntity caster, BlockPos pos) {
		if (!level.canSpreadFireAround(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
			return false;
		}
		Object kingdoms = FabricLoader.getInstance().getObjectShare().get(MAY_KINDLE);
		if (kingdoms instanceof BiPredicate<?, ?> rule) {
			return ((BiPredicate<Entity, BlockPos>) rule).test(caster, pos);
		}
		return !(caster instanceof Player player) || player.mayBuild() && level.mayInteract(player, pos);
	}

	private static Vec3 hub(Storm storm) {
		return new Vec3(Mth.lerp(HANG_TOWARD, storm.origin.x, storm.mark.x), storm.top.y, Mth.lerp(HANG_TOWARD, storm.origin.z, storm.mark.z));
	}

	/** A random point in a flat disc of {@code radius} (evenly spread over its area). */
	private static Vec3 disc(RandomSource random, double radius) {
		double r = radius * Math.sqrt(random.nextDouble());
		double a = random.nextDouble() * Math.PI * 2.0;
		return new Vec3(Math.cos(a) * r, 0.0, Math.sin(a) * r);
	}

	/** The top of the ground at {@code x, z} (open sky over it), or {@code fallback} where that column isn't loaded. */
	private static Vec3 ground(ServerLevel level, double x, double z, double fallback) {
		int bx = Mth.floor(x), bz = Mth.floor(z);
		if (!Loaded.made(level, bx, bz)) {
			return new Vec3(x, fallback, z);
		}
		return new Vec3(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz), z);
	}

	private static SoundSource source(Entity caster) {
		return caster instanceof Player ? SoundSource.PLAYERS : SoundSource.HOSTILE;
	}
}
