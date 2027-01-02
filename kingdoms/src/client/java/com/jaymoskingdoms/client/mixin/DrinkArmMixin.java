package com.jaymoskingdoms.client.mixin;

import com.jaymoskingdoms.client.DrinkPose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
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
	/** The arm's raise and how far in it's brought (radians), the bob of it, and the head's tip. */
	@Unique
	private static final float jaymoskingdoms$LIFT = -1.75F, jaymoskingdoms$ACROSS = 0.55F, jaymoskingdoms$BOB = 0.06F, jaymoskingdoms$TIP = 0.25F;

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
		float[] drink = state.getData(DrinkPose.KEY);
		if (drink == null || state instanceof AvatarRenderState) {
			return;
		}
		boolean right = drink[2] > 0.0F;
		ModelPart arm = right ? this.rightArm : this.leftArm;
		float up = drink[0];
		arm.xRot = Mth.lerp(up, arm.xRot, jaymoskingdoms$LIFT + Mth.cos(drink[4] * 1.5F) * jaymoskingdoms$BOB);
		arm.yRot = Mth.lerp(up, arm.yRot, right ? -jaymoskingdoms$ACROSS : jaymoskingdoms$ACROSS);
		arm.zRot = Mth.lerp(up, arm.zRot, 0.0F);
		if (drink[3] > 0.0F) {
			this.head.xRot -= jaymoskingdoms$TIP * up;
		}
	}
}
