package com.jaymospowers.mixin;

import com.jaymospowers.core.ChunkTidy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A new chunk's first tidy-up skips the blocks nothing can change (see ChunkTidy). */
@Mixin(LevelChunk.class)
abstract class ChunkTidyMixin {
	@Inject(method = "postProcessGeneration", at = @At("HEAD"))
	private void jaymospowers$dropSettled(ServerLevel level, CallbackInfo ci) {
		ChunkTidy.drop((LevelChunk) (Object) this);
	}
}
