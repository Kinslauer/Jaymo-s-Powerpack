package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Force;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only: models of vanilla's keyframes play the clip a case asks for. */
@Mixin(KeyframeAnimation.class)
abstract class ForcedKeyframesMixin {
	@Inject(method = "bake", at = @At("RETURN"))
	private static void flesh$made(final ModelPart root, final AnimationDefinition of, final CallbackInfoReturnable<KeyframeAnimation> cir) {
		Force.made(cir.getReturnValue(), of);
	}

	@Inject(method = {"apply(Lnet/minecraft/world/entity/AnimationState;FF)V", "apply(JF)V", "applyWalk(FFFF)V", "applyStatic()V"}, at = @At("HEAD"), cancellable = true)
	private void flesh$play(final CallbackInfo ci) {
		if (Force.keyframes((KeyframeAnimation) (Object) this)) {
			ci.cancel();
		}
	}
}
