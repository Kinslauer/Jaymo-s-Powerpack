package com.jaymoskingdoms.seas;

import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Stacked;
import com.jaymoskingdoms.mixin.MobAccessor;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Bait balls (Andy's ocean picks, 2026-12-26). Small fish with nowhere to hide pack into a turning ball near the top of the
 * open sea, while tuna and sharks herd them round and tear through it by turns, and gulls drop on it from above
 * ({@code wild.FishEaters}, as they do on any fish near the top). Every fish in it is a real one: it can be caught at the
 * ball's edge, a hooked one leaves the ball, and each one eaten makes the ball smaller, until few are left or the
 * hunters have had enough and all of them scatter.
 */
final class BaitBalls {
	/** How often (ticks) each player at sea is looked at, and the chance a ball forms near them then. */
	static final int CHECK_TICKS = 600;
	static final float CHANCE = 0.1F;
	/** The most balls at once in the world, and how far apart they are (blocks). */
	static final int MOST_BALLS = 2;
	static final double APART = 160.0;
	/** How far off the player it forms (blocks), and the water it needs under it. */
	static final int OFF_MIN = 28, OFF_MAX = 46, DEEP = 12;
	/** The fish in it, the big fish hunting it, the gulls over it. */
	static final int FISH = 28, TUNA_LEAST = 2, TUNA_MORE = 2, SHARKS_LEAST = 1, SHARKS_MORE = 2, GULLS_LEAST = 4, GULLS_MORE = 3;
	/** It breaks up with this few fish left, or after this long (ticks). */
	static final int FEW = 6, LASTS = 3600;
	/** With nobody within this of it (blocks) it breaks up at once. */
	static final double SEEN = 96.0;
	/** How deep its middle keeps (blocks under the surface), and how fast it drifts. */
	static final double DOWN = 3.6, DRIFT = 0.02;
	/** How fast it turns (radians a tick), how fast a fish in it can swim, and how near a hunter makes them part (blocks). */
	static final double TURN = 0.07, SWIM = 0.38, PART = 3.2;
	/** A hunter's circling distance and speeds (blocks, blocks a tick), how long between its runs (ticks), and the most fish it takes in one. */
	static final double CIRCLE = 7.5, CRUISE = 0.2, CHARGE = 0.55;
	static final int RUN_EVERY = 90, RUN_MORE = 120, MOUTHFUL = 2;

	private static final List<Ball> BALLS = new ArrayList<>();

	private BaitBalls() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BaitBalls::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> BALLS.clear());
	}

	private static void tick(MinecraftServer server) {
		BALLS.removeIf(ball -> !ball.tick());
		ServerLevel level = server.getLevel(Level.OVERWORLD);
		if (level == null || level.getGameTime() % CHECK_TICKS != 97 || BALLS.size() >= MOST_BALLS) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (level.getRandom().nextFloat() < CHANCE && OpenSea.out(level, player)) {
				come(level, player);
			}
		}
	}

	/** Forms a ball off {@code player}, if there's deep water and no other ball near. */
	static boolean come(ServerLevel level, ServerPlayer player) {
		if (BALLS.size() >= MOST_BALLS || BALLS.stream().anyMatch(b -> b.level == level && b.middle.distanceTo(player.position()) < APART)) {
			return false;
		}
		RandomSource random = level.getRandom();
		for (int tries = 0; tries < 12; tries++) {
			double a = random.nextDouble() * Math.PI * 2.0, d = Mth.nextDouble(random, OFF_MIN, OFF_MAX);
			int x = Mth.floor(player.getX() + Math.cos(a) * d), z = Mth.floor(player.getZ() + Math.sin(a) * d);
			if (OpenSea.deep(level, x, z, DEEP) && OpenSea.deep(level, x + 6, z, 6) && OpenSea.deep(level, x - 6, z, 6)
				&& OpenSea.deep(level, x, z + 6, 6) && OpenSea.deep(level, x, z - 6, 6)) {
				Ball ball = new Ball(level, new Vec3(x + 0.5, Stacked.seaLevel(level) - DOWN, z + 0.5));
				if (ball.fill()) {
					BALLS.add(ball);
					return true;
				}
				return false;
			}
		}
		return false;
	}

	/** One ball: where its middle is, and who is in it and round it. Not saved: with the world closed its fish are only fish. */
	static final class Ball {
		final ServerLevel level;
		Vec3 middle;
		private final Vec3 drift;
		private final List<Mob> fish = new ArrayList<>(), hunters = new ArrayList<>(), gulls = new ArrayList<>();
		private int age;
		private boolean over;

		Ball(ServerLevel level, Vec3 middle) {
			this.level = level;
			this.middle = middle;
			double a = level.getRandom().nextDouble() * Math.PI * 2.0;
			this.drift = new Vec3(Math.cos(a) * DRIFT, 0.0, Math.sin(a) * DRIFT);
		}

		/** How wide the ball is from its middle, for the fish left in it. */
		double radius() {
			return 0.85 * Math.cbrt(Math.max(1, this.fish.size()));
		}

		boolean on() {
			return !this.over;
		}

		/** Its fish, its hunters and its gulls, of kinds that live in this sea; false when there are no fish to be had. */
		boolean fill() {
			RandomSource random = this.level.getRandom();
			float warm = this.level.getBiome(BlockPos.containing(this.middle)).value().getBaseTemperature();
			String small = warm < 0.35F ? random.nextBoolean() ? "jaymospowers:herring" : "jaymospowers:capelin"
				: random.nextInt(3) == 0 ? "jaymospowers:herring" : "jaymospowers:mackerel";
			for (int i = 0; i < FISH; i++) {
				Mob f = this.add(small, "minecraft:cod", spot(this.middle, i, FISH, 0.0, 2.4));
				if (f != null) {
					this.fish.add(f);
					((MobAccessor)f).jaymoskingdoms$goals().addGoal(-1, new Swirl(this, f, i));
				}
			}
			if (this.fish.size() < FEW * 2) {
				this.over = true;
				return false;
			}
			int tuna = TUNA_LEAST + random.nextInt(TUNA_MORE), sharks = SHARKS_LEAST + random.nextInt(SHARKS_MORE);
			for (int i = 0; i < tuna + sharks; i++) {
				double a = i * Math.PI * 2.0 / (tuna + sharks);
				Vec3 at = this.middle.add(Math.cos(a) * CIRCLE, -1.0, Math.sin(a) * CIRCLE);
				String kind = i >= tuna ? "jaymospowers:blue_shark" : warm < 0.35F ? "jaymospowers:bluefin_tuna" : random.nextBoolean() ? "jaymospowers:skipjack"
					: "jaymospowers:yellowfin_tuna";
				Mob h = this.add(kind, "minecraft:dolphin", at);
				if (h != null) {
					this.hunters.add(h);
					((MobAccessor)h).jaymoskingdoms$goals().addGoal(-1, new Run(this, h, a));
				}
			}
			int gulls = GULLS_LEAST + random.nextInt(GULLS_MORE);
			for (int i = 0; i < gulls; i++) {
				double a = i * Math.PI * 2.0 / gulls;
				Mob g = this.add("alexsmobs:seagull", null, new Vec3(this.middle.x + Math.cos(a) * 6.0, this.middle.y + DOWN + 6.0 + i % 3, this.middle.z + Math.sin(a) * 6.0));
				if (g != null) {
					fly(g);
					this.gulls.add(g);
				}
			}
			return true;
		}

		private @Nullable Mob add(String kind, @Nullable String or, Vec3 at) {
			Mob mob = OpenSea.make(this.level, kind, at.x, at.y, at.z);
			if (mob == null && or != null) {
				mob = OpenSea.make(this.level, or, at.x, at.y, at.z);
			}
			return mob != null && this.level.addFreshEntity(mob) ? mob : null;
		}

		/** Its turn: false once it has broken up. */
		boolean tick() {
			this.age++;
			this.fish.removeIf(f -> !f.isAlive() || f.isRemoved() || !f.isInWater() && this.age > 20);
			this.hunters.removeIf(h -> !h.isAlive() || h.isRemoved());
			this.gulls.removeIf(g -> !g.isAlive() || g.isRemoved());
			if (this.fish.size() <= FEW || this.age > LASTS || this.hunters.isEmpty()
				|| this.age % 20 == 0 && this.level.getNearestPlayer(this.middle.x, this.middle.y, this.middle.z, SEEN, false) == null) {
				this.over = true;
				return false;
			}
			Vec3 on = this.middle.add(this.drift);
			if (this.age % 10 != 0 || OpenSea.deep(this.level, Mth.floor(on.x + this.drift.x * 200), Mth.floor(on.z + this.drift.z * 200), 9)) {
				this.middle = new Vec3(on.x, Stacked.seaLevel(this.level) - DOWN + Math.sin(this.age * 0.013) * 0.7, on.z);
			}
			if (this.age % 20 == 0) {
				for (Mob f : this.fish) {
					f.setNoActionTime(0);
				}
				for (Mob h : this.hunters) {
					h.setNoActionTime(0);
				}
				for (Mob g : this.gulls) {
					this.wheel(g);
				}
			}
			// the water over it boils
			if (this.age % 4 == 0) {
				RandomSource random = this.level.getRandom();
				double a = random.nextDouble() * Math.PI * 2.0, r = Math.sqrt(random.nextDouble()) * this.radius(), top = Stacked.seaLevel(this.level) - 0.1;
				this.level.sendParticles(ParticleTypes.SPLASH, this.middle.x + Math.cos(a) * r, top, this.middle.z + Math.sin(a) * r, 8, 0.4, 0.05, 0.4, 0.1);
				this.level.sendParticles(ParticleTypes.BUBBLE, this.middle.x, this.middle.y, this.middle.z, 4, r, 1.0, r, 0.02);
				if (this.age % 32 == 0) {
					this.level.playSound(null, this.middle.x, top, this.middle.z, SoundEvents.FISH_SWIM, SoundSource.NEUTRAL, 1.6F, 0.7F + random.nextFloat() * 0.5F);
				}
			}
			return true;
		}

		/** Keeps a gull wheeling over the ball (diving is its own business: {@code wild.FishEaters}). */
		private void wheel(Mob gull) {
			double a = gull.getId() * 1.7 + this.age * 0.02, high = Stacked.seaLevel(this.level) + 4.0 + gull.getId() % 4;
			fly(gull);
			gull.getMoveControl().setWantedPosition(this.middle.x + Math.cos(a) * 6.0, high, this.middle.z + Math.sin(a) * 6.0, 1.0);
			gull.setNoActionTime(0);
		}

		/** {@code hunter} has run into the ball at its nose: it takes a fish there, if there's one. */
		boolean bite(Mob hunter) {
			Vec3 nose = hunter.position().add(0.0, hunter.getBbHeight() * 0.5, 0.0);
			double reach = 1.0 + hunter.getBbWidth() * 0.6;
			for (Mob f : this.fish) {
				if (f.isAlive() && f.distanceToSqr(nose) < reach * reach && !WildSea.hooked(f)) {
					this.level.sendParticles(PowersCompat.blood(0x8A2020, 0.9F), f.getX(), f.getY(), f.getZ(), 8, 0.3, 0.2, 0.3, 0.0);
					this.level.sendParticles(ParticleTypes.BUBBLE, f.getX(), f.getY(), f.getZ(), 10, 0.4, 0.3, 0.4, 0.1);
					this.level.playSound(null, f.getX(), f.getY(), f.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.8F, 0.7F);
					f.discard();
					return true;
				}
			}
			return false;
		}
	}

	/** Where fish {@code i} of {@code of} is in a ball {@code radius} wide turned by {@code turned} radians: spread evenly over a flattened ball, inner and outer. */
	static Vec3 spot(Vec3 middle, int i, int of, double turned, double radius) {
		double up = 1.0 - 2.0 * (i + 0.5) / of, flat = Math.sqrt(1.0 - up * up), a = i * 2.39996 + turned;
		double r = radius * (0.62 + 0.38 * ((i * 7) % 10) / 9.0);
		return middle.add(Math.cos(a) * flat * r, up * r * 0.75, Math.sin(a) * flat * r);
	}

	/** Sets a bird that has a way of flying apart from walking (Alex's Mobs') to flying. */
	private static void fly(Mob bird) {
		try {
			bird.getClass().getMethod("setFlying", boolean.class).invoke(bird, true);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (it takes off by itself, then)
		}
	}

	/** Swims {@code fish} toward {@code to}, {@code fast} blocks a tick at most, facing the way it goes. */
	private static void swim(Mob fish, Vec3 to, double fast, float turn) {
		Vec3 way = to.subtract(fish.position()).scale(0.25);
		if (way.length() > fast) {
			way = way.normalize().scale(fast);
		}
		fish.getNavigation().stop();
		if (fish.getY() + fish.getBbHeight() > Stacked.seaLevel((ServerLevel)fish.level()) - 0.3 && way.y > 0.0) {
			way = new Vec3(way.x, 0.0, way.z);
		}
		fish.setDeltaMovement(way);
		if (way.horizontalDistanceSqr() > 1.0E-4) {
			float yaw = Mth.approachDegrees(fish.getYRot(), (float)(Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F, turn);
			fish.setYRot(yaw);
			fish.setYBodyRot(yaw);
			fish.setYHeadRot(yaw);
		}
	}

	/** A small fish keeping its place in the turning ball, and parting before a hunter. It leaves for good once a hook has it. */
	private static final class Swirl extends Goal {
		private final Ball ball;
		private final Mob fish;
		private final int place;

		Swirl(Ball ball, Mob fish, int place) {
			this.ball = ball;
			this.fish = fish;
			this.place = place;
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			return this.ball.on() && this.fish.isInWater() && !WildSea.hooked(this.fish);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			Vec3 to = spot(this.ball.middle, this.place, FISH, this.ball.age * TURN, this.ball.radius());
			for (Entity h : this.ball.hunters) {
				Vec3 off = to.subtract(h.position());
				double d = off.length();
				if (d < PART && d > 0.01) {
					to = to.add(off.scale((PART - d) / d));
				}
			}
			swim(this.fish, to, SWIM, 24.0F);
		}
	}

	/** A hunter herding the ball round, and running through it every few seconds to feed. */
	private static final class Run extends Goal {
		private final Ball ball;
		private final Mob hunter;
		private double at;
		private int wait, running, taken;
		private Vec3 through = Vec3.ZERO;

		Run(Ball ball, Mob hunter, double at) {
			this.ball = ball;
			this.hunter = hunter;
			this.at = at;
			this.wait = 40 + hunter.getRandom().nextInt(RUN_EVERY + RUN_MORE);
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			return this.ball.on() && this.hunter.isInWater() && this.hunter.getTarget() == null && !WildSea.hooked(this.hunter);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			if (this.running > 0) {
				this.running--;
				swim(this.hunter, this.through, CHARGE, 18.0F);
				if (this.taken < MOUTHFUL && this.running % 4 == 0 && this.ball.bite(this.hunter)) {
					this.taken++;
				}
				if (this.running == 0 || this.hunter.position().distanceToSqr(this.through) < 2.0) {
					this.running = 0;
					this.wait = RUN_EVERY + this.hunter.getRandom().nextInt(RUN_MORE);
					Vec3 off = this.hunter.position().subtract(this.ball.middle);
					this.at = Math.atan2(off.z, off.x);
				}
				return;
			}
			if (--this.wait <= 0) {
				// through the middle and out the other side
				Vec3 off = this.ball.middle.subtract(this.hunter.position());
				Vec3 way = off.lengthSqr() < 0.01 ? new Vec3(1.0, 0.0, 0.0) : off.normalize();
				this.through = this.ball.middle.add(way.scale(CIRCLE));
				this.running = 60;
				this.taken = 0;
				return;
			}
			this.at += CRUISE / CIRCLE;
			swim(this.hunter, this.ball.middle.add(Math.cos(this.at) * CIRCLE, -0.8 + Math.sin(this.at * 2.0), Math.sin(this.at) * CIRCLE), CRUISE * 1.8, 10.0F);
		}
	}
}
