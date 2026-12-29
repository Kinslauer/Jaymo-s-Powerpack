package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.others.HushLand;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Hush's woods are old ({@link HushLand#grow}): its great trees go in once all that grows there anyway is in. */
@Mixin(ChunkGenerator.class)
public class OthersLandMixin {
	@Inject(method = "applyBiomeDecoration", at = @At("RETURN"))
	private void jaymospowers$oldWoods(WorldGenLevel level, ChunkAccess chunk, StructureManager structures, CallbackInfo ci) {
		if (HushLand.its(level)) {
			HushLand.grow(level, (ChunkGenerator) (Object) this, chunk);
		}
	}
}
