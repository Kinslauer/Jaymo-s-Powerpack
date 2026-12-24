package slimeknights.tconstruct.tables.data;

import net.minecraft.core.registries.Registries;
import com.jaymostinkering.neo.common.crafting.Ingredients;
import com.jaymostinkering.neo.data.recipes.RecipeProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.recipes.ShapelessRecipeBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import com.jaymostinkering.neo.common.Tags;
import com.jaymostinkering.neo.common.conditions.ModLoadedCondition;
import com.jaymostinkering.neo.common.crafting.DifferenceIngredient;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.recipe.crafting.retextured.ShapedRetexturedRecipeBuilder;
import slimeknights.mantle.recipe.helper.ItemOutput;
import slimeknights.mantle.util.DataComponentHelper;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.data.BaseRecipeProvider;
import slimeknights.tconstruct.common.data.FakeRegistryEntry;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.library.json.predicate.material.MaterialPredicate;
import slimeknights.tconstruct.library.recipe.ingredient.MaterialIngredient;
import slimeknights.tconstruct.library.recipe.partbuilder.Pattern;
import slimeknights.tconstruct.library.recipe.partbuilder.recycle.PartBuilderRecycleBuilder;
import slimeknights.tconstruct.library.recipe.tinkerstation.building.ShapedMaterialsRecipeBuilder;
import slimeknights.tconstruct.library.recipe.tinkerstation.damaging.TinkerStationDamagingRecipeBuilder;
import slimeknights.tconstruct.library.recipe.tinkerstation.swapping.ToolMaterialSwappingRecipeBuilder;
import slimeknights.tconstruct.plugin.ModIds;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.tables.TinkerTables;
import slimeknights.tconstruct.tables.recipe.CraftingTableRepairKitRecipe;
import slimeknights.tconstruct.tables.recipe.TinkerStationRepairRecipe;
import slimeknights.tconstruct.tools.TinkerToolParts;
import slimeknights.tconstruct.tools.TinkerTools;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

public class TableRecipeProvider extends BaseRecipeProvider {

  public TableRecipeProvider(PackOutput packOutput, CompletableFuture<HolderLookup.Provider> registries) {
    super(packOutput, registries);
  }

  @Override
  public String getName() {
    return "Tinkers' Construct Table Recipes";
  }

  @Override
  protected void buildRecipes(RecipeOutput output, HolderLookup.Provider registries) {
    this.tableRecipes(output);
    this.damageRecipes(output);
    this.recyclingRecipes(output);
  }

  private void tableRecipes(RecipeOutput output) {
    String folder = "tables/";
    // pattern
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.MISC, TinkerTables.pattern, 6)
      .define('s', Tags.Items.RODS_WOODEN)
      .define('p', ItemTags.PLANKS)
      .pattern("ps")
      .pattern("sp")
      .unlockedBy("has_item", has(Tags.Items.RODS_WOODEN))
      .save(output, RecipeOutput.key(prefix(TinkerTables.pattern, folder)));

    // book from patterns and slime
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.MISC, Items.BOOK)
      .requires(Items.PAPER)
      .requires(Items.PAPER)
      .requires(Items.PAPER)
      .requires(Tags.Items.SLIME_BALLS)
      .requires(TinkerTables.pattern)
      .requires(TinkerTables.pattern)
      .unlockedBy("has_item", has(TinkerTables.pattern))
      .save(output, RecipeOutput.key(location(folder + "book_substitute")));

    // crafting station -> crafting table upgrade
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerTables.craftingStation)
      .define('p', TinkerTables.pattern)
      .define('w', DifferenceIngredient.of(Ingredients.of(TinkerTags.BlockItems.WORKBENCHES.item()), Ingredients.of(TinkerTables.craftingStation.get())))
      .pattern("p")
      .pattern("w")
      .unlockedBy("has_item", has(TinkerTables.pattern))
      .save(output, RecipeOutput.key(prefix(TinkerTables.craftingStation, folder)));
    // station with log texture
    ShapedRetexturedRecipeBuilder.shaped(TinkerTables.craftingStation)
      .category(RecipeCategory.DECORATIONS)
      .define('p', TinkerTables.pattern)
      .define('w', ItemTags.LOGS)
      .pattern("p")
      .pattern("w")
      .unlockedBy("has_item", has(TinkerTables.pattern))
      .source('w')
      .save(output, wrap(TinkerTables.craftingStation, folder, "_from_logs"));
    ShapedRetexturedRecipeBuilder.shaped(TinkerTables.craftingStation)
      .category(RecipeCategory.DECORATIONS)
      .define('p', TinkerTables.pattern)
      .define('w', DifferenceIngredient.of(Ingredients.of(TinkerTags.BlockItems.TABLES.item()), Ingredients.of(TinkerTables.craftingStation.get())))
      .pattern("p")
      .pattern("w")
      .unlockedBy("has_item", has(TinkerTables.pattern))
      .source('w')
      .save(output, wrap(TinkerTables.craftingStation, folder, "_from_tables"));

    // part builder
    ShapedRetexturedRecipeBuilder.shaped(TinkerTables.partBuilder)
      .category(RecipeCategory.DECORATIONS)
      .define('p', TinkerTables.pattern)
      .define('w', TinkerTags.BlockItems.PLANKLIKE.item())
      .pattern("pp")
      .pattern("ww")
      .unlockedBy("has_item", has(TinkerTables.pattern))
      .source('w')
      .setMatchAll()
      .save(output, prefix(TinkerTables.partBuilder, folder));

    // tinker station
    ShapedRetexturedRecipeBuilder.shaped(TinkerTables.tinkerStation)
      .category(RecipeCategory.DECORATIONS)
      .define('p', TinkerTables.pattern)
      .define('w', TinkerTags.BlockItems.PLANKLIKE.item())
      .pattern("ppp")
      .pattern("w w")
      .pattern("w w")
      .unlockedBy("has_item", has(TinkerTables.pattern))
      .source('w')
      .setMatchAll()
      .save(output, prefix(TinkerTables.tinkerStation, folder));

    // part chest
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerTables.partChest)
                       .define('p', TinkerTables.pattern)
                       .define('w', ItemTags.PLANKS)
                       .define('s', Tags.Items.RODS_WOODEN)
                       .define('C', Tags.Items.CHESTS_WOODEN)
                       .pattern(" p ")
                       .pattern("sCs")
                       .pattern("sws")
                       .unlockedBy("has_item", has(TinkerTables.pattern))
                       .save(output, RecipeOutput.key(prefix(TinkerTables.partChest, folder)));
    // modifier chest
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerTables.tinkersChest)
                       .define('p', TinkerTables.pattern)
                       .define('w', ItemTags.PLANKS)
                       .define('l', Tags.Items.GEMS_LAPIS)
                       .define('C', Tags.Items.CHESTS_WOODEN)
                       .pattern(" p " )
                       .pattern("lCl")
                       .pattern("lwl")
                       .unlockedBy("has_item", has(TinkerTables.pattern))
                       .save(output, RecipeOutput.key(prefix(TinkerTables.tinkersChest, folder)));
    // cast chest
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerTables.castChest)
                       .define('c', TinkerTags.Items.GOLD_CASTS)
                       .define('b', TinkerSmeltery.searedBrick)
                       .define('B', TinkerSmeltery.searedBricks)
                       .define('C', Tags.Items.CHESTS_WOODEN)
                       .pattern(" c ")
                       .pattern("bCb")
                       .pattern("bBb")
                       .unlockedBy("has_item", has(TinkerTags.Items.GOLD_CASTS))
                       .save(output, RecipeOutput.key(prefix(TinkerTables.castChest, folder)));

    // modifier worktable
    ShapedRetexturedRecipeBuilder.shaped(TinkerTables.modifierWorktable)
      .category(RecipeCategory.DECORATIONS)
      .define('r', TinkerTags.BlockItems.WORKSTATION_ROCK.item())
      .define('s', TinkerTags.BlockItems.SEARED_BLOCKS.item())
      .pattern("sss")
      .pattern("r r")
      .pattern("r r")
      .unlockedBy("has_item", has(TinkerTags.BlockItems.SEARED_BLOCKS.item()))
      .source('r')
      .setMatchAll()
      .save(output, prefix(TinkerTables.modifierWorktable, folder));

    // tinker anvil
    ShapedRetexturedRecipeBuilder.shaped(TinkerTables.tinkersAnvil)
      .category(RecipeCategory.DECORATIONS)
      .define('m', TinkerTags.BlockItems.ANVIL_METAL.item())
      .define('s', TinkerTags.BlockItems.SEARED_BLOCKS.item())
      .pattern("mmm")
      .pattern(" s ")
      .pattern("sss")
      .unlockedBy("has_item", has(TinkerTags.BlockItems.ANVIL_METAL.item()))
      .source('m')
      .setMatchAll()
      .save(output, prefix(TinkerTables.tinkersAnvil, folder));
    ShapedRetexturedRecipeBuilder.shaped(TinkerTables.scorchedAnvil)
      .category(RecipeCategory.DECORATIONS)
      .define('m', TinkerTags.BlockItems.ANVIL_METAL.item())
      .define('s', TinkerTags.BlockItems.SCORCHED_BLOCKS.item())
      .pattern("mmm")
      .pattern(" s ")
      .pattern("sss")
      .unlockedBy("has_item", has(TinkerTags.BlockItems.ANVIL_METAL.item()))
      .source('m')
      .setMatchAll()
      .save(output, prefix(TinkerTables.scorchedAnvil, folder));

    // tool forge - just a humor recipe
    DataComponentPatch toolForge = DataComponentPatch.builder().set(DataComponents.ITEM_NAME, Component.translatable("block.tconstruct.tool_forge")).build();
    ShapedRetexturedRecipeBuilder.shaped(DataComponentHelper.makeStack(TinkerTables.tinkersAnvil, 1, toolForge))
      .category(RecipeCategory.DECORATIONS)
      .define('m', TinkerTags.BlockItems.ANVIL_METAL.item())
      .define('s', TinkerTags.BlockItems.SEARED_BLOCKS.item())
      .define('t', TinkerTables.tinkerStation)
      .pattern("sss")
      .pattern("mtm")
      .pattern("m m")
      .unlockedBy("has_item", has(TinkerTags.BlockItems.ANVIL_METAL.item()))
      .source('m')
      .setMatchAll()
      .save(output, location(folder + "tinkers_forge"));
    ShapedRetexturedRecipeBuilder.shaped(DataComponentHelper.makeStack(TinkerTables.scorchedAnvil, 1, toolForge))
      .category(RecipeCategory.DECORATIONS)
      .define('m', TinkerTags.BlockItems.ANVIL_METAL.item())
      .define('s', TinkerTags.BlockItems.SCORCHED_BLOCKS.item())
      .define('t', TinkerTables.tinkerStation)
      .pattern("sss")
      .pattern("mtm")
      .pattern("m m")
      .unlockedBy("has_item", has(TinkerTags.BlockItems.ANVIL_METAL.item()))
      .source('m')
      .setMatchAll()
      .save(output, location(folder + "scorched_forge"));

    // material recipes - for the material fallbacks
    Ingredient fakeStorageBlock = MaterialIngredient.of(TinkerToolParts.fakeStorageBlock, MaterialPredicate.tag(TinkerTags.Materials.COMPATABILITY_ALLOYS));
    ShapedMaterialsRecipeBuilder.shaped(TinkerTables.tinkersAnvil)
      .category(RecipeCategory.DECORATIONS)
      .define('m', fakeStorageBlock)
      .define('s', TinkerTags.BlockItems.SEARED_BLOCKS.item())
      .pattern("mmm")
      .pattern(" s ")
      .pattern("sss")
      .parts("m")
      .unlockedBy("has_item", has(TinkerToolParts.fakeStorageBlock))
      .save(output, wrap(TinkerTables.tinkersAnvil, folder, "_material"));
    ShapedMaterialsRecipeBuilder.shaped(TinkerTables.scorchedAnvil)
      .category(RecipeCategory.DECORATIONS)
      .define('m', fakeStorageBlock)
      .define('s', TinkerTags.BlockItems.SCORCHED_BLOCKS.item())
      .pattern("mmm")
      .pattern(" s ")
      .pattern("sss")
      .parts("m")
      .unlockedBy("has_item", has(TinkerToolParts.fakeStorageBlock))
      .save(output, wrap(TinkerTables.scorchedAnvil, folder, "_material"));
    ShapedMaterialsRecipeBuilder.shaped(DataComponentHelper.makeStack(TinkerTables.tinkersAnvil, 1, toolForge))
      .category(RecipeCategory.DECORATIONS)
      .define('m', fakeStorageBlock)
      .define('s', TinkerTags.BlockItems.SEARED_BLOCKS.item())
      .define('t', TinkerTables.tinkerStation)
      .pattern("sss")
      .pattern("mtm")
      .pattern("m m")
      .parts("m")
      .unlockedBy("has_item", has(TinkerToolParts.fakeStorageBlock))
      .save(output, location(folder + "seared_forge_material"));
    ShapedMaterialsRecipeBuilder.shaped(DataComponentHelper.makeStack(TinkerTables.scorchedAnvil, 1, toolForge))
      .category(RecipeCategory.DECORATIONS)
      .define('m', fakeStorageBlock)
      .define('s', TinkerTags.BlockItems.SCORCHED_BLOCKS.item())
      .define('t', TinkerTables.tinkerStation)
      .pattern("sss")
      .pattern("mtm")
      .pattern("m m")
      .parts("m")
      .unlockedBy("has_item", has(TinkerToolParts.fakeStorageBlock))
      .save(output, location(folder + "scorched_forge_material"));

    // part swapping
    ToolMaterialSwappingRecipeBuilder.tools(DifferenceIngredient.of(Ingredients.of(TinkerTags.Items.MULTIPART_TOOL), Ingredients.of(TinkerTags.Items.UNSWAPPABLE_PARTS)))
      .save(output, location(folder + "tinker_station_part_swapping"));
    ToolMaterialSwappingRecipeBuilder.tools(DifferenceIngredient.of(Ingredients.of(TinkerTags.Items.MULTIPART_TOOL), Ingredients.of(TinkerTags.Items.UNSWAPPABLE_TOOLS)))
      .fromTool().save(output, location(folder + "tool_material_swapping"));
    ToolMaterialSwappingRecipeBuilder.tools(Ingredient.of(TinkerTools.arrow.get(), TinkerTools.shuriken.get()))
      .maxStackSize(4)
      .save(output, location(folder + "ammo_part_swapping"));
    ToolMaterialSwappingRecipeBuilder.tools(Ingredient.of(TinkerTools.throwingAxe.get()))
      .maxStackSize(2)
      .save(output, location(folder + "throwing_axe_part_swapping"));

    // tool repair recipe
    output.accept(location(folder + "tinker_station_repair"), new TinkerStationRepairRecipe(), null);
    output.accept(location(folder + "crafting_table_repair"), CraftingTableRepairKitRecipe.INSTANCE, null);
  }

  private void damageRecipes(RecipeOutput output) {
    // tool damaging
    String damageFolder = "tables/tinker_station_damaging/";
    TinkerStationDamagingRecipeBuilder.damage(Ingredient.of(TinkerFluids.magmaBottle), 20)
      .save(output, location(damageFolder + "magma_bottle"));
    TinkerStationDamagingRecipeBuilder.damage(Ingredient.of(TinkerFluids.magma), 100)
      .save(output, location(damageFolder + "magma_bucket"));
    TinkerStationDamagingRecipeBuilder.damage(Ingredient.of(TinkerFluids.venomBottle), 200)
      .save(output, location(damageFolder + "venom_bottle"));
    TinkerStationDamagingRecipeBuilder.damage(Ingredient.of(TinkerFluids.venom), 1000)
      .save(output, location(damageFolder + "venom_bucket"));
    TinkerStationDamagingRecipeBuilder.damage(Ingredient.of(Items.LAVA_BUCKET), 500)
      .save(output, location(damageFolder + "lava_bucket"));
    TinkerStationDamagingRecipeBuilder.damage(Ingredient.of(TinkerFluids.blazingBlood), 2500)
      .save(output, location(damageFolder + "blazing_bucket"));
  }

  private void recyclingRecipes(RecipeOutput output) {
    // recipes for recycling vanilla tools
    String folder = "tables/recycling/";

    // default tools, though skip anything that contains metal
    // wood
    Pattern rod = Pattern.create(TConstruct.MOD_ID, "rod");
    PartBuilderRecycleBuilder.tool(Items.WOODEN_PICKAXE, Items.WOODEN_AXE)
      .result(rod, Items.STICK, 8)
      .save(output, location(folder + "wooden_axe"));
    PartBuilderRecycleBuilder.tool(Items.WOODEN_SWORD, Items.WOODEN_HOE)
      .result(rod, Items.STICK, 5)
      .save(output, location(folder + "wooden_sword"));
    PartBuilderRecycleBuilder.tool(Items.WOODEN_SHOVEL)
      .result(rod, Items.STICK, 4)
      .save(output, location(folder + "wooden_shovel"));
    Pattern string = Pattern.create(TConstruct.MOD_ID, "bowstring");
    PartBuilderRecycleBuilder.tool(Items.BOW)
      .result(rod, Items.STICK, 3)
      .result(string, Items.STRING, 3)
      .save(output, location(folder + "bow"));
    Pattern ingot = Pattern.create(TConstruct.MOD_ID, "ingot");
    PartBuilderRecycleBuilder.tool(Items.CROSSBOW)
      .result(rod, Items.STICK, 3)
      .result(string, Items.STRING, 2)
      .result(ingot, Tags.Items.INGOTS_IRON, 1)
      .save(output, location(folder + "crossbow"));
    PartBuilderRecycleBuilder.tool(Items.FISHING_ROD)
      .result(rod, Items.STICK, 3)
      .result(string, Items.STRING, 2)
      .save(output, location(folder + "fishing_rod"));
    // stone
    Pattern block = Pattern.create(TConstruct.MOD_ID, "block");
    PartBuilderRecycleBuilder.tool(Items.STONE_PICKAXE, Items.STONE_AXE)
      .result(block, Items.COBBLESTONE, 3)
      .save(output, location(folder + "stone_axe"));
    PartBuilderRecycleBuilder.tool(Items.STONE_SWORD, Items.STONE_HOE)
      .result(block, Items.COBBLESTONE, 2)
      .save(output, location(folder + "stone_sword"));
    PartBuilderRecycleBuilder.tool(Items.STONE_SHOVEL)
      .result(block, Items.COBBLESTONE, 1)
      .save(output, location(folder + "stone_shovel"));
    // while you can melt it, flint and steel is literally just two items with nothing connecting them, so let the part builder recycle them
    PartBuilderRecycleBuilder.tool(Items.FLINT_AND_STEEL)
      .result(Pattern.create(TConstruct.MOD_ID, "shard"), Items.FLINT, 1)
      .result(ingot, Items.IRON_INGOT, 1)
      .save(output, location(folder + "flint_and_steel"));

    // leather armor
    Pattern leather = Pattern.create(TConstruct.MOD_ID, "maille");
    PartBuilderRecycleBuilder.tool(Items.LEATHER_HELMET)
      .result(leather, Items.LEATHER, 5)
      .save(output, location(folder + "leather_helmet"));
    PartBuilderRecycleBuilder.tool(Items.LEATHER_CHESTPLATE)
      .result(leather, Items.LEATHER, 8)
      .save(output, location(folder + "leather_chestplate"));
    PartBuilderRecycleBuilder.tool(Items.LEATHER_LEGGINGS, Items.LEATHER_HORSE_ARMOR)
      .result(leather, Items.LEATHER, 7)
      .save(output, location(folder + "leather_leggings"));
    PartBuilderRecycleBuilder.tool(Items.LEATHER_BOOTS)
      .result(leather, Items.LEATHER, 4)
      .save(output, location(folder + "leather_boots"));

    // turtle shell
    Pattern scale = Pattern.create(TConstruct.MOD_ID, "scale");
    PartBuilderRecycleBuilder.tool(Items.TURTLE_HELMET)
      .result(scale, Items.TURTLE_SCUTE, 5)
      .save(output, location(folder + "turtle_helmet"));

    // twilight forest
    Function<String,Item> tf = name -> FakeRegistryEntry.item(Identifier.fromNamespaceAndPath(ModIds.TWILIGHT_FOREST, name));
    RecipeOutput tfOutput = output.withConditions(new ModLoadedCondition(ModIds.TWILIGHT_FOREST));
    // naga scale armor
    String tfFolder = folder + "twilightforest/";
    Item nagaScale = tf.apply("naga_scale");
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("naga_chestplate")))
      .result(scale, ItemOutput.fromItem(nagaScale, 8))
      .save(tfOutput, location(tfFolder + "naga_chestplate"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("naga_leggings")))
      .result(scale, ItemOutput.fromItem(nagaScale, 7))
      .save(tfOutput, location(tfFolder + "naga_leggings"));
    // ironwood armor and tools
    TagKey<Item> ironwoodIngot = TagKey.create(Registries.ITEM, Mantle.commonResource("ingots/ironwood"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("ironwood_pickaxe"), tf.apply("ironwood_axe")))
      .result(ingot, ironwoodIngot, 3)
      .save(tfOutput, location(tfFolder + "ironwood_axe"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("ironwood_sword"), tf.apply("ironwood_hoe")))
      .result(ingot, ironwoodIngot, 2)
      .save(tfOutput, location(tfFolder + "ironwood_sword"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("ironwood_shovel")))
      .result(ingot, ironwoodIngot, 1)
      .save(tfOutput, location(tfFolder + "ironwood_shovel"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("ironwood_helmet")))
      .result(ingot, ironwoodIngot, 5)
      .save(tfOutput, location(tfFolder + "ironwood_helmet"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("ironwood_chestplate")))
      .result(ingot, ironwoodIngot, 8)
      .save(tfOutput, location(tfFolder + "ironwood_chestplate"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("ironwood_leggings")))
      .result(ingot, ironwoodIngot, 7)
      .save(tfOutput, location(tfFolder + "ironwood_leggings"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("ironwood_boots")))
      .result(ingot, ironwoodIngot, 4)
      .save(tfOutput, location(tfFolder + "ironwood_boots"));
    // arctic
    Item arcticFur = tf.apply("arctic_fur");
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("arctic_helmet")))
      .result(leather, ItemOutput.fromItem(arcticFur, 5))
      .save(tfOutput, location(tfFolder + "arctic_helmet"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("arctic_chestplate")))
      .result(leather, ItemOutput.fromItem(arcticFur, 8))
      .save(tfOutput, location(tfFolder + "arctic_chestplate"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("arctic_leggings")))
      .result(leather, ItemOutput.fromItem(arcticFur, 7))
      .save(tfOutput, location(tfFolder + "arctic_leggings"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("arctic_boots")))
      .result(leather, ItemOutput.fromItem(arcticFur, 4))
      .save(tfOutput, location(tfFolder + "arctic_boots"));
    // arctic
    Item alphaYetiFur = tf.apply("alpha_yeti_fur");
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("yeti_helmet")))
      .result(leather, ItemOutput.fromItem(alphaYetiFur, 5))
      .save(tfOutput, location(tfFolder + "yeti_helmet"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("yeti_chestplate")))
      .result(leather, ItemOutput.fromItem(alphaYetiFur, 8))
      .save(tfOutput, location(tfFolder + "yeti_chestplate"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("yeti_leggings")))
      .result(leather, ItemOutput.fromItem(alphaYetiFur, 7))
      .save(tfOutput, location(tfFolder + "yeti_leggings"));
    PartBuilderRecycleBuilder.tool(Ingredient.of(tf.apply("yeti_boots")))
      .result(leather, ItemOutput.fromItem(alphaYetiFur, 4))
      .save(tfOutput, location(tfFolder + "yeti_boots"));
  }
}
