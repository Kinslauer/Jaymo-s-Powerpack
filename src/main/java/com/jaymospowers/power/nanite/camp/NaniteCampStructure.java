package com.jaymospowers.power.nanite.camp;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/**
 * An abandoned nanite camp: a star-watcher's, in forests, taigas and open country, rare. A collapsed white tent round a
 * workbench, a chest and a lectern with the {@link FieldNotes}, and a cracked growth tank with cubes still drifting in it. One in six is a small bunker
 * deep underground instead ({@code underground}: its own structure in the same set, so the rock closes in round it rather
 * than being cleared off it), guarded by two nanite zombies, with better things in its chest. Placed by code, block by block
 * ({@link NaniteCampPiece}).
 */
public class NaniteCampStructure extends Structure {
	public static final MapCodec<NaniteCampStructure> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(settingsCodec(instance),
		Codec.BOOL.optionalFieldOf("underground", false).forGetter(structure -> structure.underground)).apply(instance, NaniteCampStructure::new));

	private final boolean underground;

	public NaniteCampStructure(final StructureSettings settings, final boolean underground) {
		super(settings);
		this.underground = underground;
	}

	@Override
	protected Optional<GenerationStub> findGenerationPoint(final GenerationContext context) {
		final WorldgenRandom random = context.random();
		final ChunkPos chunk = context.chunkPos();
		final int x = chunk.getMinBlockX() + 4;
		final int z = chunk.getMinBlockZ() + 4;
		final int surface = context.chunkGenerator().getFirstFreeHeight(x + 4, z + 4, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(),
			context.randomState());
		if (this.underground) {
			// the bunker: between y 2 and 25, in the rock, with at least 6 blocks of ground over its roof (none where the
			// ground isn't that deep, as in a flat world)
			final int y = Math.min(2 + random.nextInt(24), surface - 12);
			if (y < context.heightAccessor().getMinY() + 2) {
				return Optional.empty();
			}
			return Optional.of(new GenerationStub(new BlockPos(x + 4, y, z + 4), pieces -> pieces.addPiece(new NaniteCampPiece(random, x, y, z, true))));
		}
		// the camp: on dry land, not under water
		final int floor = context.chunkGenerator().getFirstFreeHeight(x + 4, z + 4, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(),
			context.randomState());
		if (surface != floor || surface <= context.chunkGenerator().getSeaLevel()) {
			return Optional.empty();
		}
		return Optional.of(new GenerationStub(new BlockPos(x + 4, surface, z + 4), pieces -> pieces.addPiece(new NaniteCampPiece(random, x, surface, z, false))));
	}

	@Override
	public StructureType<?> type() {
		return NaniteCamps.TYPE;
	}
}
