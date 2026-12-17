package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.freerun.WeaponStabClient;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Your own wall stab in first person (Andy's pick): the blade up at the top of the view, dug into the wall, on the side
 * of the screen the wall is on, so it crosses over as you look around; looking away from the wall it's out of sight.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class WeaponStabFirstPersonMixin {
	/** Up the view and in (blocks), across to the wall's side (blocks at the edge of the view), and the blade's tilt forward (degrees). */
	@Unique
	private static final float UP = 0.6F, IN = -0.15F, ACROSS = 0.45F, TILT = -55.0F;
	/** The wall within this many degrees of the look shows the blade; past it, it's behind you. */
	@Unique
	private static final float SEEN = 100.0F;

	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void jaymoskitchen$stabPose(CallbackInfo ci, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) InteractionHand hand,
		@com.llamalad7.mixinextras.sugar.Local(argsOnly = true) PoseStack pose) {
		LocalPlayer player = Minecraft.getInstance().player;
		Direction wall = player == null ? null : WeaponStabClient.wall();
		if (wall == null || hand != InteractionHand.MAIN_HAND) {
			return;
		}
		boolean right = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
		float rel = Mth.wrapDegrees(wall.toYRot() - player.getYRot());
		if (Math.abs(rel) > SEEN) {
			pose.translate(0.0F, 4.0F, 0.0F);
			return;
		}
		// across: the wall's side of the view (+ right), measured from the hand the blade is drawn in
		float across = Mth.clamp(rel / 60.0F, -1.0F, 1.0F) * ACROSS - (right ? ACROSS * 0.5F : -ACROSS * 0.5F);
		// the higher you look, the lower the blade sits (it stays up on the wall, over your head)
		float up = UP - Math.max(0.0F, -player.getXRot()) / 90.0F * 0.4F;
		pose.translate(across, up, IN);
		pose.rotateDegrees(Axis.YP, -rel * 0.5F);
		pose.rotateDegrees(Axis.XP, TILT);
	}
}
