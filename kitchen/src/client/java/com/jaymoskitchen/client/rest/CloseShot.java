package com.jaymoskitchen.client.rest;

import com.jaymoskitchen.KMth;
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
 * The close shot of two in one bed ({@link CuddleClient}; Andy's pick u1, "a close camera shot"), Cuddle Together's numbers as
 * Jaymo's Kingdoms has them: the camera leaves the pillow and rises over the bed beside the two heads, swaying slowly, so you
 * see the pair of you. Leaving bed, or the morning, puts the view straight back in your eyes. Kingdoms widens it out to its
 * night time-lapse circle; Vanilla+ has no time-lapse (the night is skipped as in vanilla), so the shot stays close. It keeps
 * clear of blocks and inside the room: a wall or ceiling in the way brings it in nearer the bed.
 */
public final class CloseShot {
	/**
	 * This far (blocks) from the spot it looks at, this high (degrees) and this far round from along the bed, swaying this much
	 * either way over this long (ms); it rises in this long (ms). The spot is up off the bed and toward its foot by these (blocks).
	 */
	static final float CLOSE_DISTANCE = 2.0F, CLOSE_ELEVATION = 60.0F, CLOSE_YAW = 35.0F, CLOSE_SWAY = 10.0F;
	static final long CLOSE_SWAY_MS = 16000L, CLOSE_RISE_MS = 1600L;
	static final double CLOSE_UP = 0.6, CLOSE_FOOT = 0.65, CLOSE_ACROSS = -0.02;
	/** Blocks the camera may climb to get out of a block, and how near a block it may come. */
	static final int MOST_LIFT = 6;
	static final double CLEARANCE = 0.3;
	/** Points checked along the way out from the two of you to where the camera would sit. */
	static final int PATH_CHECKS = 24;

	private static boolean active;
	private static long startMs;
	private static float startYaw;

	private CloseShot() {
	}

	/**
	 * Where the camera goes this frame, from the pillow view it has now ({@code eye}, {@code eyeYaw}, {@code eyePitch}), or null
	 * when the shot is off. Returns {x, y, z, yaw, pitch}.
	 */
	public static double[] frame(Minecraft minecraft, Vec3 eye, float eyeYaw, float eyePitch, float partialTicks) {
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isSleeping() || !CuddleClient.closeShot(minecraft)) {
			active = false;
			return null;
		}
		long now = Util.getMillis();
		if (!active) {
			active = true;
			startMs = now;
			// (the pillow view looks along the bed)
			startYaw = eyeYaw;
		}
		float rise = KMth.clamp((now - startMs) / (float) CLOSE_RISE_MS, 0.0F, 1.0F);
		double a = startYaw * Mth.DEG_TO_RAD;
		// (along the bed from the pillow: the way the pillow view looks)
		Vec3 foot = new Vec3(-Math.sin(a), 0.0, Math.cos(a)), across = new Vec3(foot.z, 0.0, -foot.x);
		Vec3 spot = new Vec3(Mth.lerp(partialTicks, player.xo, player.getX()), Mth.lerp(partialTicks, player.yo, player.getY()),
			Mth.lerp(partialTicks, player.zo, player.getZ())).add(foot.scale(CLOSE_FOOT)).add(across.scale(CLOSE_ACROSS)).add(0.0, CLOSE_UP, 0.0);
		float sway = Mth.sin((float) ((now - startMs) % CLOSE_SWAY_MS) / CLOSE_SWAY_MS * Mth.TWO_PI) * CLOSE_SWAY;
		double cr = (startYaw + CLOSE_YAW + sway) * Mth.DEG_TO_RAD;
		double cu = CLOSE_ELEVATION * Mth.DEG_TO_RAD;
		double flat = Math.cos(cu) * CLOSE_DISTANCE;
		Vec3 out = new Vec3(spot.x + Math.sin(cr) * flat, spot.y + Math.sin(cu) * CLOSE_DISTANCE, spot.z - Math.cos(cr) * flat);
		// (Andy, 2026-12-11: the view went "within the wall, instead of right over the bed") a wall or ceiling in the way brings
		// the camera in toward the two of you, so it stays in the room; only with no room at all over the bed does it climb
		Vec3 inRoom = clearToward(minecraft.level, spot, out);
		if (inRoom != null) {
			out = inRoom;
		}
		for (int lift = 0; inRoom == null && lift < MOST_LIFT && blocked(minecraft.level, out); lift++) {
			out = out.add(0.0, 1.0, 0.0);
		}
		Vec3 to = spot.subtract(out);
		float lookYaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float lookPitch = (float) (-(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG));
		float p = Mth.smoothstep(rise);
		Vec3 at = eye.lerp(out, p);
		return new double[] {at.x, at.y, at.z, Mth.rotLerp(p, eyeYaw, lookYaw), Mth.lerp(p, eyePitch, lookPitch)};
	}

	/**
	 * The furthest point from {@code from} toward {@code to} that a camera can reach without coming nearer a block than
	 * {@link #CLEARANCE} on the way ({@code to} itself when nothing is in the way), or null when even the first step off
	 * {@code from} is blocked.
	 */
	static @Nullable Vec3 clearToward(Level level, Vec3 from, Vec3 to) {
		@Nullable Vec3 last = null;
		for (int i = 1; i <= PATH_CHECKS; i++) {
			Vec3 at = from.lerp(to, i / (double) PATH_CHECKS);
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
