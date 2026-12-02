package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.titans.Titans;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.CauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An empty cauldron filled by the world (falling snow, or lava dripping from pointed dripstone) tells
 * {@link Titans#cauldronFilled}: a cauldron standing on amethyst makes a frost or magma sigil.
 */
@Mixin(CauldronBlock.class)
abstract class TitanSigilCauldronMixin {
	@Inject(method = "handlePrecipitation", at = @At("TAIL"))
	private void jaymoskingdoms$frostSigil(BlockState state, Level level, BlockPos pos, Biome.Precipitation precipitation, CallbackInfo ci) {
		if (level instanceof ServerLevel server) {
			Titans.cauldronFilled(server, pos);
		}
	}

	@Inject(method = "receiveStalactiteDrip", at = @At("TAIL"))
	private void jaymoskingdoms$magmaSigil(BlockState state, Level level, BlockPos pos, Fluid fluid, CallbackInfo ci) {
		if (level instanceof ServerLevel server) {
			Titans.cauldronFilled(server, pos);
		}
	}
}
