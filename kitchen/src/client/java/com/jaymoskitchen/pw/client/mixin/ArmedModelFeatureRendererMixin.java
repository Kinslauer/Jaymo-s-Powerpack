package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.combat.CombatPoses;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Right after a model animates: the combat's poses (the grapple, a finisher, a guard or the armed stance, a flinch over it: CombatPoses). */
@Mixin(ModelFeatureRenderer.class)
abstract class ArmedModelFeatureRendererMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
		shift = At.Shift.AFTER))
	private void jaymoskitchen$armedPose(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		CombatPoses.apply(submit.model(), submit.state());
	}
}
