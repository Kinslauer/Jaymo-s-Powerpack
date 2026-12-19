package com.jaymoskingdoms.mixin.cubeanimals;

import com.jaymoskingdoms.wild.CrocodileSearch;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.suprk.ufauna.entity.ai.crocodile.CrocodileMoveToWaterGoal;
import net.suprk.ufauna.entity.custom.CrocodileEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The crocodile's look for water to go back to ({@link CrocodileSearch}): after finding none it waits before it looks
 * again, and it looks only into loaded land. (Each column it reads is in the chunk it checks, so that check is enough.)
 */
@Mixin(CrocodileMoveToWaterGoal.class)
abstract class CrocodileMoveToWaterMixin {
	@Shadow
	@Final
	private CrocodileEntity crocodile;
	@Unique
	private long jaymoskingdoms$lookAgain;

	@WrapOperation(method = "canUse", at = @At(value = "INVOKE",
		target = "Lnet/suprk/ufauna/entity/ai/crocodile/CrocodileMoveToWaterGoal;findWaterTarget()Lnet/minecraft/core/BlockPos;"))
	private BlockPos jaymoskingdoms$lookLessOften(CrocodileMoveToWaterGoal goal, Operation<BlockPos> original) {
		Level level = this.crocodile.level();
		if (level.getGameTime() < this.jaymoskingdoms$lookAgain) {
			return null;
		}
		BlockPos found = original.call(goal);
		if (found == null) {
			this.jaymoskingdoms$lookAgain = CrocodileSearch.next(level, this.crocodile.getRandom());
		}
		return found;
	}

	@WrapOperation(method = "findWaterTarget", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;hasChunk(II)Z"))
	private boolean jaymoskingdoms$loadedColumn(Level level, int chunkX, int chunkZ, Operation<Boolean> original) {
		return CrocodileSearch.loaded(level, chunkX, chunkZ) && original.call(level, chunkX, chunkZ);
	}
}
