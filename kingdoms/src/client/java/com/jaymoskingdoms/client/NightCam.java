package com.jaymoskingdoms.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The view while the night runs by ({@link com.jaymoskingdoms.Timelapse}): once everyone needed is asleep, the camera
 * leaves the pillow and drifts up and out over the bed, then circles it slowly so you watch the world hurry on until
 * the sun is up. Dragging the mouse swings it round and up or down, the scroll wheel brings it nearer or further. The
 * pull-out and the circling run on real time, not ticks, since the world's ticks are sped up. Leaving bed, or the
 * morning, puts the view straight back in your eyes. The camera never shows the inside of a wall: where the pull-out
 * passes through walls or a roof the screen dips to black ({@link #veil}) and comes up again outside, and wherever it
 * settles it keeps clear of blocks. The close shot of two in one bed stays inside the room: a wall or ceiling in the way
 * brings it in nearer the bed.
 */
public final class NightCam {
	/** How far from the bed the camera settles (blocks) and the nearest and furthest the wheel takes it. */
	static final float DISTANCE = 18.0F, DISTANCE_MIN = 6.0F, DISTANCE_MAX = 48.0F, ZOOM_STEP = 2.0F;
	/** How far above level it looks down on the bed (degrees), and the most a drag tilts that either way. */
	static final float ELEVATION = 30.0F, ELEVATION_MIN = 5.0F, ELEVATION_MAX = 80.0F;
	/** Milliseconds the pull-out takes, and degrees a second the camera circles the bed once out. */
	static final long PULL_MS = 3500L;
	static final float ORBIT_DEG_PER_SEC = 3.0F;
	/** Blocks the camera may climb to get out of solid ground or walls. */
	static final int MOST_LIFT = 24;
	/** How near a block the camera may come (blocks), checks along the pull-out, and how much of the pull-out the dip to black fades over. */
	static final double CLEARANCE = 0.3;
	static final int PATH_CHECKS = 64;
	static final float VEIL_EDGE = 0.12F;

	/**
	 * The close shot of two in one bed ({@link CuddleClient}), Cuddle Together's numbers: this far (blocks) from the spot it
	 * looks at, this high (degrees) and this far round from along the bed, swaying this much either way over this long (ms);
	 * it rises in this long (ms). The spot is up off the bed and toward its foot by these (blocks).
	 */
	static final float CLOSE_DISTANCE = 2.0F, CLOSE_ELEVATION = 60.0F, CLOSE_YAW = 35.0F, CLOSE_SWAY = 10.0F;
	static final long CLOSE_SWAY_MS = 16000L, CLOSE_RISE_MS = 1600L;
	static final double CLOSE_UP = 0.6, CLOSE_FOOT = 0.65, CLOSE_ACROSS = -0.02;
	/** Points checked on the way out from the two of them to the close camera, which a wall or ceiling brings nearer. */
	static final int CLOSE_CHECKS = 24;
	/** Andy's pick: close for this share of the night, then widening out to the circle over the next share. */
	static final float CLOSE_FOR = 1.0F / 3.0F, WIDEN_OVER = 1.0F / 3.0F;
	/** Where the night runs on the overworld clock (ticks of the day): dusk to dawn, for how far through it is. */
	static final long NIGHT_FROM = 12500L, NIGHT_TO = 23500L;

	private static boolean active, close;
	private static long startMs, lastMs;
	private static float startYaw, orbit, distance = DISTANCE, veil;

	private NightCam() {
	}

	/** Whether the free view is on now: asleep (not resting) while the night runs by. */
	public static boolean wanted(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		return player != null && player.isSleeping() && !RestClient.resting && (RestClient.timelapse(minecraft.level) || CuddleClient.closeShot(minecraft));
	}

	public static boolean active() {
		return active;
	}

	/** How black the screen is (0-1) while the pull-out passes through a wall or roof. */
	public static float veil() {
		return active ? veil : 0.0F;
	}

	/** The wheel brings the camera nearer (up) or further (down). */
	public static void zoom(double scroll) {
		distance = Mth.clamp(distance - (float) scroll * ZOOM_STEP, DISTANCE_MIN, DISTANCE_MAX);
	}

	/**
	 * Where the camera goes this frame, from the pillow view it has now ({@code eye}, {@code eyeYaw}, {@code eyePitch}),
	 * or null when the free view is off. Returns {x, y, z, yaw, pitch}.
	 */
	public static double[] frame(Minecraft minecraft, Vec3 eye, float eyeYaw, float eyePitch, float partialTicks) {
		if (!wanted(minecraft)) {
			if (active) {
				active = false;
				distance = DISTANCE;
			}
			return null;
		}
		long now = Util.getMillis();
		if (!active) {
			active = true;
			startMs = now;
			lastMs = now;
			// (the pillow view looks along the bed, so starting there the camera backs away over the headboard)
			startYaw = eyeYaw - RestClient.lookYaw();
			orbit = 0.0F;
			close = CuddleClient.closeShot(minecraft);
		}
		float widen = close ? widen(minecraft) : 1.0F;
		float pull = Mth.clamp((now - startMs) / (float) (close ? CLOSE_RISE_MS : PULL_MS), 0.0F, 1.0F);
		if (pull >= 1.0F) {
			orbit += ORBIT_DEG_PER_SEC * (now - lastMs) / 1000.0F;
		}
		lastMs = now;
		LocalPlayer player = minecraft.player;
		Vec3 bed = new Vec3(Mth.lerp(partialTicks, player.xo, player.getX()), Mth.lerp(partialTicks, player.yo, player.getY()) + 0.4,
			Mth.lerp(partialTicks, player.zo, player.getZ()));
		float yaw = startYaw + orbit + RestClient.lookYaw();
		float elevation = Mth.clamp(ELEVATION - RestClient.lookPitch(), ELEVATION_MIN, ELEVATION_MAX);
		double rad = yaw * Mth.DEG_TO_RAD, up = elevation * Mth.DEG_TO_RAD;
		double flat = Math.cos(up) * distance;
		// (behind where it looks: a camera at yaw looks along -sin, +cos)
		Vec3 out = new Vec3(bed.x + Math.sin(rad) * flat, bed.y + Math.sin(up) * distance, bed.z - Math.cos(rad) * flat);
		Vec3 look = bed;
		if (close && widen < 1.0F) {
			// the two of them, close: up over the bed beside their heads, swaying slowly
			float along = startYaw;
			double a = along * Mth.DEG_TO_RAD;
			// (along the bed from the pillow: the way the pillow view looks)
			Vec3 foot = new Vec3(-Math.sin(a), 0.0, Math.cos(a)), across = new Vec3(foot.z, 0.0, -foot.x);
			Vec3 spot = new Vec3(Mth.lerp(partialTicks, player.xo, player.getX()), Mth.lerp(partialTicks, player.yo, player.getY()),
				Mth.lerp(partialTicks, player.zo, player.getZ())).add(foot.scale(CLOSE_FOOT)).add(across.scale(CLOSE_ACROSS)).add(0.0, CLOSE_UP, 0.0);
			float sway = Mth.sin((float) ((now - startMs) % CLOSE_SWAY_MS) / CLOSE_SWAY_MS * Mth.TWO_PI) * CLOSE_SWAY;
			double cr = (along + CLOSE_YAW + sway + RestClient.lookYaw()) * Mth.DEG_TO_RAD;
			double cu = Mth.clamp(CLOSE_ELEVATION - RestClient.lookPitch(), ELEVATION_MIN, ELEVATION_MAX) * Mth.DEG_TO_RAD;
			double cflat = Math.cos(cu) * CLOSE_DISTANCE;
			Vec3 near = new Vec3(spot.x + Math.sin(cr) * cflat, spot.y + Math.sin(cu) * CLOSE_DISTANCE, spot.z - Math.cos(cr) * cflat);
			// (Andy, 2026-12-11: the view went "within the wall, instead of right over the bed") close, a wall or ceiling in the
			// way brings the camera in toward the two of you so it stays in the room, rather than climbing out over the roof
			Vec3 inRoom = clearToward(minecraft.level, spot, near);
			if (inRoom != null) {
				near = inRoom;
			}
			float w = Mth.smoothstep(widen);
			out = near.lerp(out, w);
			look = spot.lerp(bed, w);
		}
		for (int lift = 0; lift < MOST_LIFT && blocked(minecraft.level, out); lift++) {
			out = out.add(0.0, 1.0, 0.0);
		}
		// (in a stacked world, never over the clouds or out of your band: MapBand.filmCeiling)
		out = new Vec3(out.x, Math.min(out.y, MapBand.filmCeiling(minecraft.level, player.getEyeY())), out.z);
		Vec3 to = look.subtract(out);
		float lookYaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float lookPitch = (float) (-(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG));
		float p = Mth.smoothstep(pull);
		Vec3 at = eye.lerp(out, p);
		veil = pull >= 1.0F ? 0.0F : veil(minecraft.level, eye, out, p);
		return new double[] {at.x, at.y, at.z, Mth.rotLerp(p, eyeYaw, lookYaw), Mth.lerp(p, eyePitch, lookPitch)};
	}

	/**
	 * How far the close shot has widened out to the circle (0 close, 1 out): close for the first {@link #CLOSE_FOR} of the
	 * night, then out over the next {@link #WIDEN_OVER}; while the night isn't running by (waiting for the rest to sleep), close.
	 */
	private static float widen(Minecraft minecraft) {
		if (!RestClient.timelapse(minecraft.level)) {
			return 0.0F;
		}
		long day = Math.floorMod(minecraft.level.getOverworldClockTime(), 24000L);
		float night = Mth.clamp((day - NIGHT_FROM) / (float) (NIGHT_TO - NIGHT_FROM), 0.0F, 1.0F);
		return Mth.clamp((night - CLOSE_FOR) / WIDEN_OVER, 0.0F, 1.0F);
	}

	/**
	 * How black to draw the screen with the camera {@code p} of the way along the pull-out from {@code eye} to {@code out}:
	 * fully black over the stretch that runs through blocks, fading over {@link #VEIL_EDGE} either side of it.
	 */
	private static float veil(Level level, Vec3 eye, Vec3 out, float p) {
		float first = -1.0F, last = -1.0F;
		for (int i = 0; i <= PATH_CHECKS; i++) {
			float q = i / (float) PATH_CHECKS;
			if (blocked(level, eye.lerp(out, q))) {
				if (first < 0.0F) {
					first = q;
				}
				last = q;
			}
		}
		if (first < 0.0F) {
			return 0.0F;
		}
		float outside = Math.max(first - p, p - last);
		return Mth.clamp(1.0F - outside / VEIL_EDGE, 0.0F, 1.0F);
	}

	/**
	 * The furthest point from {@code from} toward {@code to} that a camera can reach without coming nearer a block than
	 * {@link #CLEARANCE} on the way ({@code to} itself when nothing is in the way), or null when even the first step off
	 * {@code from} is blocked.
	 */
	private static @Nullable Vec3 clearToward(Level level, Vec3 from, Vec3 to) {
		@Nullable Vec3 last = null;
		for (int i = 1; i <= CLOSE_CHECKS; i++) {
			Vec3 at = from.lerp(to, i / (double) CLOSE_CHECKS);
			if (blocked(level, at)) {
				return last;
			}
			last = at;
		}
		return last;
	}

	/** Whether a camera at {@code at} would be in a block or nearer one than {@link #CLEARANCE}. */
	private static boolean blocked(Level level, Vec3 at) {
		AABB box = new AABB(at.x - CLEARANCE, at.y - CLEARANCE, at.z - CLEARANCE, at.x + CLEARANCE, at.y + CLEARANCE, at.z + CLEARANCE);
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			BlockState state = level.getBlockState(pos);
			if (state.isAir()) {
				continue;
			}
			AABB local = box.move(-pos.getX(), -pos.getY(), -pos.getZ());
			for (AABB part : state.getCollisionShape(level, pos).toAabbs()) {
				if (part.intersects(local)) {
					return true;
				}
			}
		}
		return false;
	}
}
