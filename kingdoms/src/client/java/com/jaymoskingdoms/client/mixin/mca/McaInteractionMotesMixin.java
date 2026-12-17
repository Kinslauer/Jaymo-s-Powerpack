package com.jaymoskingdoms.client.mixin.mca;

import net.conczin.mca.entity.VillagerEntityMCA;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy (2026-12-17, picks a1, a2): "a down arrow with a heart for negative interactions instead of the previous floating
 * motes". MCA puffs a cloud with a minus (event 15) or a plus (event 16) over a villager whose hearts for someone changed,
 * seen by everyone about. Those motes are dropped: the one whose hearts changed sees a heart bubble instead
 * ({@code ThoughtBubblesClient.felt}, from {@code HeartPopsClient}).
 */
@Mixin(VillagerEntityMCA.class)
abstract class McaInteractionMotesMixin {
	/** MCA's {@code Status.MCA_VILLAGER_NEG_INTERACTION} and {@code MCA_VILLAGER_POS_INTERACTION}. */
	private static final byte NEG = 15, POS = 16;

	@Inject(method = "handleEntityEvent", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$noMotes(byte id, CallbackInfo ci) {
		if (id == NEG || id == POS) {
			ci.cancel();
		}
	}
}
