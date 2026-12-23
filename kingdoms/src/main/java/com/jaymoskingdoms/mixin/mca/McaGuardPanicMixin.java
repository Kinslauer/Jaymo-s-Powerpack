package com.jaymoskingdoms.mixin.mca;

import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.brain.VillagerTasksMCA;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (Andy, 2026-12-23, fight-to-safety pick f1) MCA sends any guard under a quarter of its health running six blocks from
 * whatever hurt it, never striking back: the Unlit's acolytes were stabbed all the way down their crypt that way, "running
 * scared when they should be fighting". A guard is never "too hurt" to MCA now; when one falls back is
 * {@code BreakOff}'s alone, and one pressed while falling back fights its way out ({@code FightToSafety}).
 */
@Mixin(VillagerTasksMCA.class)
abstract class McaGuardPanicMixin {
	@Inject(method = "guardTooHurt(Lnet/conczin/mca/entity/VillagerEntityMCA;)Z", at = @At("HEAD"), cancellable = true)
	private static void jaymoskingdoms$neverTooHurt(VillagerEntityMCA villager, CallbackInfoReturnable<Boolean> cir) {
		cir.setReturnValue(false);
	}
}
