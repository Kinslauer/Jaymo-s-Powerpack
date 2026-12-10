package com.jaymoskitchen.rest.mixin;

import com.jaymoskitchen.rest.SharedBeds;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractBedBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Using a bed another player sleeps in: before vanilla says it's taken, the one asleep there may let you lie down beside them
 * ({@link SharedBeds#useTaken}).
 */
@Mixin(AbstractBedBlock.class)
abstract class BedShareMixin {
	@WrapOperation(method = "useWithoutItem", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/block/AbstractBedBlock;kickVillagerOutOfBed(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Z"))
	private boolean jaymoskitchen$share(AbstractBedBlock self, Level level, BlockPos head, Operation<Boolean> original,
		@Local(argsOnly = true) Player player) {
		if (level instanceof ServerLevel server && player instanceof ServerPlayer joiner
			&& SharedBeds.useTaken(server, head, level.getBlockState(head), self, joiner)) {
			return true;
		}
		return original.call(self, level, head);
	}
}
