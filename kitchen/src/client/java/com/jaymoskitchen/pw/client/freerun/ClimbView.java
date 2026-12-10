package com.jaymoskitchen.pw.client.freerun;

import com.jaymoskitchen.freerun.KitchenFreerun;
import com.jaymoskitchen.pw.client.ViewToggles;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Climbing in first person (Powers' Climbing view, brought over for Kitchen's own freerunning): your eyes sit right up
 * against the wall, so the view slides back off it a little, straight out from the wall whichever way you look, the way
 * you'd stand on a ladder. It slides back in when you let go. On while clinging to a wall ({@link FreerunClient#clinging})
 * or climbing a ladder, vine or rope bare-handed ({@link ClimbFirstPerson#onLadder}), and only with the wheel's climbing
 * view switch on ({@link ViewToggles#climb}). Placed from {@code MountClimbCameraMixin}. Render thread only.
 */
public final class ClimbView {
	/** How far the view slides back from the wall (blocks); less if something's behind you. */
	public static final double DISTANCE = 0.35;
	/** Room kept between the view and anything behind it. */
	private static final double CLEARANCE = 0.12;
	/** How far past the body a wall still counts as held (blocks). */
	private static final double REACH = 0.12;
	/** How fast the view eases out to the wall's distance and back in (per second). */
	private static final float RATE_OUT = 7.0F, RATE_IN = 9.0F;

	private static float pull;
	private static long lastNanos;
	/** The way out from the last wall held (kept while the view slides back in). */
	private static int awayX, awayZ;

	private ClimbView() {
	}

	/**
	 * How far to move the view this frame (world blocks, sideways only), easing toward where it should be. Called once a
	 * frame while the camera is placed in first person; null for no change.
	 */
	public static @Nullable Vec3 offset(@Nullable Entity entity, Vec3 eyes) {
		long now = System.nanoTime();
		float dt = lastNanos == 0L ? 0.0F : Math.min(0.1F, (now - lastNanos) / 1.0E9F);
		lastNanos = now;
		if (!(entity instanceof LocalPlayer player)) {
			pull = 0.0F;
			return null;
		}
		boolean want = ViewToggles.climb() && KitchenFreerun.enabled()
			&& (FreerunClient.clinging() || ClimbFirstPerson.onLadder(player));
		if (want) {
			int[] wall = wall(player);
			if (wall != null) {
				awayX = -wall[0];
				awayZ = -wall[1];
			}
		}
		if (awayX == 0 && awayZ == 0) {
			want = false;
		}
		float rate = want ? RATE_OUT : RATE_IN;
		pull += ((want ? 1.0F : 0.0F) - pull) * (1.0F - (float)Math.exp(-dt * rate));
		if (!want && pull < 0.01F) {
			pull = 0.0F;
		}
		if (pull <= 0.0F) {
			return null;
		}
		// slide back, but never into a block behind you
		double distance = DISTANCE * pull;
		Vec3 to = eyes.add(awayX * (distance + CLEARANCE), 0.0, awayZ * (distance + CLEARANCE));
		HitResult hit = player.level().clip(new ClipContext(eyes, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
		if (hit.getType() != HitResult.Type.MISS) {
			distance = Math.max(0.0, Math.min(distance, hit.getLocation().distanceTo(eyes) - CLEARANCE));
		}
		return new Vec3(awayX * distance, 0.0, awayZ * distance);
	}

	/** The wall held: of the walls touching the player, the one they face most, as {dx, dz}; null if there's none. */
	private static int @Nullable [] wall(LocalPlayer player) {
		AABB box = player.getBoundingBox();
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		double lookX = -Mth.sin(yaw), lookZ = Mth.cos(yaw);
		int[] best = null;
		double bestFacing = -2.0;
		for (int i = 0; i < 4; i++) {
			int dx = i == 0 ? 1 : i == 1 ? -1 : 0;
			int dz = i == 2 ? 1 : i == 3 ? -1 : 0;
			AABB reach = box.expandTowards(dx * REACH, 0.0, dz * REACH).deflate(0.0, 0.01, 0.0);
			if (player.level().noCollision(player, reach)) {
				continue;
			}
			double facing = dx * lookX + dz * lookZ;
			if (facing > bestFacing) {
				bestFacing = facing;
				best = new int[] {dx, dz};
			}
		}
		return best;
	}
}
