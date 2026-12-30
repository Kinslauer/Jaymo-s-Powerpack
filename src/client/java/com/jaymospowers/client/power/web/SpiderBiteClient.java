package com.jaymospowers.client.power.web;

import com.jaymospowers.power.web.SpiderBite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

/**
 * The hands of someone a crater spider's bite is working through ({@link SpiderBite}): brushing a wall in the air, they stick. You
 * hang there a moment, and creep up it while you push at it; Sneak lets go. They slip after {@link SpiderBite#HOLD} ticks,
 * and need the ground (or another wall) before they'll hold again.
 */
final class SpiderBiteClient {
	/** Creeping up (blocks a tick), and settling down once they start to slip. */
	private static final double CREEP = 0.09, SLIP = -0.06;
	private static int held;

	private SpiderBiteClient() {
	}

	static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.isPaused() || !SpiderBite.sensing(player)) {
			held = 0;
			return;
		}
		if (player.onGround() || player.isInWater() || player.isPassenger() || player.getAbilities().flying) {
			held = 0;
			return;
		}
		Input input = player.input.keyPresses;
		Vec3 v = player.getDeltaMovement();
		if (!player.horizontalCollision || input.shift() || player.onClimbable() || v.y > 0.12 || held > SpiderBite.HOLD + 20) {
			return;
		}
		if (held++ == 0) {
			WebSwing.play(player, SoundEvents.SPIDER_STEP, 0.7F, 1.4F);
		}
		boolean slipping = held > SpiderBite.HOLD;
		player.setDeltaMovement(v.x * 0.6, slipping ? SLIP : input.forward() ? CREEP : 0.0, v.z * 0.6);
		player.resetFallDistance();
	}
}
