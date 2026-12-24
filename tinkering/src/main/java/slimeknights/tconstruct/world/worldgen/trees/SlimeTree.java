package slimeknights.tconstruct.world.worldgen.trees;

import net.minecraft.util.random.WeightedList;
import net.minecraft.util.random.Weighted;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.levelgen.feature.Feature;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.world.TinkerStructures;
import slimeknights.tconstruct.world.block.FoliageType;

import java.util.Optional;

/** {@link TreeGrower} instances for all slimy saplings. */
public class SlimeTree {
  public static final TreeGrower GREENHEART = tree("greenheart", TinkerStructures.earthSlimeTree);
  public static final TreeGrower SKYROOT = tree("skyroot", TinkerStructures.skySlimeTree);
  public static final TreeGrower BLOODSHROOM = tree("bloodshroom", TinkerStructures.bloodSlimeFungus);
  public static final TreeGrower ICHOR = tree("ichor", TinkerStructures.ichorSlimeFungus);
  /** The tall tree grows 85% of the time, as the secondary tree chance did */
  public static final TreeGrower ENDERBARK = new TreeGrower(
    TConstruct.resourceString("enderbark"),
    WeightedList.of(new Weighted<>(TinkerStructures.enderSlimeTree, 3), new Weighted<>(TinkerStructures.enderSlimeTreeTall, 17)),
    WeightedList.of(), WeightedList.of(), TinkerStructures.enderSlimeTree
  );

  private SlimeTree() {}

  /** Gets the tree for the given foliage type */
  public static TreeGrower getTree(FoliageType type) {
    return switch (type) {
      case EARTH -> GREENHEART;
      case SKY -> SKYROOT;
      case ICHOR -> ICHOR;
      case BLOOD -> BLOODSHROOM;
      case ENDER -> ENDERBARK;
    };
  }


  /** Creates a standard tinkers tree, with no flowers or mega tree */
  private static TreeGrower tree(String name, ResourceKey<Feature> tree) {
    return new TreeGrower(TConstruct.resourceString(name), WeightedList.of(tree), WeightedList.of(), WeightedList.of(), tree);
  }
}
