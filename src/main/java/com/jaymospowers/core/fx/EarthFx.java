package com.jaymospowers.core.fx;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * The earth and metal looks (after the Avatar Addon's earth set, GlitchyTurtle, GPL-3.0: the ideas only, drawn with our own
 * {@link MagicFx} shapes): a stone spike breaking up out of the ground, the shockwave that runs over the ground with the
 * cracks it leaves, rocks pulled up to the hand, a stone shield, a metal cable and a burst of metal.
 */
public final class EarthFx {
	/** Grey stone, the dark of a fresh crack, bright metal, the glow of molten rock. */
	public static final int STONE = 0x8F867A, CRACK = 0x3A3128, METAL = 0xB8C2CC, MAGMA = 0xFF6A1A;

	private EarthFx() {
	}

	/** A spike of stone {@code height} tall breaking up out of the ground at {@code base}, {@code scale} thick (1 a block). */
	public static void spike(ServerLevel level, Vec3 base, double height, float scale) {
		MagicFx.boulder(level, base.add(0.0, -0.6, 0.0), base.add(0.0, height * 0.7, 0.0), scale, STONE, 10);
		MagicFx.beam(level, base.add(0.0, -0.2, 0.0), base.add(0.0, height, 0.0), 0.22F * scale, STONE, 18);
		MagicFx.shardBurst(level, base.add(0.0, 0.3, 0.0), 4, 1.4F * scale, 0.7F, STONE, 10);
		MagicFx.scorch(level, base.add(0.0, 0.02, 0.0), null, 0.9F * scale, CRACK, CRACK, 60);
	}

	/** A shockwave over the ground at {@code at} out to {@code radius}, the ground cracking under it. */
	public static void quake(ServerLevel level, Vec3 at, float radius) {
		MagicFx.ring(level, at.add(0.0, 0.05, 0.0), null, radius, STONE, 12);
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), null, radius * 0.6F, CRACK, 8);
		MagicFx.scorch(level, at.add(0.0, 0.02, 0.0), null, radius * 0.55F, CRACK, CRACK, 80);
		MagicFx.shardBurst(level, at.add(0.0, 0.3, 0.0), Math.max(4, Math.round(radius * 2.0F)), radius * 0.8F, 0.8F, STONE, 12);
	}

	/** Rocks torn up from the ground under {@code ground} flying to {@code hand}. */
	public static void collect(ServerLevel level, Vec3 ground, Vec3 hand) {
		MagicFx.shard(level, ground, hand, 0.8F, STONE, 5);
	}

	/** A stone shield standing before {@code at}, facing {@code facing}. */
	public static void shield(ServerLevel level, Vec3 at, Vec3 facing, float radius) {
		MagicFx.sigil(level, at, facing, radius, STONE, 14);
		MagicFx.boulder(level, at.add(0.0, -1.0, 0.0), at, radius * 0.8F, STONE, 6);
	}

	/** A taut metal cable from {@code from} to {@code to}, held {@code ticks}. */
	public static void cable(ServerLevel level, Vec3 from, Vec3 to, int ticks) {
		MagicFx.beam(level, from, to, 0.035F, METAL, ticks);
	}

	/** A burst of metal shards at {@code at}. */
	public static void metalBlast(ServerLevel level, Vec3 at, float radius) {
		MagicFx.blast(level, at, radius, METAL, 8);
		MagicFx.shardBurst(level, at, 6, radius, 0.5F, METAL, 10);
	}
}
