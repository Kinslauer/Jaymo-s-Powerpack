package com.jaymospowers.core.fx;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fire's look, from GlitchyTurtle's Avatar Addon's fire effects (GPL-3.0, see {@code licenses/avatar-addon}), drawn in our
 * typed effects. Andy's pick (2026-12-09): no blue flame, so every colour here is orange to red.
 * <ul>
 * <li>{@link #blast}: a ball of flame bursting, with a ring and a smoke cloud.</li>
 * <li>{@link #jet}: a short tongue of flame from the hands or feet the way {@code way} points (boosters, a jump).</li>
 * <li>{@link #beam}: a long burning beam (Combustion Beam's line).</li>
 * <li>{@link #molten}: the ground glowing molten at a spot (Magma Surge's ring).</li>
 * </ul>
 */
public final class FireFx {
	/** Flame's colours: the hot yellow heart, the orange body and the deep red edge, molten rock, and the char it cools to. */
	public static final int HEART = 0xFFD25A, FLAME = 0xFF7A1A, EDGE = 0xC8321A, MOLTEN = 0xFF5A14, CHAR = 0x3A1A10;

	private FireFx() {
	}

	/** A ball of flame bursting at {@code at}, {@code radius} across. */
	public static void blast(ServerLevel level, Vec3 at, float radius) {
		MagicFx.blast(level, at, radius, FLAME, 9);
		MagicFx.blast(level, at, radius * 0.55F, HEART, 6);
		MagicFx.ring(level, at, null, radius * 1.15F, EDGE, 10);
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, Math.round(10 + radius * 6), radius * 0.35, radius * 0.35, radius * 0.35, 0.08);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.4, at.z, Math.round(4 + radius * 2), radius * 0.3, radius * 0.3, radius * 0.3, 0.02);
	}

	/** A tongue of flame from {@code at} the way {@code way} points ({@code null}: straight down). */
	public static void jet(ServerLevel level, Vec3 at, @Nullable Vec3 way, float size) {
		Vec3 dir = way == null || way.lengthSqr() < 1.0E-6 ? new Vec3(0.0, -1.0, 0.0) : way.normalize();
		Vec3 tip = at.add(dir.scale(0.8 * size));
		MagicFx.stroke(level, at, tip, null, 0.22F * size, FLAME, 4);
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 0, dir.x, dir.y, dir.z, 0.25 * size);
		level.sendParticles(MagicFx.EMBER, tip.x, tip.y, tip.z, 2, 0.1, 0.1, 0.1, 0.03);
	}

	/** A burning beam from {@code from} to {@code to}, {@code width} across. */
	public static void beam(ServerLevel level, Vec3 from, Vec3 to, float width, int ticks) {
		MagicFx.beam(level, from, to, width, FLAME, ticks);
		MagicFx.beam(level, from, to, width * 0.45F, HEART, ticks);
		double length = from.distanceTo(to);
		for (int i = 0; i < Math.min(24, (int)length); i += 2) {
			Vec3 p = from.lerp(to, i / Math.max(1.0, length));
			level.sendParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 1, width * 0.3, width * 0.3, width * 0.3, 0.01);
		}
	}

	/** The ground at {@code at} glowing molten for {@code ticks}. */
	public static void molten(ServerLevel level, Vec3 at, float radius, int ticks) {
		MagicFx.scorch(level, at, null, radius, MOLTEN, CHAR, ticks);
		level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 0.1, at.z, 1, radius * 0.3, 0.0, radius * 0.3, 0.0);
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.1, at.z, 2, radius * 0.3, 0.05, radius * 0.3, 0.02);
	}
}
