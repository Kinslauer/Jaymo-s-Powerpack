package slimeknights.tconstruct.world;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import com.jaymostinkering.neo.bus.IEventBus;
import org.apache.logging.log4j.Logger;
import slimeknights.tconstruct.common.TinkerModule;
import slimeknights.tconstruct.library.utils.Util;

/**
 * Contains any logic relevant to structure generation, including trees and islands
 */
@SuppressWarnings("unused")
public final class TinkerStructures extends TinkerModule {
  static final Logger log = Util.getLogger("tinker_structures");


  public TinkerStructures(IEventBus bus) {
    // feature, structure, decorator and root placer types are registered by WorldgenTypes
  }



  /*
   * Features
   */

  /* Greenheart trees */
  public static final ResourceKey<Feature> earthSlimeTree = key(Registries.FEATURE, "earth_slime_tree");
  public static final ResourceKey<Feature> earthSlimeIslandTree = key(Registries.FEATURE, "earth_slime_island_tree");
  /* Skyroot trees */
  public static final ResourceKey<Feature> skySlimeTree = key(Registries.FEATURE, "sky_slime_tree");
  public static final ResourceKey<Feature> skySlimeIslandTree = key(Registries.FEATURE, "sky_slime_island_tree");

  /* Enderslime trees */
  public static final ResourceKey<Feature> enderSlimeTree = key(Registries.FEATURE, "ender_slime_tree");
  public static final ResourceKey<Feature> enderSlimeTreeTall = key(Registries.FEATURE, "ender_slime_tree_tall");

  /* Bloodshroom trees */
  public static final ResourceKey<Feature> bloodSlimeFungus = key(Registries.FEATURE, "blood_slime_fungus");
  public static final ResourceKey<Feature> bloodSlimeIslandFungus = key(Registries.FEATURE, "blood_slime_island_fungus");

  /* Deprecated ichor tree */
  public static final ResourceKey<Feature> ichorSlimeFungus = key(Registries.FEATURE, "ichor_slime_fungus");

  /*
   * Structures
   */


  // island structures - TODO 1.21: rename to better match placement?
  public static final ResourceKey<Structure> earthSlimeIsland = key(Registries.STRUCTURE, "earth_slime_island");
  public static final ResourceKey<Structure> skySlimeIsland = key(Registries.STRUCTURE, "sky_slime_island");
  public static final ResourceKey<Structure> oceanSkyslimeIsland = key(Registries.STRUCTURE, "ocean_skyslime_island");
  public static final ResourceKey<Structure> clayIsland = key(Registries.STRUCTURE, "clay_island");
  public static final ResourceKey<Structure> bloodIsland = key(Registries.STRUCTURE, "blood_island");
  public static final ResourceKey<Structure> endSlimeIsland = key(Registries.STRUCTURE, "end_slime_island");

  /** Towns, castles and other places people live, which slime islands keep away from */
  public static final TagKey<StructureSet> settlements = TagKey.create(Registries.STRUCTURE_SET, Identifier.fromNamespaceAndPath("jaymostinkering", "settlements"));

  // island structure sets
  public static final ResourceKey<StructureSet> overworldOceanIsland = key(Registries.STRUCTURE_SET, "overworld_ocean_island");
  public static final ResourceKey<StructureSet> overworldSkyIsland = key(Registries.STRUCTURE_SET, "overworld_sky_island");
  public static final ResourceKey<StructureSet> netherOceanIsland = key(Registries.STRUCTURE_SET, "nether_ocean_island");
  public static final ResourceKey<StructureSet> endSkyIsland = key(Registries.STRUCTURE_SET, "end_sky_island");


}
