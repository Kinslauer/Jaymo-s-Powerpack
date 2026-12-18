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
 * <p>
 * Towns and Towers sets its ships at a fixed height made for the old sea: the pillagers' ship, the ship village and the
 * floating wreckage. Under the higher sea each lay {@link HighSea#RISE} blocks too low (Andy's clip, 2026-12-17: the
 * pillagers' ship at spawn with her deck awash, sitting in the hole her own box of air and water cut out of the sea,
 * which would fill in over her). They are lifted by the rise, so each floats where its maker meant it to.
 */
@Mixin(Structure.class)
public abstract class HighSeaStructureMixin {
	/** Tidal Towns' ship village (the same as {@code TidalTowns.ID}). */
	@Unique
	private static final String JAYMOSKINGDOMS$SHIP_VILLAGE = "joshie:village_ocean";

	/** Towns and Towers' ships, set at a fixed height for the old sea (their structure ids). */
	@Unique
	private static final java.util.Set<String> JAYMOSKINGDOMS$FIXED_SHIPS = java.util.Set.of("towns_and_towers:pillager_outpost_ocean",
		"towns_and_towers:village_ocean", "towns_and_towers:wreckage_ocean");

	@Inject(method = "findValidGenerationPoint", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$notUnderTheSea(Structure.GenerationContext context, CallbackInfoReturnable<Optional<Structure.GenerationStub>> cir) {
		Structure self = (Structure)(Object)this;
		Optional<Structure.GenerationStub> stub = cir.getReturnValue();
		if (stub.isEmpty() || !(self instanceof JigsawStructure)) {
			return;
		}
		Identifier id = context.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(self);
		if (id != null && JAYMOSKINGDOMS$FIXED_SHIPS.contains(id.toString())) {
			jaymoskingdoms$raised(stub.get(), cir);
			return;
		}
		if (self.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) {
			return;
		}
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

	/** A ship set at a fixed height for the old sea, lifted by the rise (none without the higher sea). */
	@Unique
	private static void jaymoskingdoms$raised(Structure.GenerationStub stub, CallbackInfoReturnable<Optional<Structure.GenerationStub>> cir) {
		if (HighSea.top() == Integer.MIN_VALUE) {
			return;
		}
		StructurePiecesBuilder pieces = stub.getPiecesBuilder();
		pieces.offsetPiecesVertically(HighSea.RISE);
		cir.setReturnValue(Optional.of(new Structure.GenerationStub(stub.position().above(HighSea.RISE), Either.right(pieces))));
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
