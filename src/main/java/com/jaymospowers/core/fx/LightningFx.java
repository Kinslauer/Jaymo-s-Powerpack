package com.jaymospowers.core.fx;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Lightning's look, from GlitchyTurtle's Avatar Addon's lightning lines (GPL-3.0, see {@code licenses/avatar-addon}),
 * drawn in our typed effects ({@link MagicFx#bolt}, rings, blasts and sparks): jagged forked channels, never a straight line.
 * <ul>
 * <li>{@link #strike}: a bolt down out of the sky onto a spot, forks splitting off it, and the flash where it lands.</li>
 * <li>{@link #arcs}: short crackling arcs jumping about a spot (a stunned body, a struck block).</li>
 * <li>{@link #zigzag}: a jagged line of {@code points} kinks from one spot to another (a sweep, a burst from the hand).</li>
 * </ul>
 */
public final class LightningFx {
	/** The bolt's white-hot core and its pale yellow glow. */
	public static final int CORE = 0xF4F7FF, GLOW = 0xFFE45A;
	/** How high a strike starts above where it lands (blocks). */
	static final double SKY = 22.0;

	private LightningFx() {
	}

	/** A bolt down out of the sky onto {@code at}, with a fork or two, and the flash where it lands. */
	public static void strike(ServerLevel level, Vec3 at, int color) {
		RandomSource random = level.getRandom();
		Vec3 top = at.add(random.nextGaussian() * 2.0, SKY, random.nextGaussian() * 2.0);
		MagicFx.bolt(level, top, at, 0.35F, color, 8);
		for (int i = 0; i < 2; i++) {
			// forks split off a third of the way down and die out in the air
			Vec3 from = top.lerp(at, 0.3 + 0.3 * random.nextDouble());
			Vec3 to = from.add(random.nextGaussian() * 4.0, -4.0 - random.nextDouble() * 5.0, random.nextGaussian() * 4.0);
			MagicFx.bolt(level, from, to, 0.15F, color, 6);
		}
		MagicFx.blast(level, at.add(0.0, 0.3, 0.0), 1.6F, color, 6);
		MagicFx.ring(level, at.add(0.0, 0.05, 0.0), null, 2.4F, color, 10);
		level.sendParticles(MagicFx.spark(color, 1.0F), at.x, at.y + 0.3, at.z, 20, 0.6, 0.3, 0.6, 0.25);
	}

	/** Short arcs crackling about {@code at}, within {@code radius}. */
	public static void arcs(ServerLevel level, Vec3 at, double radius, int count, int color) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < count; i++) {
			Vec3 a = at.add(random.nextGaussian() * radius * 0.5, random.nextGaussian() * radius * 0.5, random.nextGaussian() * radius * 0.5);
			Vec3 b = a.add(random.nextGaussian() * radius * 0.6, random.nextGaussian() * radius * 0.6, random.nextGaussian() * radius * 0.6);
			MagicFx.bolt(level, a, b, 0.06F, color, 3);
		}
	}

	/** A jagged run of lightning from {@code from} to {@code to}, kinked {@code points} times up to {@code jitter} blocks aside. */
	public static void zigzag(ServerLevel level, Vec3 from, Vec3 to, int points, double jitter, int color) {
		RandomSource random = level.getRandom();
		Vec3 last = from;
		for (int i = 1; i <= points; i++) {
			Vec3 next = from.lerp(to, i / (double)points);
			if (i < points) {
				next = next.add(random.nextGaussian() * jitter, random.nextGaussian() * jitter * 0.6, random.nextGaussian() * jitter);
			}
			MagicFx.bolt(level, last, next, 0.1F, color, 4);
			last = next;
		}
	}
}
