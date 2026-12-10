package com.jaymoskingdoms.client.mixin.fieldguide;

import com.evandev.fieldguide.client.manager.ClientTextManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A page's text: what the player wrote (or nothing; the pack's pages start blank), then the words others put on it, drawn
 * here from what the server sent ({@link com.jaymoskingdoms.client.fieldguide.FieldGuideClientTies#words}): a ranger's or
 * the old druid's word, the bestiary's lines, what a plant is good for.
 */
@Mixin(value = ClientTextManager.class, remap = false)
abstract class FieldGuideWordsMixin {
	@Inject(method = "getEntryDescription(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/String;", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$words(Object entry, String variantId, CallbackInfoReturnable<String> cir) {
		cir.setReturnValue(com.jaymoskingdoms.client.fieldguide.FieldGuideClientTies.words(entry, cir.getReturnValue()));
	}
}
