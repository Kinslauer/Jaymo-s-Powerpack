package slimeknights.tconstruct.shared.data;

import net.minecraft.world.item.crafting.CookingBookCategory;
import com.jaymostinkering.neo.common.crafting.Ingredients;
import com.jaymostinkering.neo.data.recipes.RecipeProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.recipes.ShapelessRecipeBuilder;
import net.minecraft.data.recipes.SimpleCookingRecipeBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WeatheringCopper.WeatherState;
import com.jaymostinkering.neo.common.Tags;
import slimeknights.mantle.recipe.data.ICommonRecipeHelper;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.config.ConfigEnabledCondition;
import slimeknights.tconstruct.common.data.BaseRecipeProvider;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.library.recipe.casting.item.ItemCastingRecipeBuilder;
import slimeknights.tconstruct.shared.TinkerCommons;
import slimeknights.tconstruct.shared.TinkerMaterials;
import slimeknights.tconstruct.shared.block.ClearStainedGlassBlock.GlassColor;
import slimeknights.tconstruct.shared.block.SlimeType;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.tables.TinkerTables;
import slimeknights.tconstruct.world.TinkerWorld;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;

public class CommonRecipeProvider extends BaseRecipeProvider implements ICommonRecipeHelper {
  public CommonRecipeProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
    super(output, registries);
  }

  @Override
  public String getName() {
    return "Tinkers' Construct Common Recipes";
  }

  @Override
  protected void buildRecipes(RecipeOutput output, HolderLookup.Provider registries) {
    this.addCommonRecipes(output);
    this.addMaterialRecipes(output);
  }

  private void addCommonRecipes(RecipeOutput output) {
    // firewood and lavawood
    String folder = "common/firewood/";
    slabStairsCrafting(output, TinkerMaterials.blazewood, folder, false);
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerMaterials.blazewood.getFence(), 6)
                       .pattern("WWW").pattern("WWW")
                       .define('W', TinkerMaterials.blazewood)
                       .unlockedBy("has_planks", has(TinkerMaterials.blazewood))
                       .save(output, RecipeOutput.key(location(folder + "blazewood_fence")));

    // nahuatl
    slabStairsCrafting(output, TinkerMaterials.nahuatl, folder, false);
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerMaterials.nahuatl.getFence(), 6)
                       .pattern("WWW").pattern("WWW")
                       .define('W', TinkerMaterials.nahuatl)
                       .unlockedBy("has_planks", has(TinkerMaterials.nahuatl))
                       .save(output, RecipeOutput.key(location(folder + "nahuatl_fence")));

    // gold
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerCommons.goldBars, 16)
                       .define('#', Tags.Items.INGOTS_GOLD)
                       .pattern("###")
                       .pattern("###")
                       .unlockedBy("has_ingot", has(Tags.Items.INGOTS_GOLD))
                       .save(output, RecipeOutput.key(location("common/gold_bars")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerCommons.goldPlatform, 4)
                       .define('#', Tags.Items.INGOTS_GOLD)
                       .define('.', Tags.Items.NUGGETS_GOLD)
                       .pattern("#.#")
                       .pattern(". .")
                       .pattern("#.#")
                       .unlockedBy("has_gold", has(Tags.Items.INGOTS_GOLD))
                       .save(output, RecipeOutput.key(location("common/gold_platform")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerCommons.ironPlatform, 4)
                       .define('#', Tags.Items.INGOTS_IRON)
                       .define('.', Tags.Items.NUGGETS_IRON)
                       .pattern("#.#")
                       .pattern(". .")
                       .pattern("#.#")
                       .unlockedBy("has_bars", has(Tags.Items.INGOTS_IRON))
                       .save(output, RecipeOutput.key(location("common/iron_platform")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerCommons.copperPlatform.get(WeatherState.UNAFFECTED), 4)
                       .define('#', Tags.Items.INGOTS_COPPER)
                       .define('.', TinkerTags.Items.NUGGETS_COPPER)
                       .pattern("#.#")
                       .pattern(". .")
                       .pattern("#.#")
                       .unlockedBy("has_bars", has(Tags.Items.INGOTS_COPPER))
                       .save(output, RecipeOutput.key(location("common/copper_platform")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerCommons.cobaltPlatform, 4)
                       .define('#', TinkerMaterials.cobalt.getIngotTag())
                       .define('.', TinkerMaterials.cobalt.getNuggetTag())
                       .pattern("#.#")
                       .pattern(". .")
                       .pattern("#.#")
                       .unlockedBy("has_bars", has(TinkerMaterials.cobalt.getIngotTag()))
                       .save(output, RecipeOutput.key(location("common/cobalt_platform")));
    TinkerCommons.waxedCopperPlatform.forEach((age, block) -> {
      Block unwaxed = TinkerCommons.copperPlatform.get(age);
      ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.DECORATIONS, block)
                            .requires(unwaxed)
                            .requires(Items.HONEYCOMB)
                            .group("tconstruct:wax_copper_platform")
                            .unlockedBy("has_block", has(unwaxed))
                            .save(output, RecipeOutput.key(location("common/copper_platform_waxing_" + age.toString().toLowerCase(Locale.ROOT))));
    });



    // book
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.MISC, TinkerCommons.materialsAndYou)
                          .requires(Items.BOOK)
                          .requires(TinkerTables.pattern)
                          .unlockedBy("has_item", has(TinkerTables.pattern))
                          .save(output, RecipeOutput.key(prefix(TinkerCommons.materialsAndYou, "common/")));
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.MISC, TinkerCommons.tinkersGadgetry)
                          .requires(Items.BOOK)
                          .requires(SlimeType.SKY.getSlimeballTag())
                          .unlockedBy("has_item", has(SlimeType.SKY.getSlimeballTag()))
                          .save(output, RecipeOutput.key(prefix(TinkerCommons.tinkersGadgetry, "common/")));
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.MISC, TinkerCommons.punySmelting)
                          .requires(Items.BOOK)
                          .requires(TinkerSmeltery.grout)
                          .unlockedBy("has_item", has(TinkerSmeltery.grout))
                          .save(output, RecipeOutput.key(prefix(TinkerCommons.punySmelting, "common/")));
    ItemCastingRecipeBuilder.tableRecipe(TinkerCommons.mightySmelting)
                            .setFluidAndTime(TinkerFluids.searedStone, FluidValues.BRICK)
                            .setCast(Items.BOOK, true)
                            .save(output, prefix(TinkerCommons.mightySmelting, "common/"));
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.MISC, TinkerCommons.fantasticFoundry)
                          .requires(Items.BOOK)
                          .requires(TinkerSmeltery.netherGrout)
                          .unlockedBy("has_item", has(TinkerSmeltery.netherGrout))
                          .save(output, RecipeOutput.key(prefix(TinkerCommons.fantasticFoundry, "common/")));
    ItemCastingRecipeBuilder.tableRecipe(TinkerCommons.encyclopedia)
                            .setFluidAndTime(TinkerFluids.moltenGold, FluidValues.INGOT)
                            .setCast(Items.BOOK, true)
                            .save(output, prefix(TinkerCommons.encyclopedia, "common/"));

    // glass
    folder = "common/glass/";
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerCommons.clearGlassPane, 16)
                       .define('#', TinkerCommons.clearGlass)
                       .pattern("###")
                       .pattern("###")
                       .unlockedBy("has_block", has(TinkerCommons.clearGlass))
                       .save(output, RecipeOutput.key(prefix(TinkerCommons.clearGlassPane, folder)));
    for (GlassColor color : GlassColor.values()) {
      Block block = TinkerCommons.clearStainedGlass.get(color);
      ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, block, 8)
                         .define('#', TinkerCommons.clearGlass)
                         .define('X', Tags.dyeTag(color.getDye()))
                         .pattern("###")
                         .pattern("#X#")
                         .pattern("###")
                         .group(prefix("stained_clear_glass"))
                         .unlockedBy("has_clear_glass", has(TinkerCommons.clearGlass))
                         .save(output, RecipeOutput.key(prefix(id(block), folder)));
      Block pane = TinkerCommons.clearStainedGlassPane.get(color);
      Identifier paneId = id(pane);
      ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, pane, 16)
                         .define('#', block)
                         .pattern("###")
                         .pattern("###")
                         .group(prefix("stained_clear_glass_pane"))
                         .unlockedBy("has_block", has(block))
                         .save(output, RecipeOutput.key(prefix(paneId, folder)));
      ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, pane, 8)
                         .define('#', TinkerCommons.clearGlassPane)
                         .define('X', Tags.dyeTag(color.getDye()))
                         .pattern("###")
                         .pattern("#X#")
                         .pattern("###")
                         .group(prefix("stained_clear_glass_pane"))
                         .unlockedBy("has_clear_glass", has(TinkerCommons.clearGlassPane))
                         .save(output, RecipeOutput.key(wrap(paneId, folder, "_from_panes")));
    }
    // fix vanilla recipes not using tinkers glass
    // TODO: validate this is still necessary
    String glassVanillaFolder = folder + "vanilla/";
    RecipeOutput vanillaGlassOutput = output.withConditions(ConfigEnabledCondition.GLASS_RECIPE_FIX);
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.MISC, Blocks.BEACON)
                       .define('S', Items.NETHER_STAR)
                       .define('G', Tags.Items.GLASS_BLOCKS_COLORLESS)
                       .define('O', Blocks.OBSIDIAN)
                       .pattern("GGG")
                       .pattern("GSG")
                       .pattern("OOO")
                       .unlockedBy("has_nether_star", has(Items.NETHER_STAR))
                       .save(vanillaGlassOutput, RecipeOutput.key(prefix(id(Blocks.BEACON), glassVanillaFolder)));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, Blocks.DAYLIGHT_DETECTOR)
                       .define('Q', Items.QUARTZ)
                       .define('G', Tags.Items.GLASS_BLOCKS_COLORLESS)
                       .define('W', ItemTags.WOODEN_SLABS)
                       .pattern("GGG")
                       .pattern("QQQ")
                       .pattern("WWW")
                       .unlockedBy("has_quartz", has(Items.QUARTZ))
                       .save(vanillaGlassOutput, RecipeOutput.key(prefix(id(Blocks.DAYLIGHT_DETECTOR), glassVanillaFolder)));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, Items.END_CRYSTAL)
                       .define('T', Items.GHAST_TEAR)
                       .define('E', Items.ENDER_EYE)
                       .define('G', Tags.Items.GLASS_BLOCKS_COLORLESS)
                       .pattern("GGG")
                       .pattern("GEG")
                       .pattern("GTG")
                       .unlockedBy("has_ender_eye", has(Items.ENDER_EYE))
                       .save(vanillaGlassOutput, RecipeOutput.key(prefix(id(Items.END_CRYSTAL), glassVanillaFolder)));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BREWING, Items.GLASS_BOTTLE, 3)
                       .define('#', Tags.Items.GLASS_BLOCKS_COLORLESS)
                       .pattern("# #")
                       .pattern(" # ")
                       .unlockedBy("has_glass", has(Tags.Items.GLASS_BLOCKS_COLORLESS))
                       .save(vanillaGlassOutput, RecipeOutput.key(prefix(id(Items.GLASS_BOTTLE), glassVanillaFolder)));


    // vanilla recipes
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.MISC, Items.FLINT)
                          .requires(Blocks.GRAVEL)
                          .requires(Blocks.GRAVEL)
                          .requires(Blocks.GRAVEL)
                          .unlockedBy("has_item", has(Blocks.GRAVEL))
                          .save(output.withConditions(ConfigEnabledCondition.GRAVEL_TO_FLINT), RecipeOutput.key(location("common/flint")));

    // allow crafting the blast furnace in the nether
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, Blocks.BLAST_FURNACE)
                       .define('#', Blocks.SMOOTH_BASALT)
                       .define('X', Blocks.FURNACE)
                       .define('I', Items.IRON_INGOT)
                       .pattern("III")
                       .pattern("IXI")
                       .pattern("###")
                       .unlockedBy("has_smooth_stone", has(Blocks.SMOOTH_BASALT))
                       .save(output, RecipeOutput.key(location("common/basalt_blast_furnace")));

    // cheese
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.FOOD, TinkerCommons.cheeseBlock)
                       .define('#', TinkerCommons.cheeseIngot)
                       .pattern("##").pattern("##")
                       .unlockedBy("has_cheese", has(TinkerCommons.cheeseIngot))
                       .save(output, RecipeOutput.key(location("common/cheese_block_from_ingot")));
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.FOOD, TinkerCommons.cheeseIngot, 4)
                          .requires(TinkerCommons.cheeseBlock)
                          .unlockedBy("has_cheese", has(TinkerCommons.cheeseBlock))
                          .save(output, RecipeOutput.key(location("common/cheese_ingot_from_block")));
  }

  private void addMaterialRecipes(RecipeOutput output) {
    String folder = "common/materials/";

    // ores
    metalCrafting(output, TinkerMaterials.cobalt, folder);
    metalCrafting(output, TinkerMaterials.ardite, folder);
    metalCrafting(output, TinkerMaterials.steel, folder);
    // tier 3
    metalCrafting(output, TinkerMaterials.slimesteel, folder);
    metalCrafting(output, TinkerMaterials.amethystBronze, folder);
    metalCrafting(output, TinkerMaterials.roseGold, folder);
    metalCrafting(output, TinkerMaterials.pigIron, folder);
    metalCrafting(output, TinkerMaterials.alumite, folder);
    // tier 4
    metalCrafting(output, TinkerMaterials.cinderslime, folder);
    metalCrafting(output, TinkerMaterials.queensSlime, folder);
    metalCrafting(output, TinkerMaterials.manyullyn, folder);
    metalCrafting(output, TinkerMaterials.hepatizon, folder);
    metalCrafting(output, TinkerMaterials.knightmetal, folder);
    metalCrafting(output, TinkerMaterials.knightslime, folder);
    // custom nuggets
    packingRecipe(output, RecipeCategory.MISC, "ingot", Items.COPPER_INGOT,    "nugget", TinkerMaterials.copperNugget,    TinkerTags.Items.NUGGETS_COPPER, folder);
    packingRecipe(output, RecipeCategory.MISC, "ingot", Items.NETHERITE_SCRAP, "nugget", TinkerMaterials.debrisNugget,    TinkerTags.Items.NUGGETS_NETHERITE_SCRAP, folder);
    packingRecipe(output, RecipeCategory.MISC, "ingot", Items.NETHERITE_INGOT, "nugget", TinkerMaterials.netheriteNugget, TinkerTags.Items.NUGGETS_NETHERITE, folder);

    // smelt ore into ingots, must use a blast furnace for nether ores
    SimpleCookingRecipeBuilder.blasting(Ingredient.of(TinkerWorld.rawCobalt, TinkerWorld.cobaltOre), RecipeCategory.MISC, CookingBookCategory.MISC, TinkerMaterials.cobalt.getIngot(), 1.5f, 200)
      .unlockedBy("has_item", has(TinkerWorld.rawCobalt))
      .save(output, RecipeOutput.key(location(folder + "cobalt_ingot_blasting")));
    SimpleCookingRecipeBuilder.blasting(Ingredient.of(TinkerWorld.rawArdite, TinkerWorld.arditeOre), RecipeCategory.MISC, CookingBookCategory.MISC, TinkerMaterials.ardite.getIngot(), 1.5f, 200)
      .unlockedBy("has_item", has(TinkerWorld.rawArdite))
      .save(output, RecipeOutput.key(location(folder + "ardite_ingot_blasting")));
    SimpleCookingRecipeBuilder.blasting(Ingredient.of(TinkerWorld.cobaltShard), RecipeCategory.MISC, CookingBookCategory.MISC, TinkerMaterials.cobalt.getNugget(), 0.2f, 50)
      .unlockedBy("has_item", has(TinkerWorld.cobaltShard))
      .save(output, RecipeOutput.key(location(folder + "cobalt_nugget_blasting")));
    // steel can use either furnace
    SimpleCookingRecipeBuilder.smelting(Ingredient.of(TinkerWorld.steelShard), RecipeCategory.MISC, CookingBookCategory.MISC, TinkerMaterials.steel.getNugget(), 0.2f, 50)
      .unlockedBy("has_item", has(TinkerWorld.steelShard))
      .save(output, RecipeOutput.key(location(folder + "steel_nugget_smelting")));
    SimpleCookingRecipeBuilder.blasting(Ingredient.of(TinkerWorld.steelShard), RecipeCategory.MISC, CookingBookCategory.MISC, TinkerMaterials.steel.getNugget(), 0.2f, 25)
      .unlockedBy("has_item", has(TinkerWorld.steelShard))
      .save(output, RecipeOutput.key(location(folder + "steel_nugget_blasting")));
    // knightmetal - normally would not use the tag, but we know TF does not provide nuggets for armor shards
    SimpleCookingRecipeBuilder.smelting(Ingredients.of(TinkerTags.Items.KNIGHTMETAL_SHARD), RecipeCategory.MISC, CookingBookCategory.MISC, TinkerMaterials.knightmetal.getNugget(), 0.2f, 50)
      .unlockedBy("has_item", has(TinkerWorld.knightmetalShard))
      .save(output, RecipeOutput.key(location(folder + "knightmetal_nugget_smelting")));
    SimpleCookingRecipeBuilder.blasting(Ingredients.of(TinkerTags.Items.KNIGHTMETAL_SHARD), RecipeCategory.MISC, CookingBookCategory.MISC, TinkerMaterials.knightmetal.getNugget(), 0.2f, 25)
      .unlockedBy("has_item", has(TinkerWorld.knightmetalShard))
      .save(output, RecipeOutput.key(location(folder + "knightmetal_nugget_blasting")));

    // pack raw ores
    packingRecipe(output, RecipeCategory.MISC, "raw_block", TinkerWorld.rawCobaltBlock, "raw", TinkerWorld.rawCobalt, TinkerTags.Items.RAW_COBALT, folder);
    packingRecipe(output, RecipeCategory.MISC, "raw_block", TinkerWorld.rawArditeBlock, "raw", TinkerWorld.rawArdite, TinkerTags.Items.RAW_ARDITE, folder);
  }
}
