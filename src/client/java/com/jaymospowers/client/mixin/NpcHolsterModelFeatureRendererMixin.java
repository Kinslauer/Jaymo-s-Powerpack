package com.jaymospowers.client.mixin;

import com.jaymospowers.client.armory.NpcHolsterClient;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Right after a model animates to be drawn (the body, and each armour piece): an NPC's draw or holstering (NpcHolsterClient). */
@Mixin(ModelFeatureRenderer.class)
abstract class NpcHolsterModelFeatureRendererMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
		shift = At.Shift.AFTER))
	private void jaymospowers$holsterArm(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		NpcHolsterClient.applyModel(submit.model(), submit.state());
	}
}
