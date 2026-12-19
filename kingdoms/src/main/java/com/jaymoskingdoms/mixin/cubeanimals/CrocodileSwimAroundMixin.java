package com.jaymoskingdoms.mixin.cubeanimals;

import com.jaymoskingdoms.wild.CrocodileSearch;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.Level;
import net.suprk.ufauna.entity.ai.crocodile.CrocodileSwimAroundGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The crocodile picks somewhere to swim only in loaded water ({@link CrocodileSearch}). */
@Mixin(CrocodileSwimAroundGoal.class)
abstract class CrocodileSwimAroundMixin {
	@WrapOperation(method = "findAndStartPath", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;hasChunk(II)Z"))
	private boolean jaymoskingdoms$loadedColumn(Level level, int chunkX, int chunkZ, Operation<Boolean> original) {
		return CrocodileSearch.loaded(level, chunkX, chunkZ) && original.call(level, chunkX, chunkZ);
	}
}
