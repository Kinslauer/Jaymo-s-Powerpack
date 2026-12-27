package com.jaymoskingdoms.client.mixin;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemUseAnimation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Someone drinking or eating (a villager at their waterskin, {@code PackWater}) lifts it to their mouth, the head tipped back
 * for a drink: vanilla leaves a mob's arm at its side with the thing in it.
 */
@Mixin(HumanoidModel.class)
abstract class DrinkArmMixin {
	/** The arm's raise and how far in it's brought (radians), the bob of it, the head's tip, and the ticks it takes to come up. */
	@Unique
	private static final float jaymoskingdoms$LIFT = -1.75F, jaymoskingdoms$ACROSS = 0.55F, jaymoskingdoms$BOB = 0.06F, jaymoskingdoms$TIP = 0.25F,
		jaymoskingdoms$RISE = 6.0F;

	@Shadow
	@Final
	public ModelPart head;
	@Shadow
	@Final
	public ModelPart rightArm;
	@Shadow
	@Final
	public ModelPart leftArm;

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
	private void jaymoskingdoms$toTheMouth(HumanoidRenderState state, CallbackInfo ci) {
		if (!state.isUsingItem || state instanceof AvatarRenderState) {
			return;
		}
		HumanoidArm side = state.useItemHand.asArm(state.mainArm);
		ItemUseAnimation use = state.getUseItemStackForArm(side).getUseAnimation();
		if (use != ItemUseAnimation.DRINK && use != ItemUseAnimation.EAT) {
			return;
		}
		boolean right = side == HumanoidArm.RIGHT;
		ModelPart arm = right ? this.rightArm : this.leftArm;
		float up = Mth.clamp(state.ticksUsingItem / jaymoskingdoms$RISE, 0.0F, 1.0F);
		arm.xRot = Mth.lerp(up, arm.xRot, jaymoskingdoms$LIFT + Mth.cos(state.ticksUsingItem * 1.5F) * jaymoskingdoms$BOB);
		arm.yRot = Mth.lerp(up, arm.yRot, right ? -jaymoskingdoms$ACROSS : jaymoskingdoms$ACROSS);
		arm.zRot = Mth.lerp(up, arm.zRot, 0.0F);
		if (use == ItemUseAnimation.DRINK) {
			this.head.xRot -= jaymoskingdoms$TIP * up;
		}
	}
}
