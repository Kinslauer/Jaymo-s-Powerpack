package com.jaymoskitchen.client.splat;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Kitchen's block-pixel stains for Jaymo's Powers (Andy's pick, 2026-12-17: Powers' blood paints into Kitchen's stains
 * everywhere, the round sprite pools go). Powers calls these by name (it builds against an older Kitchen), after
 * {@link #claim}: from then on Kitchen's stains, drops and water run in the pack too, with Powers' settings
 * ({@link #settings}). Powers keeps everything it decides (where pools lie and grow, trails, surfaces, footprints, wiping,
 * rain, burning, blood magic); only the look is painted here. Sizes are in blocks.
 */
public final class StainApi {
	private static boolean claimed;
	private static final RandomSource RANDOM = RandomSource.create();

	private StainApi() {
	}

	/** Powers paints its blood here from now on. */
	public static void claim() {
		claimed = true;
	}

	/** Whether Powers has claimed the stains. */
	static boolean claimed() {
		return claimed;
	}

	/** Whether blood is drawn here now. */
	public static boolean on() {
		return BloodSettings.on();
	}

	/** Powers' blood settings: how much (percent, 0 to 200), how opaque (percent, 30 to 100), and whether it's off. */
	public static void settings(int amount, int opacity, boolean off) {
		BloodSettings.fromPowers(amount, opacity, off);
	}

	/**
	 * A pool of {@code color} at {@code x, y, z}, {@code radius} across each way stretched by {@code stretchX, stretchZ}
	 * (a smear), {@code thick} (0 to 1) how thick, {@code glow} hot magma blood.
	 */
	public static void pool(ClientLevel level, double x, double y, double z, int color, float radius, float stretchX, float stretchZ, float thick,
		boolean glow) {
		if (on()) {
			Brush.pool(level, new Vec3(x, y, z), radius, stretchX, stretchZ, thick, color & 0xFFFFFF, glow);
		}
	}

	/** A footprint at {@code x, y, z} turned {@code yaw} (radians), {@code strength} (0 to 1) thick, {@code size} (1 a grown man's). */
	public static void print(ClientLevel level, double x, double y, double z, float yaw, int color, float strength, float size) {
		if (!on()) {
			return;
		}
		BlockPos top = Brush.top(level, Mth.floor(x), y, Mth.floor(z));
		if (top == null) {
			return;
		}
		double surface = top.getY() + level.getBlockState(top).getCollisionShape(level, top).max(Direction.Axis.Y);
		Vec3 point = new Vec3(x, surface, z);
		Stains.print(level, top, point, -Mth.sin(yaw), Mth.cos(yaw), color & 0xFFFFFF, strength, size);
	}

	/** A splat {@code size} across on the wall side {@code face} at {@code at}, and a run down it {@code run} pixels long (0: none). */
	public static void wall(ClientLevel level, Direction face, Vec3 at, int color, float size, int run) {
		if (!on()) {
			return;
		}
		float r = size * 0.5F;
		Brush.side(level, face, at, 0.0F, -1.0F, r * (1.0F + 0.3F * RANDOM.nextFloat()), r, 0.85F, RANDOM.nextFloat() * Mth.TWO_PI, color & 0xFFFFFF,
			false);
		if (run > 0) {
			Brush.run(level, face, at, run, color & 0xFFFFFF, true);
		}
	}

	/** A splat {@code size} across on the underside of a block at {@code at}. */
	public static void ceiling(ClientLevel level, Vec3 at, int color, float size) {
		if (on()) {
			float r = size * 0.5F;
			Brush.side(level, Direction.DOWN, at, 1.0F, 0.0F, r, r * (0.8F + 0.3F * RANDOM.nextFloat()), 0.85F, RANDOM.nextFloat() * Mth.TWO_PI,
				color & 0xFFFFFF, false);
		}
	}

	/** A drop that flew {@code velocity} landed at {@code hit}, painted as a splat (as Kitchen's own drops). */
	public static void splat(ClientLevel level, BlockHitResult hit, Vec3 velocity, int color, float size) {
		if (on()) {
			Stains.splat(level, hit, velocity, color & 0xFFFFFF, size);
		}
	}

	/** An artery's jet landed at {@code hit} flying {@code velocity}: a line along the way it flew, up a wall it meets. */
	public static void jet(ClientLevel level, BlockHitResult hit, Vec3 velocity, int color, float size) {
		if (on()) {
			Brush.jet(level, hit, velocity, color & 0xFFFFFF, size);
		}
	}

	/** Blood magic draws the stain at {@code x, y, z} in: what lies within {@code reach} but past {@code keep} peels away. */
	public static void erode(ClientLevel level, double x, double y, double z, float reach, float keep) {
		Brush.erode(level, new Vec3(x, y, z), reach, Math.max(0.0F, keep));
	}

	/** Wiped, washed or burned: the stains within {@code range} of {@code x, y, z} fade out over {@code ticks}. */
	public static void fade(ClientLevel level, double x, double y, double z, double range, int ticks) {
		Brush.fade(level, new Vec3(x, y, z), range, ticks);
	}

	/** Whether any stain lies within {@code range} of {@code x, y, z}. */
	public static boolean near(ClientLevel level, double x, double y, double z, double range) {
		return Brush.near(new Vec3(x, y, z), range);
	}

	/** Blood ({@code amount}: about a drop's size) falls into the water at {@code x, y, z}: a cloud, and the water reddens. */
	public static void cloud(ClientLevel level, double x, double y, double z, int color, float amount) {
		if (on()) {
			Water.spill(level, x, y, z, color & 0xFFFFFF, amount);
		}
	}

	/**
	 * A drop of {@code color} blood {@code size} big falling from {@code x, y, z} at {@code vx, vy, vz} (blocks a tick), where
	 * the stains run (the Kitchen's own blood, or Powers' painted in): a torn-off head's spine drips this way.
	 */
	public static void drip(double x, double y, double z, double vx, double vy, double vz, int color, float size) {
		if (on() && SplatClient.engine()) {
			Drops.add(x, y, z, vx, vy, vz, color & 0xFFFFFF, size);
		}
	}

	/** One of Powers' drops seen this frame, drawn as a streak. */
	public static void streak(double x, double y, double z, double vx, double vy, double vz, int color, float size) {
		if (on()) {
			Drops.streak(x, y, z, vx, vy, vz, color & 0xFFFFFF, size);
		}
	}

	/**
	 * A drop of {@code color} blood {@code size} big (1 a spray's; Kitchen's drops run 0.5 to 1.3) flying from {@code x, y, z}
	 * at {@code vx, vy, vz} (blocks a tick), landing and staining as Kitchen's own drops do. Nothing while blood is off, or
	 * where no stains run (neither Kitchen's own blood nor Powers' painted in).
	 */
	public static void drop(double x, double y, double z, double vx, double vy, double vz, int color, float size) {
		if (on() && SplatClient.engine()) {
			Drops.add(x, y, z, vx, vy, vz, color & 0xFFFFFF, size);
		}
	}

	/** Whether stains run here now: blood on, and Kitchen's own blood or Powers' painted in. */
	public static boolean painting() {
		return on() && SplatClient.engine();
	}

	/** How much blood this player sees, as a share (0 to 2). */
	public static float amount() {
		return BloodSettings.amount();
	}

	/** Whether this player sees the lighter version of the blood (picked, a shader pack, or Fast graphics). */
	public static boolean reduced() {
		return BloodSettings.reduced();
	}

	/** How opaque stains are drawn, as a share (0.3 to 1). */
	public static float opacity() {
		return BloodSettings.opacity();
	}

	/** The stains' first sheet, ready to draw with: its slot 1 is solid white, to be tinted ({@link #solidU}, {@link #solidV}). */
	public static net.minecraft.resources.Identifier sheet() {
		return StainSheet.ready();
	}

	/** Across the solid slot of {@link #sheet}: {@code a} from 0 to 1. */
	public static float solidU(float a) {
		return StainSheet.u(1, a);
	}

	/** Down the solid slot of {@link #sheet}: {@code b} from 0 to 1. */
	public static float solidV(float b) {
		return StainSheet.v(1, b);
	}
}
