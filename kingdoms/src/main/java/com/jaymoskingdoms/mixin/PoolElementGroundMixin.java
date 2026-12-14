package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Hearthstead;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * How far up a jigsaw piece its ground lies, for pieces whose ground isn't their bottom layer
 * ({@link Hearthstead#groundLevelDelta}). The game sets a structure's first piece by this (its ground on the surface)
 * and smooths the land around it to the same height, so one number both sinks the piece and levels the land to it.
 */
@Mixin(StructurePoolElement.class)
abstract class PoolElementGroundMixin {
	@Inject(method = "getGroundLevelDelta", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$ground(CallbackInfoReturnable<Integer> cir) {
		if ((Object) this instanceof SinglePoolElement single) {
			int delta = ((SinglePoolElementAccessor) single).jaymoskingdoms$template().left().map(Hearthstead::groundLevelDelta).orElse(0);
			if (delta > 0) {
				cir.setReturnValue(delta);
			}
		}
	}
}
