package com.jaymospowers.core.fx;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The air effects ported from GlitchyTurtle's Avatar Addon (GPL-3.0; credit in {@code licenses/avatar-addon/}), the air
 * half of {@link WaterInkFx}: pale, see-through puffs and rings, built only from typed {@link MagicFx} shapes (ring, blast,
 * stroke, swing, mote) and vanilla's gust, never a recoloured dust.
 * <ul>
 * <li>{@link #blast}: a pushed burst of air ({@code air_blast}, {@code air_blast_pop}).</li>
 * <li>{@link #shockwave}: a flat ring rolling out over the ground ({@code air_shockwave_dynamic}).</li>
 * <li>{@link #ring}: a ring of wind standing across a direction ({@code air_ring}).</li>
 * <li>{@link #rush}: streaks of air along a moving thing ({@code air_rush}).</li>
 * <li>{@link #dodge}: a sidestep's swirl ({@code air_dodge}).</li>
 * <li>{@link #vanish}: a puff where something leaves or comes back ({@code air_vanish}).</li>
 * <li>{@link #doubleJump}: a small ring kicked down under the feet ({@code double_jump}).</li>
 * </ul>
 */
public final class AirFx {
	/** The air's two colours: the pale body of a puff, and its faint blue edge. */
	public static final int AIR = 0xE8F4F8, EDGE = 0xA9DDEB;

	private AirFx() {
	}

	/** A burst of pushed air at {@code at}, {@code radius} across. */
	public static void blast(ServerLevel level, Vec3 at, float radius) {
		MagicFx.blast(level, at, radius, AIR, 8);
		MagicFx.ring(level, at, null, radius * 1.1F, EDGE, 9);
		level.sendParticles(MagicFx.mote(AIR, 0.9F), at.x, at.y, at.z, Math.round(6 + radius * 3), radius * 0.3, radius * 0.3, radius * 0.3, 0.09);
		level.sendParticles(ParticleTypes.GUST, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
	}

	/** A flat ring of air rolling out over the ground from {@code at}, out to {@code radius}. */
	public static void shockwave(ServerLevel level, Vec3 at, float radius) {
		Vec3 low = at.add(0.0, 0.1, 0.0);
		MagicFx.ring(level, low, null, radius, AIR, 12);
		MagicFx.ring(level, low, null, radius * 0.6F, EDGE, 8);
		level.sendParticles(MagicFx.mote(AIR, 0.8F), low.x, low.y + 0.2, low.z, Math.round(8 + radius * 3), radius * 0.4, 0.05, radius * 0.4, 0.12);
	}

	/** A ring of wind standing across {@code facing} at {@code at} (a shot leaving the hand, a lance's mouth). */
	public static void ring(ServerLevel level, Vec3 at, Vec3 facing, float radius) {
		MagicFx.ring(level, at, facing.lengthSqr() < 1.0E-6 ? null : facing.normalize(), radius, AIR, 7);
	}

	/** Streaks of air left by something moving fast from {@code from} to {@code to}. */
	public static void rush(ServerLevel level, Vec3 from, Vec3 to) {
		MagicFx.stroke(level, from, to, null, 0.18F, AIR, 6);
		Vec3 mid = from.lerp(to, 0.5);
		level.sendParticles(MagicFx.mote(EDGE, 0.6F), mid.x, mid.y, mid.z, 2, 0.15, 0.15, 0.15, 0.02);
	}

	/** A sidestep's swirl at {@code at} toward {@code way} (null: no direction, a puff all round). */
	public static void dodge(ServerLevel level, Vec3 at, @Nullable Vec3 way) {
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), null, 1.2F, AIR, 8);
		if (way != null && way.lengthSqr() > 1.0E-4) {
			Vec3 n = way.normalize();
			Vec3 side = new Vec3(-n.z, 0.0, n.x);
			MagicFx.swing(level, at.add(0.0, 0.9, 0.0), n, side, 1.2, 140.0, 0.2F, AIR, 7);
		}
		level.sendParticles(MagicFx.mote(AIR, 0.8F), at.x, at.y + 0.8, at.z, 8, 0.35, 0.4, 0.35, 0.06);
	}

	/** A puff where something vanishes into, or comes back out of, the air. */
	public static void vanish(ServerLevel level, Vec3 at) {
		MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 1.1F, AIR, 10);
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), null, 1.4F, EDGE, 10);
		level.sendParticles(MagicFx.mote(AIR, 1.0F), at.x, at.y + 1.0, at.z, 14, 0.3, 0.6, 0.3, 0.05);
	}

	/** A small ring kicked down under the feet at {@code at} (a jump in the air, a leap off the ground). */
	public static void doubleJump(ServerLevel level, Vec3 at) {
		MagicFx.ring(level, at, null, 0.9F, AIR, 7);
		level.sendParticles(MagicFx.mote(AIR, 0.7F), at.x, at.y, at.z, 6, 0.3, 0.05, 0.3, 0.08);
	}
}
