package slimeknights.tconstruct.world.worldgen.islands;

import slimeknights.tconstruct.world.worldgen.WorldgenTypes;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import net.minecraft.util.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import slimeknights.tconstruct.world.TinkerWorld;
import slimeknights.tconstruct.world.block.FoliageType;

import javax.annotation.Nullable;
import java.util.Optional;

/** Base logic for all island variants */
public class IslandStructure extends Structure {
  public static final MapCodec<IslandStructure> CODEC = RecordCodecBuilder.mapCodec(inst ->
    inst.group(settingsCodec(inst)).and(inst.group(
          IslandPlacement.CODEC.fieldOf("placement").forGetter(s -> s.placement),
          WeightedList.codec(Identifier.CODEC).fieldOf("templates").forGetter(s -> s.templates),
          WeightedList.codec(Feature.CODEC).fieldOf("trees").forGetter(s -> s.trees),
          BuiltInRegistries.BLOCK.byNameCodec().optionalFieldOf("vines").forGetter(s -> s.vines),
          WeightedList.codec(BuiltInRegistries.BLOCK.byNameCodec()).fieldOf("grasses").forGetter(s -> s.grasses),
          Solitude.CODEC.optionalFieldOf("solitude", Solitude.NONE).forGetter(s -> s.solitude)))
        .apply(inst, IslandStructure::new));

  @Getter
  private final IslandPlacement placement;
  private final WeightedList<Identifier> templates;
  private final WeightedList<Holder<Feature>> trees;
  private final Optional<Block> vines;
  @Getter
  private final WeightedList<Block> grasses;
  private final Solitude solitude;

  public IslandStructure(StructureSettings settings, IslandPlacement placement, WeightedList<Identifier> templates, WeightedList<Holder<Feature>> trees, Optional<Block> vines, WeightedList<Block> grasses, Solitude solitude) {
    super(settings);
    this.placement = placement;
    this.templates = templates;
    this.trees = trees;
    this.vines = vines;
    this.grasses = grasses;
    this.solitude = solitude;
  }

  @Override
  public StructureType<?> type() {
    return WorldgenTypes.island.get();
  }

  /** Gets the vines for this island */
  @Nullable
  public Block getVines() {
    return vines.orElse(null);
  }

  @Override
  public Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
    // the cheap checks first: a neighbouring town is only looked for once the island itself could stand here
    if (placement == IslandPlacement.SKY && !solitude.hasSky(context)) {
      return Optional.empty();
    }
    if (!placement.hasRoom(context.chunkPos(), context.chunkGenerator(), context.heightAccessor(), context.randomState())) {
      return Optional.empty();
    }
    return onTopOfChunkCenter(context, Types.WORLD_SURFACE, builder -> this.generatePieces(builder, context))
      .filter(stub -> context.isValidBiome(stub) && !solitude.isCrowded(context));
  }

  private void generatePieces(StructurePiecesBuilder builder, Structure.GenerationContext context) {
    RandomSource random = context.random();
    Optional<Identifier> template = templates.getRandom(random);
    if (template.isPresent()) {
      Rotation rotation = Rotation.getRandom(random);
      int height = placement.getHeight(context.chunkPos(), context.chunkGenerator(), context.heightAccessor(), rotation, random, context.randomState());
      if (placement == IslandPlacement.SKY) {
        height = solitude.capHeight(height);
      }
      BlockPos targetPos = context.chunkPos().getMiddleBlockPosition(height);
      Mirror mirror = Util.getRandom(Mirror.values(), random);
      builder.addPiece(new IslandPiece(context.structureTemplateManager(), this, template.get(), targetPos, trees.getRandom(random).map(Holder::value).orElse(null), rotation, mirror));
    }
  }


  /* Builder */

  /** Creates a builder for a sea based island */
  public static Builder seaBuilder() {
    return new Builder(IslandPlacement.SEA);
  }

  /** Creates a builder for a sky based island */
  public static Builder skyBuilder() {
    return new Builder(IslandPlacement.SKY);
  }

  @SuppressWarnings("UnusedReturnValue")  // its a builder my dude
  @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
  public static class Builder {
    private static final String[] SIZES = new String[] { "0x1x0", "2x2x4", "4x1x6", "8x1x11", "11x1x11" };

    private final IslandPlacement placement;
    private final WeightedList.Builder<Identifier> templates = WeightedList.builder();
    private final WeightedList.Builder<Holder<Feature>> trees = WeightedList.builder();
    private final WeightedList.Builder<Block> grasses = WeightedList.builder();
    @Nullable
    @Accessors(fluent = true)
    private Block vines;
    private Solitude solitude = Solitude.NONE;

    /** Adds the given template to the builder */
    public Builder addTemplate(Identifier template, int weight) {
      this.templates.add(template, weight);
      return this;
    }

    /** Adds the default 5 templates around the given prefix to the builder */
    public Builder addDefaultTemplates(Identifier prefix) {
      for (String size : SIZES) {
        addTemplate(prefix.withSuffix(size), 1);
      }
      return this;
    }

    /** Adds a new tree to the builder with the given weight */
    public Builder addTree(Holder<Feature> tree, int weight) {
      trees.add(tree, weight);
      return this;
    }

    /** Adds a new grass type to the builder with the given weight */
    public Builder vines(Block block) {
      this.vines = block;
      return this;
    }

    /** Adds a new grass type to the builder with the given weight */
    public Builder vines(Holder<Block> block) {
      return vines(block.value());
    }

    /** Adds a new grass type to the builder with the given weight */
    public Builder addGrass(Block block, int weight) {
      this.grasses.add(block, weight);
      return this;
    }

    /** Adds a new grass type to the builder with the given weight */
    public Builder addGrass(Holder<Block> block, int weight) {
      return addGrass(block.value(), weight);
    }

    /** Adds slimy grass of the given type to the builder */
    public Builder addSlimyGrass(FoliageType foliage) {
      addGrass(TinkerWorld.slimeTallGrass.get(foliage), 7);
      addGrass(TinkerWorld.slimeFern.get(foliage), 1);
      return this;
    }

    /** Keeps the island out of the way of others, see {@link Solitude} */
    public Builder solitude(Solitude solitude) {
      this.solitude = solitude;
      return this;
    }

    /** Builds the final config */
    public IslandStructure build(StructureSettings settings) {
      return new IslandStructure(settings, placement, templates.build(), trees.build(), Optional.ofNullable(vines), grasses.build(), solitude);
    }
  }
}
