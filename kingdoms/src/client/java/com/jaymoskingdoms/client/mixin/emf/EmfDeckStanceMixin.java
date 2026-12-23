package com.jaymoskingdoms.client.mixin.emf;

import com.jaymoskingdoms.client.sailing.DeckStance;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import traben.entity_model_features.models.animation.state.EMFEntityRenderStateViaReference;

/**
 * Entity Model Features (LGPL-3.0, by Traben) tells a resource pack's animations whether a mob is riding from the mob
 * itself: Fresh Animations would seat every pillager who rides a ship as her crew. On their feet aboard
 * ({@link DeckStance#onFoot}), they aren't riding.
 */
@Mixin(EMFEntityRenderStateViaReference.class)
abstract class EmfDeckStanceMixin {
	@Inject(method = "hasVehicle", at = @At("HEAD"), cancellable = true, remap = false)
	private void jaymoskingdoms$onDeck(CallbackInfoReturnable<Boolean> cir) {
		if ((Object)((EMFEntityRenderStateViaReference)(Object)this).emfEntity() instanceof Entity entity && DeckStance.onFoot(entity)) {
			cir.setReturnValue(false);
		}
	}
}
