package com.jaymospowers.client;

import com.jaymospowers.core.Kneel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * Andy (2026-12-06): "drop the camera a bit more on the knee". In first person, down on one knee in the low crouch
 * ({@link Kneel}: crouched and still for {@link Kneel#KNEEL_AFTER} ticks), the view sinks {@link #DROP} below the low
 * crouch's own eyes, eased down as the body settles onto the knee and back up as it rises, at the kneel's own pace
 * ({@code CrouchPose}). Worked out here from the same rule as the server's, since in first person nothing draws the body
 * that {@code CrouchPose} would read it from.
 */
public final class KneelCamera {
	/** How much lower the view sits on the knee than in the low crouch (blocks). */
	static final float DROP = 0.15F;
	/** How long the view takes to go down onto the knee and to come back up (ticks): the body's {@code CrouchPose.KNEEL_IN}, {@code GET_UP}. */
	static final float DOWN_TICKS = CrouchPose.KNEEL_IN, UP_TICKS = CrouchPose.GET_UP;

	private static float stillSince = -1.0F, last = -1.0F, amount;
	private static int who = -1;

	private KneelCamera() {
	}

	/** How far (blocks) to lower {@code player}'s first-person view this frame for the kneel (0 when not on the knee). */
	public static float drop(Player player, float partialTicks) {
		float now = player.level().getGameTime() + partialTicks;
		if (player.getId() != who) {
			who = player.getId();
			stillSince = -1.0F;
			last = -1.0F;
			amount = 0.0F;
		}
		float dt = last < 0.0F ? 0.0F : Mth.clamp(now - last, 0.0F, 5.0F);
		last = now;
		boolean still = Kneel.crouched(player) && player.getDeltaMovement().horizontalDistanceSqr() < Kneel.STILL * Kneel.STILL
			&& !CrouchPose.ownCrouch(player);
		if (!still) {
			stillSince = -1.0F;
		} else if (stillSince < 0.0F) {
			stillSince = now;
		}
		boolean kneeling = still && now - stillSince >= Kneel.KNEEL_AFTER;
		amount = kneeling ? Math.min(1.0F, amount + dt / DOWN_TICKS) : Math.max(0.0F, amount - dt / UP_TICKS);
		return DROP * PoseBlend.smooth(amount);
	}
}
