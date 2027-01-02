package com.jaymoskitchen.pw.client.mixin.worn;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Immersive Armors hangs its capes where a standing or a crouching body's back is, whatever the body does: one going down to sneak had the cape
 * through its chest plate, and one that crawled or leaned into a blow left it behind. It hangs from the body as it stands, like the game's own
 * cape; how it swings is the mod's own.
 */
@Pseudo
@Mixin(targets = "immersive_armors.client.render.entity.piece.CapePiece", remap = false)
abstract class ImmersiveCapeMixin {
	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER), require = 0)
	private void jaymoskitchen$onTheBack(CallbackInfoReturnable<Integer> cir, @Local(argsOnly = true) PoseStack poses, @Local(argsOnly = true) HumanoidModel<?> body) {
		body.body.translateAndRotate(poses);
	}

	/** (the crouch is in the body) */
	@ModifyExpressionValue(method = "render",
		at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;isCrouching:Z"), require = 0)
	private boolean jaymoskitchen$crouched(boolean crouching) {
		return false;
	}
}
