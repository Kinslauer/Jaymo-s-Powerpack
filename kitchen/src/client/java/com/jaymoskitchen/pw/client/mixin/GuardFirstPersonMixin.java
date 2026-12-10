package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.client.MotionSettings;
import com.jaymoskitchen.pw.combat.Armed;
import com.jaymoskitchen.pw.combat.Guard;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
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
 * (0.17.67) Your own weapon guard in first person: the blade turned across in front of you (vanilla draws blocking only
 * for shields, so a sword held up looked like nothing happened).
 * <p>
 * The guard sits low enough to keep the center of the viewport clear, follows your eyes and turns ({@link GuardTrack}),
 * and snaps into the impact line with a kickback recoil when a blow lands on your blade ({@link Armed#MET}): tight and
 * sharp on a parry, heavier pushback on a plain block.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class GuardFirstPersonMixin {
	@Unique
	private static final float SHIFT_X = -0.14F, SHIFT_Y = 0.04F, YAW = 28.0F, PITCH = -68.0F, ROLL = 58.0F;
	@Unique
	private static final float IMPACT_TICKS = 7.0F;

	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void jaymoskitchen$guardPose(CallbackInfo ci, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) InteractionHand hand,
		@com.llamalad7.mixinextras.sugar.Local(argsOnly = true) ItemStack stack, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) PoseStack pose) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !player.isUsingItem() || player.getUsedItemHand() != hand || !Guard.weaponGuard(stack)
			|| com.jaymoskitchen.pw.armory.HammerSlam.charging(player)) {
			return;
		}
		boolean right = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT);
		float side = right ? 1.0F : -1.0F;
		float[] track = com.jaymoskitchen.pw.client.combat.GuardTrack.offset(player);
		float rx = 0.0F, ry = 0.0F, rz = 0.0F, rYaw = 0.0F, rPitch = 0.0F, rRoll = 0.0F;
		Armed.Met met = player.getAttached(Armed.MET);
		if (met != null) {
			float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
			float since = player.level().getGameTime() - met.time() + partial;
			if (since >= 0.0F && since < IMPACT_TICKS) {
				// sharp snap in on the first tick, smooth spring back to guard
				float rise = KMth.clamp(since / 1.2F, 0.0F, 1.0F);
				float fade = 1.0F - KMth.clamp((since - 1.2F) / (IMPACT_TICKS - 1.2F), 0.0F, 1.0F);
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
			}
		}
		pose.translate(side * SHIFT_X + track[0] + rx, SHIFT_Y + track[1] + ry, rz);
		pose.rotateDegrees(Axis.YP, side * YAW + track[2] + rYaw);
		pose.rotateDegrees(Axis.XP, PITCH + track[3] + rPitch);
		pose.rotateDegrees(Axis.YP, side * ROLL + rRoll);
	}
}
