package com.jaymospowers.buildblocks.mixin;

import com.jaymospowers.buildblocks.Waterlogging;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FlowerBedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FlowerBedBlock.class)
abstract class FlowerBedWaterMixin {
	@Inject(method = "createBlockStateDefinition", at = @At("TAIL"))
	private void jaymospowers$water(StateDefinition.Builder<Block, BlockState> builder, CallbackInfo ci) {
		Waterlogging.groundCover(builder);
	}

	@ModifyReturnValue(method = "getStateForPlacement", at = @At("RETURN"))
	private BlockState jaymospowers$placed(BlockState state, BlockPlaceContext context) {
		return Waterlogging.groundWater(state, context.getLevel().getFluidState(context.getClickedPos()));
	}
}
