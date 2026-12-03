package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PoolPick;
import com.jaymoskingdoms.RoadPool;
import io.github.profetgit.countryroads.world.VillageOracle;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Which village Country Roads joins at a spot, made the world's own, and the village spots shared with Moog's Paths.
 * <ul>
 * <li>Country Roads works out a spot's structure by the game's own draw, but takes the first one that finds a place to
 * stand. The game also needs it to lay its pieces, and in this pack the Epic towns' plains village often finds a place
 * and lays none ({@link PoolPick}): the game then draws again and another mod's village starts. So on a test world
 * Country Roads planned roads to Epic towns at spots where a Dungeons and Taverns village really stood. Here a village
 * whose pieces don't come out counts as not standing, as in the game, and the draw goes on.</li>
 * <li>Country Roads joins only the villages whose spot drew it ({@link RoadPool}); the others keep Moog's Paths' village
 * roads. A spot of the other draw is answered as one with no village, before anything there is worked out, which also
 * spares half the work of the check above.</li>
 * </ul>
 *
 * <p>The pieces are laid from the place Country Roads has just found, not by a second {@code Structure.generate}
 * ({@link PoolPick#stands}). That one found the place again and then ran Dynamic Waters' river check, which builds the
 * watershed tiles round every village looked at. Country Roads looks at villages far past the made land, and on the Deck
 * (crash 2026-12-02 22:42) one such village held its scan for minutes while every chunk worker waited on its road plans,
 * until the watchdog stopped the server. A village Dynamic Waters would take off a river is still counted here, as
 * Country Roads counted it before this check.
 */
@Mixin(targets = "io.github.profetgit.countryroads.world.VillageOracle", remap = false)
abstract class VillageOracleRoadPoolMixin {
	@Shadow @Final
	private ChunkGeneratorStructureState state;
	@Shadow @Final
	private Set<String> extraIds;

	@Shadow
	static boolean isVillage(Holder<Structure> structure, Set<String> extraIds) {
		throw new AssertionError();
	}

	/** A spot that drew Moog's Paths holds no village for Country Roads, whatever stands there (and nothing is worked out). */
	@Inject(method = "compute", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$roadPool(StructureSet set, ChunkPos chunk, CallbackInfoReturnable<Optional<?>> cir) {
		if (!RoadPool.countryRoads(this.state.getLevelSeed(), chunk.x(), chunk.z())) {
			cir.setReturnValue(Optional.empty());
		}
	}

	/**
	 * A village that found a place to stand but whose pieces don't come out has no place, as for the game, which then
	 * draws the next one; Country Roads does the same with a structure that found no place. The test is the game's own
	 * ({@code Structure.generate}: the place's pieces builder, valid when it holds any), run in Country Roads' terrain
	 * cache, as the check always ran, and with its guard for laying pieces off the server thread
	 * ({@link VillageOracle#jigsaw}).
	 */
	@ModifyVariable(method = "tryGenerate", at = @At("STORE"), ordinal = 0, require = 0)
	private Optional<Structure.GenerationStub> jaymoskingdoms$laysPieces(Optional<Structure.GenerationStub> place,
		StructureSet.StructureSelectionEntry entry, ChunkPos chunk) {
		if (place.isEmpty() || !isVillage(entry.structure(), this.extraIds)) {
			return place;
		}
		Structure.GenerationStub stub = place.get();
		try {
			if (VillageOracle.jigsaw(() -> stub.getPiecesBuilder().build().isEmpty())) {
				return Optional.empty();
			}
		} catch (RuntimeException e) {
			// as a full generate that throws: nothing starts here
			JaymosKingdoms.LOGGER.debug("Couldn't lay {} at {} for Country Roads", entry.structure(), chunk, e);
			return Optional.empty();
		}
		return place;
	}
}
