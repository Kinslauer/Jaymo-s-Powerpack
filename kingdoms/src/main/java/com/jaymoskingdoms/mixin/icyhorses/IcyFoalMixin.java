package com.jaymoskingdoms.mixin.icyhorses;

import com.jaymoskingdoms.equestrian.Equestrian;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * BhBreedHorse creates its foal directly without calling AbstractHorse#setOffspringAttributes;
 * run Kingdoms' foal inheritance (Equine stats and Herding sex) on the new foal here.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.entity.BhBreedHorse", remap = false)
abstract class IcyFoalMixin {
	@Inject(method = "getBreedOffspring(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/AgeableMob;)Lnet/minecraft/world/entity/AgeableMob;",
		at = @At("RETURN"), require = 0)
	private void jaymoskingdoms$inheritEquine(ServerLevel level, AgeableMob partner, CallbackInfoReturnable<AgeableMob> cir) {
		if (cir.getReturnValue() instanceof AbstractHorse baby) {
			Equestrian.foal((AbstractHorse)(Object)this, partner, baby);
		}
	}
}
