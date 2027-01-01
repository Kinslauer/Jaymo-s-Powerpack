package com.jaymospowers.mixin;

import com.jaymospowers.core.Loaded;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A player whose land isn't made yet is in air (see LandUnder). Whoever goes round the players each tick asks what they are
 * in, on a ladder or not, and that read held the whole server still after every teleport, portal and death into new land
 * (one stop of 29 s). The game forgets the answer when the player next ticks, which is once their land is there.
 */
@Mixin(Entity.class)
abstract class LandUnderInBlockMixin {
	@WrapOperation(method = "getInBlockState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
	private BlockState jaymospowers$inAirTillMade(Level level, BlockPos pos, Operation<BlockState> original) {
		if ((Object) this instanceof ServerPlayer && !Loaded.made(level, pos.getX(), pos.getZ())) {
			return Blocks.AIR.defaultBlockState();
		}
		return original.call(level, pos);
	}
}
