package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.Stacked;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * High ground is colder by its height over the sea, but in a One Dimension world only as far up as the Overworld goes: the Cloud Sea,
 * the Aether and the sky over it lie hundreds of blocks higher in the same level, and keep their own warmth.
 */
@Mixin(Biome.class)
abstract class BiomeHeightMixin {
	@ModifyVariable(method = "getHeightAdjustedTemperature", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private int jaymoskingdoms$bandsKeepTheirWarmth(int seaLevel, BlockPos pos) {
		return pos.getY() > Stacked.overworldTop() ? pos.getY() : seaLevel;
	}
}
