package com.jaymospowers.power.smoke.mixin;

import com.jaymospowers.power.smoke.SmokeFromFire;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A fire under a roof feeds the room's smoke ({@link SmokeFromFire}). */
@Mixin(FireBlock.class)
abstract class SmokeFromFireMixin {
	@Inject(method = "tick", at = @At("HEAD"))
	private void jaymospowers$roomSmoke(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
		SmokeFromFire.fire(level, pos);
	}
}
