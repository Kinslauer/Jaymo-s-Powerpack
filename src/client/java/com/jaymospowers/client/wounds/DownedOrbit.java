package com.jaymospowers.client.wounds;

import com.jaymospowers.core.wounds.Downed;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-17): "You also should be able to orbit your camera around your body when you go unconscious instead of it
 * currently being locked in third person". Out cold (passed out, or knocked out), the mouse still doesn't turn the body
 * ({@code DownedLookMixin}, Andy's 2026-11-14 ruling); it swings the view round the body instead, at any height from
 * a little under it to straight above, kept short of walls. Gone out cold in first person, the view goes outside the body
 * for it and back into the eyes on coming to. Out of the body as a ghost, an execution's or an ultimate's film, the view
 * is theirs.
 *
 * <p>The camera is only drawn from somewhere else ({@code DownedOrbitCameraMixin}, after Shoulder Surfing's and before the
 * execution camera's).
 */
public final class DownedOrbit {
	// ===== the knobs ================================================================================================
	/** How far out from the body the view sits (blocks, times the body's size), short of a wall. */
	static final float DISTANCE = 4.0F;
	/** How high over the ground the view turns about, lying (blocks, times the body's size). */
	static final double PIVOT_UP = 0.5;
	/** Lowest (looking up from under the body's level) and highest (looking straight down) the view goes (degrees). */
	static final float PITCH_LOW = -30.0F, PITCH_HIGH = 89.0F;
	/** The mouse's turn to degrees, as the game's own turning of the body ({@code Entity#turn}). */
	static final float TURN = 0.15F;
	// ================================================================================================================

	private static boolean on;
	/** The view's turn about the body (degrees, as an entity's yaw and pitch: the way the view looks). */
	private static float yaw, pitch;
	/** Gone out cold in first person: the view is put back in the eyes on coming to. */
	private static boolean fromEyes;

	private DownedOrbit() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(DownedOrbit::tick);
	}

	/**
	 * Whether this client's player is out cold in their body: passed out or knocked out, not drifting as a ghost, nor carried
	 * off over a shoulder (they look out from there, {@link CarriedEyes}).
	 */
	public static boolean outCold(@Nullable LocalPlayer player) {
		return player != null && Downed.isDowned(player) && !Downed.awake(player) && !OutOfBodyClient.drifting() && !CarriedEyes.active();
	}

	/** Whether this view took the eyes out to orbit (the player was in first person before it). */
	static boolean tookEyes() {
		return on && fromEyes;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		boolean cold = player != null && player.isAlive() && outCold(player) && minecraft.getCameraEntity() == player;
		if (cold && !on) {
			on = true;
			CameraType view = minecraft.options.getCameraType();
			// begin from where the view already is: behind, or in front looking back
			boolean front = view == CameraType.THIRD_PERSON_FRONT;
			yaw = player.getYRot() + (front ? 180.0F : 0.0F);
			pitch = Mth.clamp(front ? -player.getXRot() : player.getXRot(), PITCH_LOW, PITCH_HIGH);
			if (view.isFirstPerson()) {
				fromEyes = true;
				minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			}
		} else if (!cold && on) {
			on = false;
			if (fromEyes && minecraft.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
				minecraft.options.setCameraType(CameraType.FIRST_PERSON);
			}
			fromEyes = false;
		}
	}

	/** The mouse's turn while out cold ({@code DownedLookMixin}): swings the view round, never the body. */
	public static void turn(double yawDelta, double pitchDelta) {
		if (!on) {
			return;
		}
		yaw = Mth.wrapDegrees(yaw + (float) yawDelta * TURN);
		pitch = Mth.clamp(pitch + (float) pitchDelta * TURN, PITCH_LOW, PITCH_HIGH);
	}

	/**
	 * Where the view turns about this frame ({@code DownedOrbitCameraMixin}), with its yaw and pitch: {x, y, z, yaw, pitch,
	 * distance}, or null to leave the view as it is.
	 */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		LocalPlayer player = minecraft.player;
		if (!on || player == null || minecraft.getCameraEntity() != player || minecraft.options.getCameraType().isFirstPerson()
			|| com.jaymospowers.client.finisher.ExecutionCamera.running() || com.jaymospowers.client.UltimateCinematic.filming()
			|| com.jaymospowers.client.BeamCinematic.running()) {
			return null;
		}
		float scale = player.getScale();
		Vec3 feet = player.getPosition(partialTicks);
		// sat up against a wall the body's middle is higher than lying flat
		double up = Math.max(PIVOT_UP, player.getBbHeight() * 0.5) * scale;
		return new double[] {feet.x, feet.y + up, feet.z, yaw, pitch, DISTANCE * scale};
	}
}
