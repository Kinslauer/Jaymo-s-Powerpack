package com.jaymoskingdoms.mixin.moogspaths;

import com.jaymoskingdoms.RegionalStyles;
import com.jaymoskingdoms.SharedPools;
import com.jaymoskingdoms.Stacked;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Moog's Paths works out which town a spot really holds by drawing from the spot's structure set the way the game does,
 * but it reads the set from the registry. Our shared spawn pool ({@link SharedPools}) has every mod's villages drawn from
 * one set in the world, so Moog's Paths drew only vanilla's five (the Epic towns) and found one at spots where another
 * mod's village really stands: a road would start from a town that isn't there. Here it draws from the pool the world
 * uses ({@link SharedPools#drawnFrom}), weighted for the continent as the world weights it ({@link RegionalStyles}), so its roads leave the towns that are really built.
 */
@Pseudo
@Mixin(targets = "com.finndog.moogs_paths.world.StructureAnchors", remap = false)
abstract class PathsSharedPoolMixin {
	@Redirect(method = "generate", at = @At(value = "INVOKE",
		target = "Lcom/finndog/moogs_paths/data/MoogsPathsDatapackRegistries;vanillaStructureSet(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/resources/Identifier;)Ljava/util/Optional;"),
		require = 0)
	private static Optional<StructureSet> jaymoskingdoms$drawnFrom(RegistryAccess access, Identifier id, ServerLevel level, Identifier same,
		int chunkX, int chunkZ) {
		Optional<StructureSet> set = access.lookupOrThrow(Registries.STRUCTURE_SET).get(ResourceKey.create(Registries.STRUCTURE_SET, id))
			.map(h -> h.value());
		if (set.isEmpty()) {
			return set;
		}
		Stacked.Ground band = Stacked.overworldBand(level);
		ChunkGeneratorStructureState state = band != null ? band.structures() : level.getChunkSource().getGeneratorState();
		StructureSet drawn = SharedPools.drawnFrom(state, set.get());
		return Optional.of(new StructureSet(RegionalStyles.weighted(state, new ChunkPos(chunkX, chunkZ), level.dimension(), drawn.structures()),
			drawn.placement()));
	}
}
