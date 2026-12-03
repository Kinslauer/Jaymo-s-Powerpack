package com.jaymoskingdoms.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Spectating someone (a spectator's left click on them) from outside them (Andy, 2026-12-03: "make the left click entity
 * spectate zoom and right click draggable so you can still see around, right now it locks your fov to where they are
 * looking"). The camera no longer sits in their eyes turning as they turn: it hangs back from them ({@link #START} blocks,
 * behind and above where they faced when you started) and stays where you put it while they move about. Hold the right
 * mouse button and drag to swing it round them; the wheel brings it in or takes it out ({@link #NEAREST} to
 * {@link #FARTHEST}); a wall between pulls it in. Sneak to stop spectating, as ever. The NPC dev views ({@code NpcEyesClient},
 * {@link ScanViewClient}) follow whoever you spectate.
 */
public final class SpectateOrbit {
	/** How far the camera hangs back (blocks): to start, the nearest and the farthest; one wheel notch moves it this far. */
	static final double START = 4.5, NEAREST = 1.5, FARTHEST = 16.0, ZOOM_STEP = 0.75;
	/** How far above them it looks down to start (degrees); how far up or down it may swing. */
	static final float START_PITCH = 20.0F, MOST_PITCH = 89.0F;
	/** The camera keeps this far off a wall it's pulled in by (blocks). */
	static final double OFF_WALL = 0.2;

	private static int following = -1;
	private static float yaw, pitch;
	private static double distance = START;

	private SpectateOrbit() {
	}

	/** Whom you're spectating, if anyone (a spectator whose camera is someone living). */
	static @Nullable LivingEntity subject(Minecraft minecraft) {
		Entity camera = minecraft.getCameraEntity();
		return minecraft.player != null && minecraft.player.isSpectator() && camera != minecraft.player && camera instanceof LivingEntity living
			&& living.isAlive() ? living : null;
	}

	/**
	 * The mouse turned by {@code yawDegrees}, {@code pitchDegrees} while spectating someone: dragged with the right button
	 * held, the camera swings round them; otherwise it stays put. True when it took the turn (nothing else turns).
	 */
	public static boolean turn(double yawDegrees, double pitchDegrees) {
		Minecraft minecraft = Minecraft.getInstance();
		if (subject(minecraft) == null || minecraft.gui.screen() != null) {
			return false;
		}
		if (minecraft.mouseHandler.isRightPressed()) {
			yaw = Mth.wrapDegrees(yaw + (float) yawDegrees);
			pitch = Mth.clamp(pitch + (float) pitchDegrees, -MOST_PITCH, MOST_PITCH);
		}
		return true;
	}

	/** The wheel while spectating someone brings the camera in (up) or out (down). True when it took the scroll. */
	public static boolean scroll(double yOffset) {
		Minecraft minecraft = Minecraft.getInstance();
		if (yOffset == 0.0 || subject(minecraft) == null || minecraft.gui.screen() != null) {
			return false;
		}
		distance = Mth.clamp(distance - yOffset * ZOOM_STEP, NEAREST, FARTHEST);
		return true;
	}

	/** Where the camera is and how it's turned ({x, y, z, yaw, pitch}) while spectating someone; null otherwise. */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		LivingEntity subject = subject(minecraft);
		if (subject == null || minecraft.level == null) {
			following = -1;
			return null;
		}
		if (subject.getId() != following) {
			following = subject.getId();
			yaw = subject.getYRot();
			pitch = START_PITCH;
			distance = START;
		}
		Vec3 target = subject.getPosition(partialTicks).add(0.0, subject.getBbHeight() * 0.85, 0.0);
		Vec3 forward = Vec3.directionFromRotation(pitch, yaw);
		Vec3 want = target.subtract(forward.scale(distance));
		BlockHitResult wall = minecraft.level.clip(new ClipContext(target, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, subject));
		double back = distance;
		if (wall.getType() == HitResult.Type.BLOCK) {
			back = Math.max(OFF_WALL, wall.getLocation().distanceTo(target) - OFF_WALL);
		}
		Vec3 at = target.subtract(forward.scale(back));
		return new double[] {at.x, at.y, at.z, yaw, pitch};
	}
}
