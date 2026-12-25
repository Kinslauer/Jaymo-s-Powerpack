package slimeknights.tconstruct.world.worldgen.islands;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.codec.RegistryCodecs;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureSet.StructureSelectionEntry;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import java.util.List;
import java.util.Optional;

/**
 * Keeps slime islands from hanging over places people live, and under the clouds. Minecraft's own exclusion zone names a
 * single other structure set and counts every spot that set might use, built on or not; this one takes any number of
 * structures and asks each whether it would really stand there.
 * @param awayFrom  Structures to keep away from, such as towns and castles
 * @param chunks    How far away to stay, in chunks
 * @param highest   Highest block a sky island may stand on; with less than {@link #CLEARANCE} blocks between that and the
 *                  land there is no room, and no island
 */
public record Solitude(HolderSet<Structure> awayFrom, int chunks, int highest) {
  /** Least air between the land and the bottom of a sky island */
  private static final int CLEARANCE = 40;
  /** Keeps away from nothing */
  public static final Solitude NONE = new Solitude(HolderSet.empty(), 0, Integer.MAX_VALUE);

  public static final Codec<Solitude> CODEC = RecordCodecBuilder.create(inst -> inst.group(
    RegistryCodecs.holderSet(Registries.STRUCTURE).optionalFieldOf("away_from", HolderSet.empty()).forGetter(Solitude::awayFrom),
    Codec.intRange(0, 32).optionalFieldOf("chunks", 0).forGetter(Solitude::chunks),
    Codec.INT.optionalFieldOf("highest", Integer.MAX_VALUE).forGetter(Solitude::highest)
  ).apply(inst, Solitude::new));

  /** Whether there is room between the land and the highest an island may stand */
  boolean hasSky(Structure.GenerationContext context) {
    if (highest == Integer.MAX_VALUE) {
      return true;
    }
    ChunkPos chunk = context.chunkPos();
    int land = context.chunkGenerator().getFirstOccupiedHeight(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ(), Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
    return highest - land >= CLEARANCE;
  }

  /** Lowers an island that would stand too high */
  int capHeight(int height) {
    return Math.min(height, highest);
  }

  /** Whether any of the structures to keep away from stands too near */
  boolean isCrowded(Structure.GenerationContext context) {
    if (chunks == 0 || awayFrom.size() == 0) {
      return false;
    }
    // where each set wants its structures; made afresh, as the generator's own copy is not handed to structures
    ChunkGeneratorStructureState state = context.chunkGenerator()
      .createState(context.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET), context.randomState(), context.seed());
    ChunkPos here = context.chunkPos();
    for (Holder<StructureSet> set : state.possibleStructureSets()) {
      List<Structure> neighbours = set.value().structures().stream()
        .map(StructureSelectionEntry::structure).filter(awayFrom::contains).map(Holder::value).toList();
      if (neighbours.isEmpty()) {
        continue;
      }
      StructurePlacement placement = set.value().placement();
      for (int x = here.x() - chunks; x <= here.x() + chunks; x++) {
        for (int z = here.z() - chunks; z <= here.z() + chunks; z++) {
          if (placement.isStructureChunk(state, x, z) && stands(context, neighbours, new ChunkPos(x, z))) {
            return true;
          }
        }
      }
    }
    return false;
  }

  /** Whether any of the structures would generate in the given chunk */
  private static boolean stands(Structure.GenerationContext context, List<Structure> structures, ChunkPos chunk) {
    for (Structure structure : structures) {
      Optional<Structure.GenerationStub> stub = structure.findValidGenerationPoint(new Structure.GenerationContext(
        context.registryAccess(), context.chunkGenerator(), context.biomeSource(), context.climateSampler(), context.randomState(),
        context.structureTemplateManager(), context.seed(), chunk, context.heightAccessor(), structure.biomes()::contains));
      if (stub.isPresent()) {
        return true;
      }
    }
    return false;
  }
}
