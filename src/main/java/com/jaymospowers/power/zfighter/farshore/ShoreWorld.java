package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The six worlds of the Far Shore (Andy's picks: "all six"), in the order they come in {@link ZFighterSpace#DESTS}: where each
 * goes round the red sun, how big it is out there, and what's the same wherever it's asked. Their ground is {@link ShoreLand}'s.
 */
public enum ShoreWorld {
	/** One side always noon and burning, the other always night and frozen, a strip of evening between. */
	HALFDAY("halfday", 120.0, 1450.0, 40.0, 0.4),
	/** All sea: mats of weed for land, ore on drowned peaks. */
	FATHOM("fathom", 135.0, 1850.0, -160.0, 2.3),
	/** Two lands facing each other: halfway over, your weight turns round. */
	TWAIN("twain", 105.0, 2200.0, 190.0, 4.4),
	/** A desert melted to glass by lightning. */
	CULLET("cullet", 95.0, 2550.0, -40.0, 1.2),
	/** The body of something with weather on it. */
	LONGBONE("longbone", 150.0, 2300.0, -300.0, 5.6),
	/** Halls without end, still running. */
	WORKS("works", 125.0, 1750.0, 330.0, 3.4);

	/** Home days a world this far out takes to go round once (times how far out it is, over {@link #NEAREST}). */
	private static final double YEAR = 90.0, NEAREST = 1450.0;
	/** How far apart Twain's two lands are laid in the one level, so what's over you is a picture of the other ({@link ShoreLand}). */
	public static final int OTHER = 1 << 20;
	/** Twain: how high the middle is, where weight turns over. */
	public static final int MIDDLE = 124;
	/**
	 * Halfday: how far from the middle of the strip (blocks, east) full noon is, and (west) full night; and how far either way it's evening
	 * (Andy's pick: "about 600 blocks", noon to midnight, "You can stand in the middle and see both", with room for the towns).
	 */
	public static final double STRIP = 300.0, EVENING = 100.0;

	public final String key;
	private final double radius, out, height, begins;

	ShoreWorld(String key, double radius, double out, double height, double begins) {
		this.key = key;
		this.radius = radius;
		this.out = out;
		this.height = height;
		this.begins = begins;
	}

	/** Its place in {@link ZFighterSpace#DESTS}. */
	public int dest() {
		return ZFighterSpace.HALFDAY + this.ordinal();
	}

	/** A dimension of ours by its path. */
	public ResourceKey<Level> level() {
		return ResourceKey.create(Registries.DIMENSION, JaymosPowers.id(this.key));
	}

	/** How big it is in deep space (radius, blocks). */
	public double radius() {
		return this.radius;
	}

	/** Its middle in deep space at home clock time {@code time}. */
	public Vec3 centre(long time) {
		double turn = this.begins + Math.PI * 2.0 * time / (24000.0 * YEAR * this.out / NEAREST);
		return FarShore.SUN.add(Math.cos(turn) * this.out, this.height, Math.sin(turn) * this.out);
	}

	/** The one at place {@code dest} of {@link ZFighterSpace#DESTS}, or null. */
	public static @Nullable ShoreWorld of(int dest) {
		int at = dest - ZFighterSpace.HALFDAY;
		return at >= 0 && at < values().length ? values()[at] : null;
	}

	public static @Nullable ShoreWorld of(@Nullable Level level) {
		if (level == null || !level.dimension().identifier().getNamespace().equals(JaymosPowers.MOD_ID)) {
			return null;
		}
		String path = level.dimension().identifier().getPath();
		for (ShoreWorld world : values()) {
			if (world.key.equals(path)) {
				return world;
			}
		}
		return null;
	}

	/** Whether destination {@code dest} is by the red sun. */
	public static boolean is(int dest) {
		return of(dest) != null;
	}

	/** Halfday: how far into the day it is at {@code x}: 0 full night, a half at the middle of the strip, 1 full noon. */
	public static double day(double x) {
		// (level over the evening, then quickly one or the other)
		double off = Math.abs(x), past = 1.0 - Math.clamp((off - EVENING) / (STRIP - EVENING), 0.0, 1.0);
		return 0.5 + Math.signum(x) * (0.15 * Math.min(1.0, off / EVENING) + 0.35 * (1.0 - past * past));
	}

	/** How high the red sun stands over someone at {@code x} here (radians over the edge of the world; under it when it's less than 0). */
	public double sunHeight(double x) {
		return switch (this) {
			// (it's always in the same place over each spot: you walk to change the hour)
			case HALFDAY -> Math.toRadians(-38.0 + 100.0 * Math.clamp((x + STRIP * 1.5) / (STRIP * 3.0), 0.0, 1.0));
			case FATHOM -> Math.toRadians(24.0);
			case TWAIN -> Math.toRadians(3.0);
			case CULLET -> Math.toRadians(40.0);
			case LONGBONE -> Math.toRadians(16.0);
			case WORKS -> Math.toRadians(11.0);
		};
	}

	/** How bright the open sky is at {@code x} (a share of full day). */
	public float light(double x) {
		return switch (this) {
			case HALFDAY -> (float) (0.2 + 0.8 * Math.clamp((day(x) - 0.12) / 0.5, 0.0, 1.0));
			case WORKS -> 0.62F;
			case LONGBONE -> 0.85F;
			default -> 0.95F;
		};
	}

	/** Where somebody coming down here for the first time stands: open ground near the middle of it, found without making any land. */
	public BlockPos landing(ServerLevel level) {
		// (Twain: beside the Eye, so there's a way back up near by)
		return ShoreLand.of(this, level.getSeed()).landing(this == TWAIN ? 60 : this == WORKS ? 40 : 0, this == WORKS ? 40 : 0);
	}

	/** Its place on the pod's clock. */
	public Vec3 centre() {
		return this.centre(SpaceFlight.clock());
	}
}
