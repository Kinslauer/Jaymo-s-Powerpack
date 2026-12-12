package com.jaymoskingdoms.mixin.sailing;

import com.jaymoskingdoms.seas.HighSea;
import com.mojang.datafixers.util.Either;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Under the higher sea ({@link HighSea}) land the biomes still call plains or desert can lie under water: a village (or
 * any jigsaw building that stands on the ground) isn't started where the ground at its middle is under the sea, so none
 * floats on it.
 * <p>
 * Tidal Towns' ship villages are meant to float, so they are never turned away for it. They stand on the top of the water
 * the generator gives them, and in a One Dimension world that generator still answers with the old sea, so the whole
 * village was built for it and sank {@link HighSea#RISE} blocks (Andy's clip of Falham: decks 4 to 6 under, only the masts
 * out). Where the water it stood on is lower than the raised sea by no more than the rise, it is lifted to the raised sea.
 */
@Mixin(Structure.class)
public abstract class HighSeaStructureMixin {
	/** Tidal Towns' ship village (the same as {@code TidalTowns.ID}). */
	@Unique
	private static final String JAYMOSKINGDOMS$SHIP_VILLAGE = "joshie:village_ocean";

	@Inject(method = "findValidGenerationPoint", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$notUnderTheSea(Structure.GenerationContext context, CallbackInfoReturnable<Optional<Structure.GenerationStub>> cir) {
		Structure self = (Structure)(Object)this;
		Optional<Structure.GenerationStub> stub = cir.getReturnValue();
		if (stub.isEmpty() || !(self instanceof JigsawStructure) || self.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) {
			return;
		}
		Identifier id = context.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(self);
		if (id != null && id.toString().equals(JAYMOSKINGDOMS$SHIP_VILLAGE)) {
			jaymoskingdoms$afloat(context, stub.get(), cir);
			return;
		}
		if (!(context.chunkGenerator() instanceof NoiseBasedChunkGenerator noise) || !HighSea.raised(noise.generatorSettings().value())) {
			return;
		}
		var at = stub.get().position();
		int ground = context.chunkGenerator().getBaseHeight(at.getX(), at.getZ(), Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(),
			context.randomState());
		if (ground < context.chunkGenerator().getSeaLevel()) {
			cir.setReturnValue(Optional.empty());
		}
	}

	/** A ship village built on water lower than the raised sea, lifted onto it. */
	@Unique
	private static void jaymoskingdoms$afloat(Structure.GenerationContext context, Structure.GenerationStub stub,
		CallbackInfoReturnable<Optional<Structure.GenerationStub>> cir) {
		int top = HighSea.top();
		if (top == Integer.MIN_VALUE) {
			return;
		}
		var at = stub.position();
		int water = context.chunkGenerator().getBaseHeight(at.getX(), at.getZ(), Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(),
			context.randomState());
		int floor = context.chunkGenerator().getBaseHeight(at.getX(), at.getZ(), Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(),
			context.randomState());
		int lift = top - water;
		// only open water (the floor under it), and only by the rise: any other gap isn't the old sea
		if (floor >= water || lift <= 0 || lift > HighSea.RISE) {
			return;
		}
		StructurePiecesBuilder pieces = stub.getPiecesBuilder();
		pieces.offsetPiecesVertically(lift);
		cir.setReturnValue(Optional.of(new Structure.GenerationStub(at.above(lift), Either.right(pieces))));
	}
}
