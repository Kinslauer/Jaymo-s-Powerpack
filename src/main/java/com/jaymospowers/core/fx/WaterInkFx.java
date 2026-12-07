package com.jaymospowers.core.fx;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Water, Ink, and Ice visual effect compositions ported from GlitchyTurtle's Avatar Addon (GPL-3.0), built strictly
 * from typed {@link MagicFx} primitives (wave, stroke, ring, blast, pool, beam, shard, mote, miasma).
 */
public final class WaterInkFx {
	public static final int WATER = 0x2B7DE9;
	public static final int FOAM = 0xCFE8FF;
	public static final int INK = 0x070A1C;
	public static final int DEEP_INK = 0x10285A;
	public static final int BLOOD = 0x7A0B1C;
	public static final int ICE = 0x8FD3F5;
	public static final int AMETHYST = 0xC48BF0;

	private WaterInkFx() {
	}

	/** Curling tidal wave with trailing spray motes ({@code tidal_wave} / {@code water_wave_dynamic}). */
	public static void tidalWave(ServerLevel level, Vec3 from, Vec3 dir, double distance, float width, int color, int ticks) {
		MagicFx.wave(level, from, dir, distance, width, color, ticks);
		MagicFx.ring(level, from.add(0.0, 0.1, 0.0), Math.max(1.2F, width * 0.55F), FOAM);
		level.sendParticles(MagicFx.mote(FOAM, 0.9F), from.x, from.y + 0.5, from.z, 10, width * 0.25, 0.3, width * 0.25, 0.08);
	}

	/** Curved foam water slice ({@code water_slice}). */
	public static void waterSlice(ServerLevel level, Vec3 center, Vec3 forward, Vec3 side, double radius, int color) {
		MagicFx.swing(level, center, forward, side, radius, 120.0, 0.45F, color, 8);
		MagicFx.swing(level, center, forward, side, radius * 1.05, 110.0, 0.18F, FOAM, 7);
		level.sendParticles(MagicFx.mote(FOAM, 0.8F), center.x + forward.x * radius, center.y, center.z + forward.z * radius, 8, 0.3, 0.2, 0.3, 0.06);
	}

	/** Crisp splash impact with pale ring and droplet shards ({@code water_splash}). */
	public static void waterSplash(ServerLevel level, Vec3 at, float radius, int color) {
		MagicFx.ring(level, at.add(0.0, 0.08, 0.0), radius, FOAM);
		MagicFx.blast(level, at, radius * 0.65F, color, 9);
		MagicFx.shardBurst(level, at.add(0.0, 0.2, 0.0), 4, radius * 0.85F, 0.6F, color, 8);
		level.sendParticles(MagicFx.mote(FOAM, 0.9F), at.x, at.y + 0.25, at.z, Math.round(6 + radius * 4), radius * 0.35, 0.25, radius * 0.35, 0.08);
	}

	/** Heavy outward water eruption ({@code water_outburst}). */
	public static void waterOutburst(ServerLevel level, Vec3 at, float radius, int color) {
		MagicFx.blast(level, at, radius, color, 12);
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), radius * 1.15F, FOAM);
		MagicFx.pool(level, at, radius * 0.85F, color, 40);
		MagicFx.shardBurst(level, at.add(0.0, 0.3, 0.0), 7, radius, 0.75F, color, 10);
	}

	/** Looping water trail droplets along a moving stream ({@code water_trail}). */
	public static void waterTrail(ServerLevel level, Vec3 at, int color) {
		level.sendParticles(MagicFx.mote(color, 0.85F), at.x, at.y, at.z, 3, 0.15, 0.15, 0.15, 0.03);
		level.sendParticles(MagicFx.mote(FOAM, 0.65F), at.x, at.y, at.z, 2, 0.12, 0.12, 0.12, 0.04);
	}

	/** Misty water dodge ring and directional spray ({@code water_dodge}). */
	public static void waterDodge(ServerLevel level, Vec3 at, Vec3 dir, int color) {
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), 1.4F, FOAM);
		if (dir.lengthSqr() > 1.0E-4) {
			Vec3 n = dir.normalize();
			MagicFx.stroke(level, at.add(0.0, 0.9, 0.0), at.add(n.scale(1.8)).add(0.0, 0.9, 0.0), null, 0.3F, color, 7);
		}
		level.sendParticles(MagicFx.mote(FOAM, 0.85F), at.x, at.y + 0.6, at.z, 8, 0.35, 0.35, 0.35, 0.06);
	}

	/** Heavy dark squid-ink burst with lingering ink pool ({@code squid_ink}). */
	public static void squidInk(ServerLevel level, Vec3 at, float radius) {
		MagicFx.blast(level, at, radius * 0.75F, INK, 11);
		MagicFx.ring(level, at.add(0.0, 0.08, 0.0), radius, DEEP_INK);
		MagicFx.pool(level, at, radius * 0.8F, INK, 45);
		level.sendParticles(MagicFx.miasma(INK, 1.9F), at.x, at.y + 0.4, at.z, Math.round(10 + radius * 5), radius * 0.35, 0.35, radius * 0.35, 0.03);
	}

	/** Vanish puff when sinking into or surfacing from dark water ({@code water_vanish}). */
	public static void waterVanish(ServerLevel level, Vec3 at, int color) {
		MagicFx.ring(level, at.add(0.0, 0.08, 0.0), 1.3F, FOAM);
		level.sendParticles(MagicFx.miasma(color, 1.5F), at.x, at.y + 0.6, at.z, 10, 0.3, 0.45, 0.3, 0.02);
		level.sendParticles(MagicFx.mote(FOAM, 0.8F), at.x, at.y + 0.5, at.z, 6, 0.25, 0.3, 0.25, 0.05);
	}

	/** Tether line binding caster and target ({@code life_force_tie}); crimson during full-moon Bloodbending. */
	public static void lifeForceTie(ServerLevel level, Vec3 from, Vec3 to, boolean crimson) {
		int beamColor = crimson ? BLOOD : DEEP_INK;
		int moteColor = crimson ? 0xC41E3A : FOAM;
		MagicFx.beam(level, from, to, crimson ? 0.11F : 0.08F, beamColor, 3);
		Vec3 mid = from.lerp(to, 0.5);
		level.sendParticles(MagicFx.miasma(crimson ? BLOOD : INK, 1.1F), mid.x, mid.y, mid.z, 2, 0.15, 0.15, 0.15, 0.01);
		level.sendParticles(MagicFx.mote(moteColor, 0.65F), to.x, to.y, to.z, 3, 0.25, 0.25, 0.25, 0.03);
	}

	/** Crisp frost breath cone flecks ({@code frost_breath}). */
	public static void frostBreath(ServerLevel level, Vec3 from, Vec3 dir, int color) {
		Vec3 p = from.add(dir.scale(1.4));
		level.sendParticles(MagicFx.mote(color, 0.85F), p.x, p.y, p.z, 4, 0.28, 0.22, 0.28, 0.06);
		level.sendParticles(MagicFx.mote(0xFFFFFF, 0.6F), p.x, p.y, p.z, 2, 0.2, 0.2, 0.2, 0.05);
	}

	/** Erupting spike burst with 3D shards and ground ring ({@code ice_spike}). */
	public static void iceSpikeBurst(ServerLevel level, Vec3 at, float radius, int color) {
		MagicFx.ring(level, at.add(0.0, 0.06, 0.0), radius, color);
		MagicFx.shardBurst(level, at.add(0.0, 0.4, 0.0), 6, radius, 0.9F, color, 10);
		level.sendParticles(MagicFx.mote(color, 0.9F), at.x, at.y + 0.5, at.z, 8, radius * 0.3, 0.4, radius * 0.3, 0.06);
	}
}
