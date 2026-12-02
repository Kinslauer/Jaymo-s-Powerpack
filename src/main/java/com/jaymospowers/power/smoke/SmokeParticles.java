package com.jaymospowers.power.smoke;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Fate;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The particles a Smoke user's smoke throws off. Plain and ascended smoke throw off {@link #STEAM}: our own particle
 * drawn with vanilla's geyser poof sprites (the thick puffs over potent sulfur on lava), but moving like smoke, where
 * it's thrown, and grey (the client's {@code SmokeSteam}). A corrupted (not ascended) user's smoke keeps the campfire
 * smoke it had. The gas itself ({@link SmokeField}) is drawn the same for everyone.
 */
public final class SmokeParticles {
	/** Puffs in a gout (Vapour Form's legs going up), and how fast they're thrown up. */
	static final int GOUT = 12;
	static final double GOUT_SPEED = 0.35;

	public static final SimpleParticleType STEAM = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosPowers.id("smoke_steam"),
		FabricParticleTypes.simple(false));

	private SmokeParticles() {
	}

	/** A thin curl of smoke peeling off: drawn by the client's {@code SmokeWisp} (our own curl textures), turning as it drifts. */
	public static final SimpleParticleType WISP = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosPowers.id("smoke_wisp"),
		FabricParticleTypes.simple(false));

	/** Registers {@link #STEAM} and {@link #WISP} (by loading this class). */
	static void init() {
	}

	/** Corrupted smoke (smog) keeps its old particles. */
	static boolean old(Player owner) {
		return owner != null && Fate.isCorrupted(owner) && !Fate.isAscended(owner);
	}

	/** A puff of {@code owner}'s smoke: steam, or {@code old} for a corrupted user. */
	public static ParticleOptions puff(Player owner, ParticleOptions old) {
		return old(owner) ? old : STEAM;
	}

	/**
	 * A ring of {@code owner}'s smoke rolling out along the ground from {@code at} before it rises (a bomb's burst, a
	 * screen's first gout): {@code count} puffs thrown outward at {@code speed}.
	 */
	public static void ring(ServerLevel level, Player owner, Vec3 at, int count, double speed) {
		var puff = puff(owner, net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE);
		for (int i = 0; i < count; i++) {
			double a = (i + level.getRandom().nextDouble() * 0.6) / count * Math.PI * 2.0;
			double s = speed * (0.8 + 0.4 * level.getRandom().nextDouble());
			// a count of 0 sends the offsets as the puff's direction, times the speed
			level.sendParticles(puff, at.x + Math.cos(a) * 0.4, at.y + 0.1, at.z + Math.sin(a) * 0.4, 0, Math.cos(a), 0.04, Math.sin(a), s);
		}
		for (int i = 0; i < count / 2; i++) {
			double a = level.getRandom().nextDouble() * Math.PI * 2.0;
			level.sendParticles(WISP, at.x + Math.cos(a) * 0.6, at.y + 0.3, at.z + Math.sin(a) * 0.6, 0, Math.cos(a), 0.1, Math.sin(a), speed * 0.7);
		}
	}

	/**
	 * Smoke Step: the body sprays apart into wisps that are drawn across to where it re-forms. Each is thrown so that,
	 * slowing as smoke does, it comes to rest about at {@code to}.
	 */
	public static void stream(ServerLevel level, Player owner, Vec3 from, Vec3 to, int count) {
		Vec3 way = to.subtract(from);
		double distance = way.length();
		if (distance < 0.5) {
			return;
		}
		Vec3 dir = way.scale(1.0 / distance);
		// a wisp keeps 0.92 of its speed a tick, so it travels about 12 times what it starts with
		double speed = Math.min(1.6, distance / 12.0);
		for (int i = 0; i < count; i++) {
			Vec3 at = from.add(level.getRandom().nextGaussian() * 0.3, level.getRandom().nextDouble() * 1.6 - 0.8, level.getRandom().nextGaussian() * 0.3);
			double s = speed * (0.7 + 0.5 * level.getRandom().nextDouble());
			level.sendParticles(i % 3 == 0 ? WISP : puff(owner, net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE), at.x, at.y, at.z, 0,
				dir.x + level.getRandom().nextGaussian() * 0.08, dir.y + level.getRandom().nextGaussian() * 0.08, dir.z + level.getRandom().nextGaussian() * 0.08, s);
		}
	}

	/** A gout of {@code owner}'s smoke thrown up from {@code at} (nothing extra for a corrupted user). */
	public static void gout(ServerLevel level, Player owner, Vec3 at) {
		if (old(owner)) {
			return;
		}
		for (int i = 0; i < GOUT; i++) {
			double speed = GOUT_SPEED * (0.6 + 0.4 * level.getRandom().nextDouble());
			// a count of 0 sends the offsets as the puff's direction, times the speed
			level.sendParticles(STEAM, at.x + level.getRandom().nextGaussian() * 0.25, at.y, at.z + level.getRandom().nextGaussian() * 0.25, 0,
				level.getRandom().nextGaussian() * 0.15, 1.0, level.getRandom().nextGaussian() * 0.15, speed);
		}
	}
}
