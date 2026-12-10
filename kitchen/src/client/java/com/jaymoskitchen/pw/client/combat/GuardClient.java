package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.client.LockOnClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The guard's lock-on lunge: locked onto a foe a little past your reach, a swing with a weapon steps you in so the blow
 * connects. Fiery Combat deliberately leaves no timing bar or other combat readout on the HUD.
 */
public final class GuardClient {
	/** The lunge: a foe at most this far past your reach (blocks), this close inside it still counts as out. */
	static final double LUNGE_RANGE = 3.0, LUNGE_SLACK = 0.4;
	/** Its speed (blocks a tick): this much per block of gap plus one, between these. */
	static final double LUNGE_PER_BLOCK = 0.3, LUNGE_MIN = 0.35, LUNGE_MAX = 0.9;
	static final int LUNGE_COOLDOWN = 12;

	private static boolean attackWasDown;
	private static int lungeWait;

	private GuardClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(GuardClient::tick);
		// Fiery Combat: no timing bar or other combat readout; guard feedback is bodies, sound and sparks.
	}

	private static void tick(Minecraft minecraft) {
		if (lungeWait > 0) {
			lungeWait--;
		}
		LocalPlayer player = minecraft.player;
		boolean down = minecraft.options.keyAttack.isDown();
		boolean pressed = down && !attackWasDown;
		attackWasDown = down;
		if (pressed && player != null && minecraft.gui.screen() == null && lungeWait <= 0) {
			lunge(player);
		}
	}

	private static void lunge(LocalPlayer player) {
		LivingEntity target = LockOnClient.locked();
		if (target == null || !player.onGround() || player.isUsingItem() || player.isShiftKeyDown() || player.isPassenger()
			|| !player.getMainHandItem().has(DataComponents.WEAPON)) {
			return;
		}
		Vec3 eye = player.getEyePosition();
		double gap = Math.sqrt(target.getBoundingBox().distanceToSqr(eye));
		double reach = player.entityInteractionRange();
		if (gap < reach - LUNGE_SLACK || gap > reach + LUNGE_RANGE) {
			return;
		}
		Vec3 to = target.position().subtract(player.position());
		Vec3 flat = new Vec3(to.x, 0.0, to.z);
		if (flat.lengthSqr() < 1.0E-4) {
			return;
		}
		double speed = KMth.clamp((gap - reach + 1.0) * LUNGE_PER_BLOCK, LUNGE_MIN, LUNGE_MAX);
		Vec3 dir = flat.normalize();
		player.setDeltaMovement(dir.x * speed, player.getDeltaMovement().y, dir.z * speed);
		lungeWait = LUNGE_COOLDOWN;
	}

}
