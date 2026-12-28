package com.jaymoskingdoms.mixin.naturalist;

import com.jaymoskingdoms.CrabLegion;
import net.minecraft.world.entity.TamableAnimal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The town musician cues Naturalist's own dance during the feast. */
@Pseudo
@Mixin(targets = "com.crispytwig.naturalist.world.entity.animal.crab.Crab", remap = false)
abstract class CrabDanceMixin {
	@Inject(method = "isJukeboxNearby()Z", at = @At("HEAD"), cancellable = true, remap = false)
	private void jaymoskingdoms$feast(CallbackInfoReturnable<Boolean> cir) {
		if (((TamableAnimal)(Object)this).getAttachedOrElse(CrabLegion.DANCE, false)) {
			cir.setReturnValue(true);
		}
	}
}
