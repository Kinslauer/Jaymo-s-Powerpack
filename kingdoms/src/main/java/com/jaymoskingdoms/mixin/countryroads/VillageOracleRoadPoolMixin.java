package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.PoolPick;
import com.jaymoskingdoms.RoadPool;
import com.jaymoskingdoms.Stacked;
import io.github.profetgit.countryroads.world.FastHeights;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Which village Country Roads joins at a spot, made the world's own, and the village spots shared with Moog's Paths.
 * <ul>
 * <li>Country Roads works out a spot's structure by the game's own draw, but takes the first one that finds a place to
 * stand. The game also needs it to lay its pieces, and in this pack the Epic towns' plains village often finds a place
 * and lays none ({@link PoolPick}): the game then draws again and another mod's village starts. So on a test world
 * Country Roads planned roads to Epic towns at spots where a Dungeons and Taverns village really stood. Here a structure
 * whose pieces don't come out counts as not standing, as in the game, and the draw goes on.</li>
 * <li>Country Roads joins only the villages whose spot drew it ({@link RoadPool}); the others keep Moog's Paths' village
 * roads. A spot of the other draw is answered as one with no village, before anything there is worked out, which also
 * spares half the work of the check above.</li>
 * </ul>
 */
@Mixin(targets = "io.github.profetgit.countryroads.world.VillageOracle", remap = false)
abstract class VillageOracleRoadPoolMixin {
	@Shadow @Final
	private ServerLevel level;
	@Shadow @Final
	private ChunkGeneratorStructureState state;
	@Shadow @Final
	private ThreadLocal<Climate.Sampler> sampler;

	/** A spot that drew Moog's Paths holds no village for Country Roads, whatever stands there (and nothing is worked out). */
	@Inject(method = "compute", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$roadPool(StructureSet set, ChunkPos chunk, CallbackInfoReturnable<Optional<?>> cir) {
		if (!RoadPool.countryRoads(this.state.getLevelSeed(), chunk.x(), chunk.z())) {
			cir.setReturnValue(Optional.empty());
		}
	}

	/** A village found standing whose pieces don't come out: the game would draw the next one here. */
	@Inject(method = "tryGenerate", at = @At("RETURN"), cancellable = true, require = 0)
	private void jaymoskingdoms$laysPieces(StructureSet.StructureSelectionEntry entry, ChunkPos chunk, CallbackInfoReturnable<Optional<?>> cir) {
		Optional<?> found = cir.getReturnValue();
		if (found == null || found.isEmpty()) {
			return;
		}
		Stacked.Ground band = Stacked.overworldBand(this.level);
		Stacked.Ground own = band != null ? band : Stacked.overworldGround(this.level);
		// read in the level's heights, as Country Roads reads its own villages, so its terrain cache answers the
		// pieces' ground (FastHeights) instead of the noise, column by column
		Stacked.Ground ground = new Stacked.Ground(own.generator(), own.randomState(), this.level, own.shift(), own.structures());
		Climate.Sampler climate = this.sampler.get();
		if (!FastHeights.with(() -> PoolPick.stands(this.level.registryAccess(), this.level.getServer().getStructureTemplateManager(), ground,
			climate, this.state.getLevelSeed(), chunk, entry.structure()))) {
			cir.setReturnValue(null);
		}
	}
}
