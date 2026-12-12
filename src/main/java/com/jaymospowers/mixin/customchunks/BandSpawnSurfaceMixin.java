package com.jaymospowers.mixin.customchunks;

import codx.customchunks.Band;
import codx.customchunks.gen.BandChunks;
import com.bawnorton.mixinsquared.TargetHandler;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * CustomChunks (CodxIO, shipped unchanged, nothing of it copied) picks each band's spawn spot in
 * {@code NaturalSpawner.getRandomPosWithin} through its own hook, which asks {@code PortalBands.surface} for the band's top
 * at a column of the chunk being spawned. That looks the chunk up again ({@code level.getChunk}), though the hook was
 * handed it: 0.4% of the Deck's server thread at sea. This reads the band's top from the chunk the hook was given: the
 * same column of the same loaded chunk, so the same height. If the column were ever outside that chunk, CustomChunks'
 * own lookup runs as before. Without CustomChunks (the dev game) the hook is absent and this applies to nothing.
 */
@Mixin(value = NaturalSpawner.class, priority = 1500)
abstract class BandSpawnSurfaceMixin {
	@TargetHandler(mixin = "codx.mixin.NaturalSpawnerMixin", name = "customchunks$inBand")
	@WrapOperation(method = "@MixinSquared:Handler", require = 0, at = @At(value = "INVOKE", remap = false,
		target = "Lcodx/customchunks/PortalBands;surface(Lnet/minecraft/server/level/ServerLevel;Lcodx/customchunks/Band;Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"))
	private static int jaymospowers$surfaceOfGivenChunk(ServerLevel level, Band band, Heightmap.Types type, int x, int z,
			Operation<Integer> original, @Local(argsOnly = true) LevelChunk chunk) {
		ChunkPos pos = chunk.getPos();
		if (SectionPos.blockToSectionCoord(x) != pos.x() || SectionPos.blockToSectionCoord(z) != pos.z()) {
			return original.call(level, band, type, x, z);
		}
		// what PortalBands.surface does after its lookup: the band's own top of the column, moved to the level's heights
		return band.toAbsolute(BandChunks.height(chunk, band, type, x, z));
	}
}
