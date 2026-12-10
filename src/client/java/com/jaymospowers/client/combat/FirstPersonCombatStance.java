package com.jaymospowers.client.combat;

import com.jaymospowers.armory.ThrowingWeaponItem;
import com.jaymospowers.client.LedgeClient;
import com.jaymospowers.client.armory.TaczFirstPerson;
import com.jaymospowers.client.power.web.FirstPersonCompat;
import com.jaymospowers.combat.Armed;
import com.jaymospowers.combat.CombatStance;
import com.jaymospowers.combat.GuardStances;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

/**
 * First-person combat framing and weapon stances: keeps held weapons and bare fists low and wide in combat mode so the
 * center of the viewport stays unobstructed, gives each weapon class its own ready pose, previews your active
 * {@link GuardStances} line (High / Mid / Low) before you raise your guard, and poses the mid-fight weapon throw wind-up
 * and follow-through.
 */
public final class FirstPersonCombatStance {
	/** Exponential smoothing rate (per second) for weapon stance transitions so switching weapons or lines glides smoothly. */
	private static final float SMOOTH = 14.0F;

	/** The bare fists' guard, from vanilla's own low arm: in toward the middle, up, back toward you (blocks), tipped up, turned in, rolled (degrees). */
	static final float FIST_IN = -0.08F, FIST_UP = 0.1F, FIST_BACK = 0.05F, FIST_TILT = -12.0F, FIST_TURN = -12.0F, FIST_ROLL = 6.0F;

	private static long lastNanos;
	private static float curX, curY, curZ, curPitch, curYaw, curRoll;

	private FirstPersonCombatStance() {
	}

	/**
	 * Applies low-profile FOV framing, weapon-class ready stance, High/Mid/Low preview, and throw wind-up to a held weapon
	 * in first person (called right before {@code ItemStackRenderState#submit}).
	 */
	public static void poseHeld(LocalPlayer player, InteractionHand hand, ItemStack stack, PoseStack pose, float partialTicks) {
		if (stack.isEmpty() || !CombatStance.on(player) || player.isUsingItem() && player.getUsedItemHand() == hand) {
			return;
		}
		if (SpearCouch.spear(stack) || TaczFirstPerson.holdingGun(player)) {
			return;
		}
		Armed.Kind kind = Armed.kind(stack);
		boolean throwingItem = stack.getItem() instanceof ThrowingWeaponItem;
		if (kind == null && !throwingItem) {
			return;
		}
		boolean right = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
		float side = right ? 1.0F : -1.0F;

		// Target framing by weapon class (positive x = outward from center, negative y = lower)
		float tx, ty, tz, tPitch, tYaw, tRoll;
		if (throwingItem) {
			tx = 0.05F;
			ty = -0.05F;
			tz = 0.04F;
			tPitch = -14.0F;
			tYaw = -16.0F;
			tRoll = 10.0F;
		} else if (kind == Armed.Kind.TWO_HAND) {
			// War axe / greatsword: heavy low-outer ready stance keeping center sightline clear
			tx = 0.09F;
			ty = -0.11F;
			tz = -0.02F;
			tPitch = -10.0F;
			tYaw = -12.0F;
			tRoll = -8.0F;
		} else if (kind == Armed.Kind.POLE) {
			tx = 0.08F;
			ty = -0.09F;
			tz = 0.0F;
			tPitch = -8.0F;
			tYaw = -8.0F;
			tRoll = -4.0F;
		} else {
			// One-handed sword: tall, clean upright-angled guard on the outer side
			tx = 0.07F;
			ty = -0.06F;
			tz = 0.02F;
			tPitch = -4.0F;
			tYaw = -14.0F;
			tRoll = 6.0F;
		}

		// Subtle High / Mid / Low guard-stance preview on the main weapon
		if (hand == InteractionHand.MAIN_HAND) {
			int stance = GuardStances.stance(player);
			if (stance == GuardStances.HIGH) {
				ty += 0.07F;
				tx -= 0.02F;
				tPitch -= 12.0F;
				tRoll += 14.0F;
			} else if (stance == GuardStances.LOW) {
				ty -= 0.07F;
				tPitch += 16.0F;
				tRoll -= 12.0F;
			}
			// Mid-fight Q throw wind-up: cock the weapon back and up-outward
			float wind = WeaponThrowClient.windup(partialTicks);
			if (wind > 0.001F) {
				float ease = wind * (2.0F - wind);
				tx += 0.12F * ease;
				ty += 0.16F * ease;
				tz += 0.18F * ease;
				tPitch += 34.0F * ease;
				tYaw -= 18.0F * ease;
				tRoll -= 24.0F * ease;
			}
		}

		if (hand == InteractionHand.MAIN_HAND) {
			float alpha = smoothStep();
			curX = Mth.lerp(alpha, curX, tx);
			curY = Mth.lerp(alpha, curY, ty);
			curZ = Mth.lerp(alpha, curZ, tz);
			curPitch = Mth.lerp(alpha, curPitch, tPitch);
			curYaw = Mth.lerp(alpha, curYaw, tYaw);
			curRoll = Mth.lerp(alpha, curRoll, tRoll);
			tx = curX;
			ty = curY;
			tz = curZ;
			tPitch = curPitch;
			tYaw = curYaw;
			tRoll = curRoll;
		}

		pose.translate(side * tx, ty, tz);
		pose.rotateDegrees(Axis.YP, side * tYaw);
		pose.rotateDegrees(Axis.XP, tPitch);
		pose.rotateDegrees(Axis.ZP, side * tRoll);
	}

	/**
	 * Poses an empty first-person bare arm when in combat mode:
	 * <ul>
	 * <li>During a weapon throw's follow-through, extends the main throwing arm forward and sweeps it down.</li>
	 * <li>When both hands are empty in combat mode, frames both fists cleanly at the bottom corners (leaving the center
	 * viewport clear).</li>
	 * <li>When holding a throwing weapon in the main hand with an empty off-hand, raises the empty off-hand low as a
	 * balance/aim guide.</li>
	 * </ul>
	 * Returns {@code true} if the arm was posed and should be rendered by the caller.
	 */
	public static boolean poseEmptyArm(LocalPlayer player, InteractionHand hand, HumanoidArm arm, PoseStack pose, float partialTicks) {
		if (FirstPersonCompat.bodyShown() || LedgeClient.active() || !CombatStance.on(player)) {
			return false;
		}
		boolean right = arm == HumanoidArm.RIGHT;
		float side = right ? 1.0F : -1.0F;

		// Throw follow-through on main hand
		if (hand == InteractionHand.MAIN_HAND) {
			float follow = WeaponThrowClient.followThrough(partialTicks);
			if (follow > 0.001F) {
				// Snaps forward at start (follow near 1), then eases back down
				float thrust = Mth.sin(follow * Mth.PI);
				pose.translate(side * (-0.12F * thrust), -0.06F - 0.10F * (1.0F - follow), -0.32F * thrust);
				pose.rotateDegrees(Axis.XP, -28.0F * thrust);
				pose.rotateDegrees(Axis.YP, side * 18.0F * thrust);
				return true;
			}
		}

		// Off-hand aim/balance guide when holding a throwing weapon in main hand
		if (hand == InteractionHand.OFF_HAND && player.getMainHandItem().getItem() instanceof ThrowingWeaponItem) {
			pose.translate(side * -0.08F, -0.14F, -0.10F);
			pose.rotateDegrees(Axis.XP, 12.0F);
			pose.rotateDegrees(Axis.YP, side * -18.0F);
			pose.rotateDegrees(Axis.ZP, side * 12.0F);
			return true;
		}

		// Bare-handed combat guard: both fists up in the bottom corners, keeping the center clear. (2026-12-09) Andy: "the
		// fist combat stance seems to have disappeared": sunk 0.13 and tipped 16 degrees down from vanilla's low arm, the
		// fists sat below the screen. Now raised into the corners and tipped up, the way a guard is held.
		if (player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()) {
			int stance = GuardStances.stance(player);
			float stanceY = stance == GuardStances.HIGH ? 0.04F : stance == GuardStances.LOW ? -0.04F : 0.0F;
			float bob = Mth.sin((player.tickCount + partialTicks) * 0.14F) * 0.012F;
			pose.translate(side * FIST_IN, FIST_UP + stanceY + bob, FIST_BACK);
			pose.rotateDegrees(Axis.XP, FIST_TILT);
			pose.rotateDegrees(Axis.YP, side * FIST_TURN);
			pose.rotateDegrees(Axis.ZP, side * FIST_ROLL);
			return true;
		}

		return false;
	}

	private static float smoothStep() {
		long now = System.nanoTime();
		float dt = lastNanos == 0L ? 0.016F : Math.min(0.1F, (now - lastNanos) / 1.0E9F);
		lastNanos = now;
		return 1.0F - (float)Math.exp(-SMOOTH * dt);
	}
}
