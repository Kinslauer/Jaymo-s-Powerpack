package com.jaymospowers.client.mixin;

import com.jaymospowers.client.MotionSettings;
import com.jaymospowers.client.combat.GuardHold;
import com.jaymospowers.client.combat.GuardTrack;
import com.jaymospowers.combat.Armed;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Your own weapon guard in first person: the weapon laid along the guard it's held in ({@link GuardHold}: across under the
 * crosshair, over it, low at the foe's knees, couched at their face, or hanging). It follows your eyes and turns
 * ({@link GuardTrack}), and kicks back along the impact line when a blow lands on your blade ({@link Armed#MET}): tight and
 * sharp on a parry, heavier pushback on a plain block.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class GuardFirstPersonMixin {
	@Unique
	private static final float IMPACT_TICKS = 7.0F;

	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void jaymospowers$guardPose(CallbackInfo ci, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) InteractionHand hand,
		@com.llamalad7.mixinextras.sugar.Local(argsOnly = true) ItemStack stack, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) PoseStack pose) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !GuardHold.holds(player, hand, stack)
			|| com.jaymospowers.armory.HammerSlam.charging(player)) {
			return;
		}
		boolean right = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT);
		float side = right ? 1.0F : -1.0F;
		float[] track = GuardTrack.offset(player);
		float rx = 0.0F, ry = 0.0F, rz = 0.0F, rYaw = 0.0F, rPitch = 0.0F, rRoll = 0.0F;
		Armed.Met met = player.getAttached(Armed.MET);
		if (met != null) {
			float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
			float since = player.level().getGameTime() - met.time() + partial;
			if (since >= 0.0F && since < IMPACT_TICKS) {
				// sharp snap in on the first tick, smooth spring back to guard
				float rise = Mth.clamp(since / 1.2F, 0.0F, 1.0F);
				float fade = 1.0F - Mth.clamp((since - 1.2F) / (IMPACT_TICKS - 1.2F), 0.0F, 1.0F);
				float k = rise * fade * fade * (MotionSettings.reduced() ? 0.35F : 1.0F);
				float weight = met.parried() ? 0.65F : 1.2F;
				rz = 0.12F * weight * k;
				rx = -side * 0.035F * weight * k;
				rRoll = side * (met.parried() ? -14.0F : 16.0F) * k;
				rYaw = side * (met.parried() ? 10.0F : -12.0F) * k;
				if (met.line() == Armed.HIGH) {
					ry = 0.08F * k;
					rPitch = -16.0F * k;
				} else if (met.line() == Armed.LOW) {
					ry = -0.08F * k;
					rPitch = 18.0F * k;
				} else {
					rPitch = (met.parried() ? -6.0F : 10.0F) * k;
				}
				if (!Float.isNaN(met.angle())) {
					// (Andy's pick p2) over toward where the blade came in
					rx += Mth.sin(met.angle() * Mth.DEG_TO_RAD) * 0.06F * k;
				}
			}
		}
		GuardHold.pose(player, stack, pose, side, new float[] {track[0] + rx, track[1] + ry, rz},
			new float[] {track[2] + rYaw, track[3] + rPitch, rRoll});
	}
}
