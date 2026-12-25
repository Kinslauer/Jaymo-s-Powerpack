package com.jaymoskingdoms.client.mixin.ihg;

import de.immersivehairgrowth.client.HairModelNames;
import de.immersivehairgrowth.data.HairAppearance;
import de.immersivehairgrowth.data.HairState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tied hair is drawn at its own length ({@code HairLooks.appearance}), and the comb's fringe over it is named by that
 * length too, but Immersive Hair Growth has fringes only up to its medium-long, the longest it ties. A fringe doesn't grow
 * with the tail, so longer tied hair wears that one.
 */
@Mixin(HairModelNames.class)
abstract class IhgLongTieMixin {
	@Inject(method = "bangs", at = @At("RETURN"), cancellable = true)
	private static void jaymoskingdoms$longTie(HairAppearance a, CallbackInfoReturnable<String> cir) {
		if (cir.getReturnValue() != null && a.length() > HairState.PLAYABLE_LENGTH) {
			cir.setReturnValue(a.structure() + "_" + HairState.PLAYABLE_LENGTH + "_bangs_" + a.bangs());
		}
	}
}
