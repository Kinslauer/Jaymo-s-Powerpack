package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Loaded;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A block that tells its neighbours its comparator output changed (a vault, a chest, a hopper) passes over a neighbour whose
 * chunk isn't made and loaded, as vanilla means to. Vanilla asks {@code hasChunkAt} first, which in 26.3 is also true of a
 * chunk only scheduled, and then reads the block there, which makes the chunk on the server thread: a trial chamber's vault
 * at the edge of new land held the Deck's server 6.8 s while a player joined a new world (2026-12-21).
 */
@Mixin(Level.class)
abstract class OutputSignalLoadedMixin {
	@WrapOperation(method = "updateNeighbourForOutputSignal",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;hasChunkAt(Lnet/minecraft/core/BlockPos;)Z"))
	private boolean jaymoskingdoms$onlyMade(Level level, BlockPos pos, Operation<Boolean> original) {
		return original.call(level, pos) && Loaded.made(level, pos);
	}
}
