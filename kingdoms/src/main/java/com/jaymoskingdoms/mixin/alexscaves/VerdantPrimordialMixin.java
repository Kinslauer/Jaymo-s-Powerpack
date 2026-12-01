package com.jaymoskingdoms.mixin.alexscaves;

import com.jaymoskingdoms.PrimordialVerdant;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The Verdant World's biome lookups (both of its resolvers, as Alex's Caves wraps them for its cave biomes) also find
 * the Primordial Caves under it ({@link PrimordialVerdant#wrap}); every other biome source is left as it is.
 */
@Mixin(MultiNoiseBiomeSource.class)
abstract class VerdantPrimordialMixin {
	@Inject(method = "createResolver", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$primordialVerdant(Climate.Sampler sampler, CallbackInfoReturnable<BiomeResolver> cir) {
		cir.setReturnValue(PrimordialVerdant.wrap(this, cir.getReturnValue(), sampler));
	}

	@Inject(method = "createResolverForChunk", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$primordialVerdantForChunk(Climate.Sampler sampler, int x, int y, int z, int sizeX, int sizeY, int sizeZ,
			CallbackInfoReturnable<BiomeResolver> cir) {
		cir.setReturnValue(PrimordialVerdant.wrap(this, cir.getReturnValue(), sampler));
	}
}
