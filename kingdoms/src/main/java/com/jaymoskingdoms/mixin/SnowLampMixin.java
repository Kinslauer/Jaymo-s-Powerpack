package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.disasters.SnowGround;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Snow within reach of a lamp, torch or fire melts a layer at a time ({@link SnowGround#lamp}). */
@Mixin(SnowLayerBlock.class)
abstract class SnowLampMixin {
	@Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$lampMelt(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
		if (SnowGround.lamp(state, level, pos)) {
			ci.cancel();
		}
	}
}
