package slimeknights.tconstruct.smeltery.data;

import java.util.stream.Stream;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.entity.EntityTypes;
import com.jaymostinkering.neo.common.crafting.Ingredients;
import com.jaymostinkering.neo.data.recipes.RecipeProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.recipes.ShapelessRecipeBuilder;
import net.minecraft.data.recipes.SimpleCookingRecipeBuilder;
import net.minecraft.data.recipes.SingleItemRecipeBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import com.jaymostinkering.neo.common.NeoForgeMod;
import com.jaymostinkering.neo.common.Tags;
import com.jaymostinkering.neo.common.conditions.ICondition;
import com.jaymostinkering.neo.common.conditions.ItemExistsCondition;
import com.jaymostinkering.neo.common.conditions.ModLoadedCondition;
import com.jaymostinkering.neo.common.crafting.BlockTagIngredient;
import com.jaymostinkering.neo.common.crafting.CompoundIngredient;
import com.jaymostinkering.neo.common.crafting.DifferenceIngredient;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.fluids.crafting.SizedFluidIngredient;
import com.jaymostinkering.neo.registries.holdersets.OrHolderSet;
import slimeknights.mantle.datagen.MantleTags;
import slimeknights.mantle.fluid.MantleFluids;
import slimeknights.mantle.fluid.PotionFluidType;
import slimeknights.mantle.recipe.condition.TagFilledCondition;
import slimeknights.mantle.recipe.cooking.CookingRecipeBuilder;
import slimeknights.mantle.recipe.crafting.retextured.ShapedRetexturedRecipeBuilder;
import slimeknights.mantle.recipe.data.ICommonRecipeHelper;
import slimeknights.mantle.recipe.helper.ItemOutput;
import slimeknights.mantle.recipe.ingredient.EntityIngredient;
import slimeknights.mantle.recipe.ingredient.IngredientHelper;
import slimeknights.mantle.recipe.ingredient.item.PotionDisplayIngredient;
import slimeknights.mantle.registration.deferred.PotionDeferredRegister.PotionType;
import slimeknights.mantle.registration.object.FluidObject;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.config.ConfigEnabledCondition;
import slimeknights.tconstruct.common.data.BaseRecipeProvider;
import slimeknights.tconstruct.common.data.FakeRegistryEntry;
import slimeknights.tconstruct.common.registration.object.GeodeItemObject;
import slimeknights.tconstruct.common.registration.object.GeodeItemObject.BudSize;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.library.TinkerEffects;
import slimeknights.tconstruct.library.data.recipe.ISmelteryRecipeHelper;
import slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder;
import slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder.CommonRecipe;
import slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder.MetalMelting;
import slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder.ToolItemMelting;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.library.recipe.alloying.AlloyRecipeBuilder;
import slimeknights.tconstruct.library.recipe.casting.container.ContainerFillingRecipeBuilder;
import slimeknights.tconstruct.library.recipe.casting.item.ItemCastingRecipeBuilder;
import slimeknights.tconstruct.library.recipe.casting.potion.PotionCastingRecipeBuilder;
import slimeknights.tconstruct.library.recipe.entitymelting.EntityMeltingRecipeBuilder;
import slimeknights.tconstruct.library.recipe.fuel.MeltingFuelBuilder;
import slimeknights.tconstruct.library.recipe.ingredient.MaterialIngredient;
import slimeknights.tconstruct.library.recipe.ingredient.NoContainerIngredient;
import slimeknights.tconstruct.library.recipe.melting.IMeltingRecipe;
import slimeknights.tconstruct.library.recipe.melting.MeltingRecipeBuilder;
import slimeknights.tconstruct.library.recipe.melting.MeltingRecipeInput.OreRateType;
import slimeknights.tconstruct.library.recipe.molding.MoldingRecipeBuilder;
import slimeknights.tconstruct.plugin.ModIds;
import slimeknights.tconstruct.shared.TinkerCommons;
import slimeknights.tconstruct.shared.TinkerMaterials;
import slimeknights.tconstruct.shared.block.SlimeType;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.smeltery.block.component.SearedTankBlock.TankType;
import slimeknights.tconstruct.tools.TinkerModifiers;
import slimeknights.tconstruct.tools.TinkerToolParts;
import slimeknights.tconstruct.tools.data.material.MaterialIds;
import slimeknights.tconstruct.world.TinkerHeadType;
import slimeknights.tconstruct.world.TinkerWorld;
import slimeknights.tconstruct.world.block.FoliageType;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Function;

import static slimeknights.mantle.Mantle.COMMON;
import static slimeknights.mantle.Mantle.commonResource;
import static slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder.ARMOR;
import static slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder.ARMOR_PLUS;
import static slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder.AXES;
import static slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder.BOOTS;
import static slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder.CHESTPLATE;
import static slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder.HELMET;
import static slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder.LEGGINGS_PLUS;
import static slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder.SHOVEL_PLUS;
import static slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder.SWORD;
import static slimeknights.tconstruct.library.data.recipe.SmelteryRecipeBuilder.TOOLS;

public class SmelteryRecipeProvider extends BaseRecipeProvider implements ISmelteryRecipeHelper, ICommonRecipeHelper {
  public SmelteryRecipeProvider(PackOutput packOutput, CompletableFuture<HolderLookup.Provider> registries) {
    super(packOutput, registries);
  }

  @Override
  public String getName() {
    return "Tinkers' Construct Smeltery Recipes";
  }

  @Override
  protected void buildRecipes(RecipeOutput output, HolderLookup.Provider registries) {
    this.addCraftingRecipes(output);
    this.addSmelteryRecipes(output);
    this.addFoundryRecipes(output);
    this.addTagRecipes(output);
    this.addMeltingRecipes(output);
    this.addCastingRecipes(output);
    this.addAlloyRecipes(output);
    this.addEntityMeltingRecipes(output);
    this.addCompatRecipes(output);
  }

  private void addCraftingRecipes(RecipeOutput output) {
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.MISC, TinkerSmeltery.copperCan, 3)
      .define('c', Tags.Items.INGOTS_COPPER)
      .pattern("c c")
      .pattern(" c ")
      .unlockedBy("has_item", has(Tags.Items.INGOTS_COPPER))
      .save(output, RecipeOutput.key(prefix(TinkerSmeltery.copperCan, "smeltery/")));

    // sand casts
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.MISC, TinkerSmeltery.blankSandCast, 4)
      .requires(Tags.Items.SANDS_COLORLESS)
      .unlockedBy("has_casting", has(TinkerSmeltery.searedTable))
      .save(output, RecipeOutput.key(location("smeltery/sand_cast")));
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.MISC, TinkerSmeltery.blankRedSandCast, 4)
      .requires(Tags.Items.SANDS_RED)
      .unlockedBy("has_casting", has(TinkerSmeltery.searedTable))
      .save(output, RecipeOutput.key(location("smeltery/red_sand_cast")));

    // pick up sand casts from the table
    MoldingRecipeBuilder.moldingTable(TinkerSmeltery.blankSandCast)
      .material(TinkerTags.Items.SAND_CASTS)
      .save(output, location("smeltery/sand_cast_pickup"));
    MoldingRecipeBuilder.moldingTable(TinkerSmeltery.blankRedSandCast)
      .material(TinkerTags.Items.RED_SAND_CASTS)
      .save(output, location("smeltery/red_sand_cast_pickup"));

    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.endFluidCannon)
      .define('R', Tags.Items.DUSTS_REDSTONE)
      .define('T', Items.SHULKER_SHELL)
      .define('C', TinkerMaterials.knightmetal.getIngotTag())
      .pattern(" R ")
      .pattern("CTC")
      .pattern("CCC")
      .unlockedBy("has_item", has(TinkerMaterials.knightmetal.getIngotTag()))
      .save(output, RecipeOutput.key(location("smeltery/end_fluid_cannon")));
  }

  private void addSmelteryRecipes(RecipeOutput output) {
    String folder = "smeltery/seared/";
    // grout crafting
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.grout, 2)
      .requires(Items.CLAY_BALL)
      .requires(ItemTags.SAND)
      .requires(Blocks.GRAVEL)
      .unlockedBy("has_item", has(Items.CLAY_BALL))
      .save(output, RecipeOutput.key(prefix(id(TinkerSmeltery.grout), folder)));
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.grout, 8)
      .requires(Blocks.CLAY)
      .requires(ItemTags.SAND).requires(ItemTags.SAND).requires(ItemTags.SAND).requires(ItemTags.SAND)
      .requires(Blocks.GRAVEL).requires(Blocks.GRAVEL).requires(Blocks.GRAVEL).requires(Blocks.GRAVEL)
      .unlockedBy("has_item", has(Blocks.CLAY))
      .save(output, RecipeOutput.key(wrap(TinkerSmeltery.grout, folder, "_multiple")));

    // seared bricks from grout
    CookingRecipeBuilder.builder(TinkerSmeltery.searedBrick)
      .requires(TinkerSmeltery.grout)
      .experience(0.3f)
      .unlockedBy("has_item", has(TinkerSmeltery.grout))
      .saveSmelting(output, wrap(TinkerSmeltery.searedBrick, folder, "_smelting"))
      .saveBlasting(output.withConditions(not(new ModLoadedCondition(ModIds.CERAMICS))), wrap(TinkerSmeltery.searedBrick, folder, "_blasting"));

    // block from bricks
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.searedBricks)
                       .define('b', TinkerSmeltery.searedBrick)
                       .pattern("bb")
                       .pattern("bb")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(wrap(TinkerSmeltery.searedBricks, folder, "_from_brick")));
    // ladder from bricks
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.searedLadder, 4)
                       .define('b', TinkerSmeltery.searedBrick)
                       .define('B', TinkerTags.BlockItems.SEARED_BRICKS.item())
                       .pattern("b b")
                       .pattern("b b")
                       .pattern("BBB")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(prefix(TinkerSmeltery.searedLadder, folder)));

    // cobble -> stone
    SimpleCookingRecipeBuilder.smelting(Ingredient.of(TinkerSmeltery.searedCobble.get()), RecipeCategory.BUILDING_BLOCKS, CookingBookCategory.BLOCKS, TinkerSmeltery.searedStone, 0.1f, 200)
                        .unlockedBy("has_item", has(TinkerSmeltery.searedCobble.get()))
                        .save(output, RecipeOutput.key(wrap(TinkerSmeltery.searedStone, folder, "_smelting")));
    // stone -> paver
    SimpleCookingRecipeBuilder.smelting(Ingredient.of(TinkerSmeltery.searedStone.get()), RecipeCategory.BUILDING_BLOCKS, CookingBookCategory.BLOCKS, TinkerSmeltery.searedPaver, 0.1f, 200)
                        .unlockedBy("has_item", has(TinkerSmeltery.searedStone.get()))
                        .save(output, RecipeOutput.key(wrap(TinkerSmeltery.searedPaver, folder, "_smelting")));
    // stone -> bricks
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.searedBricks, 4)
                       .define('b', TinkerSmeltery.searedStone)
                       .pattern("bb")
                       .pattern("bb")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedStone))
                       .save(output, RecipeOutput.key(wrap(TinkerSmeltery.searedBricks, folder, "_crafting")));
    // bricks -> cracked
    SimpleCookingRecipeBuilder.smelting(Ingredient.of(TinkerSmeltery.searedBricks), RecipeCategory.BUILDING_BLOCKS, CookingBookCategory.BLOCKS, TinkerSmeltery.searedCrackedBricks, 0.1f, 200)
                        .unlockedBy("has_item", has(TinkerSmeltery.searedBricks))
                        .save(output, RecipeOutput.key(wrap(TinkerSmeltery.searedCrackedBricks, folder, "_smelting")));
    // brick slabs -> fancy
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.searedFancyBricks)
                       .define('s', TinkerSmeltery.searedBricks.getSlab())
                       .pattern("s")
                       .pattern("s")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBricks.getSlab()))
                       .save(output, RecipeOutput.key(wrap(TinkerSmeltery.searedFancyBricks, folder, "_crafting")));
    // bricks or stone as input
    this.searedStonecutter(output, TinkerSmeltery.searedBricks, folder);
    this.searedStonecutter(output, TinkerSmeltery.searedFancyBricks, folder);
    this.searedStonecutter(output, TinkerSmeltery.searedTriangleBricks, folder);

    // seared glass
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.searedGlass)
                       .define('b', TinkerSmeltery.searedBrick)
                       .define('G', Tags.Items.GLASS_BLOCKS_COLORLESS)
                       .pattern(" b ")
                       .pattern("bGb")
                       .pattern(" b ")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(prefix(TinkerSmeltery.searedGlass, folder)));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.searedLamp)
      .define('b', TinkerSmeltery.searedBrick)
      .define('G', Blocks.GLOWSTONE)
      .pattern(" b ")
      .pattern("bGb")
      .pattern(" b ")
      .unlockedBy("has_item", has(Blocks.GLOWSTONE))
      .save(output, RecipeOutput.key(prefix(TinkerSmeltery.searedLamp, folder)));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerSmeltery.searedGlassPane, 16)
                       .define('#', TinkerSmeltery.searedGlass)
                       .pattern("###")
                       .pattern("###")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedGlass))
                       .save(output, RecipeOutput.key(prefix(TinkerSmeltery.searedGlassPane, folder)));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.searedSoulGlass)
                       .define('b', TinkerSmeltery.searedBrick)
                       .define('G', TinkerCommons.soulGlass)
                       .pattern(" b ")
                       .pattern("bGb")
                       .pattern(" b ")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(prefix(TinkerSmeltery.searedSoulGlass, folder)));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerSmeltery.searedSoulGlassPane, 16)
                       .define('#', TinkerSmeltery.searedSoulGlass)
                       .pattern("###")
                       .pattern("###")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedSoulGlass))
                       .save(output, RecipeOutput.key(prefix(TinkerSmeltery.searedSoulGlassPane, folder)));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.searedTintedGlass)
                       .define('b', TinkerSmeltery.searedBrick)
                       .define('G', Tags.Items.GLASS_BLOCKS_TINTED)
                       .pattern(" b ")
                       .pattern("bGb")
                       .pattern(" b ")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(prefix(TinkerSmeltery.searedTintedGlass, folder)));

    // stairs and slabs
    this.slabStairsCrafting(output, TinkerSmeltery.searedStone, folder, true);
    this.stairSlabWallCrafting(output, TinkerSmeltery.searedCobble, folder, true);
    this.slabStairsCrafting(output, TinkerSmeltery.searedPaver, folder, true);
    this.stairSlabWallCrafting(output, TinkerSmeltery.searedBricks, folder, true);

    // tanks
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.searedTank.get(TankType.FUEL_TANK))
                       .define('#', TinkerSmeltery.searedBrick)
                       .define('B', Tags.Items.GLASS_BLOCKS)
                       .pattern("###")
                       .pattern("#B#")
                       .pattern("###")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(location(folder + "fuel_tank")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.searedTank.get(TankType.FUEL_GAUGE))
                       .define('#', TinkerSmeltery.searedBrick)
                       .define('B', Tags.Items.GLASS_BLOCKS)
                       .pattern("#B#")
                       .pattern("BBB")
                       .pattern("#B#")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(location(folder + "fuel_gauge")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.searedTank.get(TankType.INGOT_TANK))
                       .define('#', TinkerSmeltery.searedBrick)
                       .define('B', Tags.Items.GLASS_BLOCKS)
                       .pattern("#B#")
                       .pattern("#B#")
                       .pattern("#B#")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(location(folder + "ingot_tank")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.searedTank.get(TankType.INGOT_GAUGE))
                       .define('#', TinkerSmeltery.searedBrick)
                       .define('B', Tags.Items.GLASS_BLOCKS)
                       .pattern("B#B")
                       .pattern("#B#")
                       .pattern("B#B")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(location(folder + "ingot_gauge")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerSmeltery.searedLantern.get(), 3)
                       .define('C', Tags.Items.INGOTS_IRON)
                       .define('B', TinkerSmeltery.searedBrick)
                       .define('P', TinkerSmeltery.searedGlassPane)
                       .pattern(" C ")
                       .pattern("PPP")
                       .pattern("BBB")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(location(folder + "lantern")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.searedCastingTank.get())
                       .define('B', TinkerSmeltery.searedBrick)
                       .define('G', Tags.Items.GLASS_BLOCKS)
                       .define('C', Tags.Items.INGOTS_COPPER)
                       .pattern("BGB")
                       .pattern("CGC")
                       .pattern("BGB")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(location(folder + "seared_casting_tank")));

    // fluid transfer
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.searedFaucet.get(), 3)
                       .define('#', TinkerSmeltery.searedBrick)
                       .pattern("# #")
                       .pattern(" # ")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(location(folder + "faucet")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.searedChannel.get(), 5)
                       .define('#', TinkerSmeltery.searedBrick)
                       .pattern("# #")
                       .pattern("###")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(location(folder + "channel")));

    // casting
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerSmeltery.searedBasin.get())
                       .define('#', TinkerSmeltery.searedBrick)
                       .pattern("# #")
                       .pattern("# #")
                       .pattern("###")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(location(folder + "basin")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerSmeltery.searedTable.get())
                       .define('#', TinkerSmeltery.searedBrick)
                       .pattern("###")
                       .pattern("# #")
                       .pattern("# #")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(location(folder + "table")));

    // peripherals
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.copperGauge, 4)
      .define('G', Tags.Items.GLASS_PANES_COLORLESS)
      .define('C', Tags.Items.INGOTS_COPPER)
      .pattern(" C ")
      .pattern("CGC")
      .pattern(" C ")
      .unlockedBy("has_item", has(Tags.Items.INGOTS_COPPER))
      .save(output, RecipeOutput.key(location(folder + "gauge")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.searedDrain)
      .define('#', TinkerSmeltery.searedBrick)
      .define('C', Tags.Items.INGOTS_COPPER)
      .pattern("# #")
      .pattern("C C")
      .pattern("# #")
      .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
      .save(output, RecipeOutput.key(location(folder + "drain")));
    ShapedRetexturedRecipeBuilder.shaped(TinkerSmeltery.searedDrain)
      .category(RecipeCategory.REDSTONE)
      .define('#', TinkerTags.BlockItems.SMELTERY_BRICKS.item())
      .define('C', Tags.Items.INGOTS_COPPER)
      .pattern("C#C")
      .unlockedBy("has_item", has(TinkerTags.BlockItems.SMELTERY_BRICKS.item()))
      .source('#')
      .save(output, location(folder + "drain_retextured"));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.searedChute)
      .define('#', TinkerSmeltery.searedBrick)
      .define('C', Tags.Items.INGOTS_COPPER)
      .pattern("#C#")
      .pattern("   ")
      .pattern("#C#")
      .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
      .save(output, RecipeOutput.key(location(folder + "chute")));
    ShapedRetexturedRecipeBuilder.shaped(TinkerSmeltery.searedChute)
      .category(RecipeCategory.REDSTONE)
      .define('#', TinkerTags.BlockItems.SMELTERY_BRICKS.item())
      .define('C', Tags.Items.INGOTS_COPPER)
      .pattern("C")
      .pattern("#")
      .pattern("C")
      .unlockedBy("has_item", has(TinkerTags.BlockItems.SMELTERY_BRICKS.item()))
      .source('#')
      .save(output, location(folder + "chute_retextured"));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.searedDuct)
      .define('#', TinkerSmeltery.searedBrick)
      .define('C', Tags.Items.INGOTS_GOLD)
      .pattern("# #")
      .pattern("C C")
      .pattern("# #")
      .unlockedBy("has_item", has(Tags.Items.INGOTS_GOLD))
      .save(output, RecipeOutput.key(location(folder + "duct")));
    ShapedRetexturedRecipeBuilder.shaped(TinkerSmeltery.searedDuct)
      .category(RecipeCategory.REDSTONE)
      .define('#', TinkerTags.BlockItems.SMELTERY_BRICKS.item())
      .define('C', Tags.Items.INGOTS_GOLD)
      .pattern("C#C")
      .unlockedBy("has_item", has(TinkerTags.BlockItems.SMELTERY_BRICKS.item()))
      .source('#')
      .save(output, location(folder + "duct_retextured"));

    // controllers
    Ingredient similarTanks = NoContainerIngredient.of(TinkerSmeltery.searedTank.get(TankType.FUEL_GAUGE), TinkerSmeltery.searedTank.get(TankType.INGOT_GAUGE));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerSmeltery.searedMelter)
                       .define('G', similarTanks)
                       .define('B', TinkerSmeltery.searedBrick)
                       .pattern("BGB")
                       .pattern("BBB")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(location(folder + "melter")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerSmeltery.searedHeater)
                       .define('B', TinkerSmeltery.searedBrick)
                       .pattern("BBB")
                       .pattern("B B")
                       .pattern("BBB")
                       .unlockedBy("has_item", has(TinkerSmeltery.searedBrick))
                       .save(output, RecipeOutput.key(location(folder + "heater")));
    // fluid cannon
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.searedFluidCannon)
      .define('R', Tags.Items.DUSTS_REDSTONE)
      .define('T', similarTanks)
      .define('C', Tags.Items.INGOTS_COPPER)
      .pattern(" R ")
      .pattern("CTC")
      .pattern("CCC")
      .unlockedBy("has_item", has(Tags.Items.INGOTS_COPPER))
      .save(output, RecipeOutput.key(location(folder + "fluid_cannon")));

    // casting
    String castingFolder = "smeltery/casting/seared/";

    ItemCastingRecipeBuilder.basinRecipe(TinkerSmeltery.searedStone)
                            .setFluidAndTime(TinkerFluids.searedStone, FluidValues.BRICK_BLOCK)
                            .save(output, location(castingFolder + "stone/block_from_seared"));
    this.ingotCasting(output, TinkerFluids.searedStone, FluidValues.BRICK, TinkerSmeltery.searedBrick, castingFolder + "brick");
    ItemCastingRecipeBuilder.basinRecipe(TinkerSmeltery.searedGlass)
                            .setFluidAndTime(TinkerFluids.searedStone, FluidValues.BRICK_BLOCK)
                            .setCast(Tags.Items.GLASS_BLOCKS_COLORLESS, true)
                            .save(output, location(castingFolder + "glass"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerSmeltery.searedLamp)
      .setFluidAndTime(TinkerFluids.searedStone, FluidValues.BRICK_BLOCK)
      .setCast(Blocks.GLOWSTONE, true)
      .save(output, location(castingFolder + "lamp"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerSmeltery.searedSoulGlass)
                            .setFluidAndTime(TinkerFluids.searedStone, FluidValues.BRICK_BLOCK)
                            .setCast(TinkerCommons.soulGlass, true)
                            .save(output, location(castingFolder + "glass_soul"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerSmeltery.searedTintedGlass)
                            .setFluidAndTime(TinkerFluids.searedStone, FluidValues.BRICK_BLOCK)
                            .setCast(Tags.Items.GLASS_BLOCKS_TINTED, true)
                            .save(output, location(castingFolder + "glass_tinted"));
    // discount for casting panes
    ItemCastingRecipeBuilder.tableRecipe(TinkerSmeltery.searedGlassPane)
                            .setFluidAndTime(TinkerFluids.searedStone, FluidValues.BRICK)
                            .setCast(Tags.Items.GLASS_PANES_COLORLESS, true)
                            .save(output, location(castingFolder + "glass_pane"));
    ItemCastingRecipeBuilder.tableRecipe(TinkerSmeltery.searedSoulGlassPane)
                            .setFluidAndTime(TinkerFluids.searedStone, FluidValues.BRICK)
                            .setCast(TinkerCommons.soulGlassPane, true)
                            .save(output, location(castingFolder + "glass_pane_soul"));

    // smeltery controller
    ItemCastingRecipeBuilder.retexturedBasinRecipe(ItemOutput.fromItem(TinkerSmeltery.smelteryController))
                            .setCast(TinkerTags.BlockItems.SMELTERY_BRICKS.item(), true)
                            .setFluidAndTime(TinkerFluids.moltenCopper, FluidValues.INGOT * 4)
                            .save(output, prefix(TinkerSmeltery.smelteryController, castingFolder));

    // craft seared stone from clay and stone
    // button is the closest we have to a single stone brick, just go with it, better than not having the recipe
    ItemCastingRecipeBuilder.tableRecipe(TinkerSmeltery.searedBrick)
                            .setFluidAndTime(TinkerFluids.moltenClay, FluidValues.BRICK / 2)
                            .setCast(Items.FLINT, true) // if gravel works, flint makes sense to use
                            .save(output, location(castingFolder + "brick_composite"));
    // cobble
    searedCasting(output, TinkerSmeltery.searedCobble, CompoundIngredient.of(Ingredients.of(Tags.Items.COBBLESTONES), Ingredients.of(Blocks.GRAVEL)), castingFolder + "cobble/block");
    searedSlabCasting(output, TinkerSmeltery.searedCobble.getSlab(), Ingredient.of(Blocks.COBBLESTONE_SLAB), castingFolder + "cobble/slab");
    searedCasting(output, TinkerSmeltery.searedCobble.getStairs(), Ingredient.of(Blocks.COBBLESTONE_STAIRS), castingFolder + "cobble/stairs");
    searedCasting(output, TinkerSmeltery.searedCobble.getWall(), Ingredient.of(Blocks.COBBLESTONE_WALL), castingFolder + "cobble/wall");
    // stone
    searedCasting(output, TinkerSmeltery.searedStone, Ingredients.of(Tags.Items.STONES), castingFolder + "stone/block_from_clay");
    searedSlabCasting(output, TinkerSmeltery.searedStone.getSlab(), Ingredient.of(Blocks.STONE_SLAB), castingFolder + "stone/slab");
    searedCasting(output, TinkerSmeltery.searedStone.getStairs(), Ingredient.of(Blocks.STONE_STAIRS), castingFolder + "stone/stairs");
    // stone bricks
    searedCasting(output, TinkerSmeltery.searedBricks, Ingredient.of(Blocks.STONE_BRICKS), castingFolder + "bricks/block");
    searedSlabCasting(output, TinkerSmeltery.searedBricks.getSlab(), Ingredient.of(Blocks.STONE_BRICK_SLAB), castingFolder + "bricks/slab");
    searedCasting(output, TinkerSmeltery.searedBricks.getStairs(), Ingredient.of(Blocks.STONE_BRICK_STAIRS), castingFolder + "bricks/stairs");
    searedCasting(output, TinkerSmeltery.searedBricks.getWall(), Ingredient.of(Blocks.STONE_BRICK_WALL), castingFolder + "bricks/wall");
    // other seared
    searedCasting(output, TinkerSmeltery.searedCrackedBricks, Ingredient.of(Blocks.CRACKED_STONE_BRICKS), castingFolder + "cracked");
    searedCasting(output, TinkerSmeltery.searedFancyBricks, Ingredient.of(Blocks.CHISELED_STONE_BRICKS), castingFolder + "chiseled");
    searedCasting(output, TinkerSmeltery.searedPaver, Ingredient.of(Blocks.SMOOTH_STONE), castingFolder + "paver");

    // seared blocks
    String meltingFolder = "smeltery/melting/seared/";

    // double efficiency when using smeltery for grout
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.grout), TinkerFluids.searedStone, FluidValues.BRICK * 2, 1.5f)
                        .save(output, location(meltingFolder + "grout"));
    // seared stone
    // stairs are here since the cheapest stair recipe is stone cutter, 1 to 1
    MeltingRecipeBuilder.melting(CompoundIngredient.of(Ingredients.of(TinkerTags.BlockItems.SEARED_BLOCKS.item()),
                                                       Ingredient.of(TinkerSmeltery.searedLadder, TinkerSmeltery.searedLamp,
                                                         TinkerSmeltery.searedCobble.getWall(), TinkerSmeltery.searedBricks.getWall(),
                                                         TinkerSmeltery.searedCobble.getStairs(), TinkerSmeltery.searedStone.getStairs(), TinkerSmeltery.searedBricks.getStairs(), TinkerSmeltery.searedPaver.getStairs())),
																 TinkerFluids.searedStone, FluidValues.BRICK_BLOCK, 2.0f)
                        .save(output, location(meltingFolder + "block"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedCobble.getSlab(), TinkerSmeltery.searedStone.getSlab(), TinkerSmeltery.searedBricks.getSlab(), TinkerSmeltery.searedPaver.getSlab()),
																 TinkerFluids.searedStone, FluidValues.BRICK_BLOCK / 2, 1.5f)
                        .save(output, location(meltingFolder + "slab"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedBrick), TinkerFluids.searedStone, FluidValues.BRICK, 1.0f)
                        .save(output, location(meltingFolder + "brick"));

    // melt down smeltery components
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedFaucet, TinkerSmeltery.searedChannel), TinkerFluids.searedStone, FluidValues.BRICK, 1.5f)
                        .save(output, location(meltingFolder + "faucet"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedBasin, TinkerSmeltery.searedTable), TinkerFluids.searedStone, FluidValues.BRICK * 7, 2.5f)
                        .save(output, location(meltingFolder + "casting"));
    // tanks
    MeltingRecipeBuilder.melting(NoContainerIngredient.of(TinkerSmeltery.searedTank.get(TankType.FUEL_TANK)), TinkerFluids.searedStone, FluidValues.BRICK * 8, 3f)
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_BLOCK))
                        .save(output, location(meltingFolder + "fuel_tank"));
    MeltingRecipeBuilder.melting(NoContainerIngredient.of(TinkerSmeltery.searedTank.get(TankType.INGOT_TANK)), TinkerFluids.searedStone, FluidValues.BRICK * 6, 2.5f)
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_BLOCK * 3))
                        .save(output, location(meltingFolder + "ingot_tank"));
    MeltingRecipeBuilder.melting(NoContainerIngredient.of(TinkerSmeltery.searedTank.get(TankType.FUEL_GAUGE), TinkerSmeltery.searedTank.get(TankType.INGOT_GAUGE)), TinkerFluids.searedStone, FluidValues.BRICK * 4, 2f)
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_BLOCK * 5))
                        .save(output, location(meltingFolder + "gauge"));
    MeltingRecipeBuilder.melting(NoContainerIngredient.of(TinkerSmeltery.searedLantern), TinkerFluids.searedStone, FluidValues.BRICK * 2, 1.0f)
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_PANE))
                        .addByproduct(TinkerFluids.moltenIron.result(FluidValues.INGOT / 3))
                        .save(output, location(meltingFolder + "lantern"));
    MeltingRecipeBuilder.melting(NoContainerIngredient.of(TinkerSmeltery.searedCastingTank), TinkerFluids.moltenCopper, FluidValues.INGOT * 2, 2.5f)
                        .addByproduct(TinkerFluids.searedStone.result(FluidValues.BRICK * 4))
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_BLOCK * 3))
                        .save(output, location(meltingFolder + "seared_casting_tank"));
    // glass
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedGlass), TinkerFluids.searedStone, FluidValues.BRICK * 4, 2f)
                        .addByproduct(TinkerFluids.moltenGlass.result( FluidValues.GLASS_BLOCK))
                        .save(output, location(meltingFolder + "glass"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedSoulGlass), TinkerFluids.searedStone, FluidValues.BRICK * 4, 2f)
                        .addByproduct(TinkerFluids.liquidSoul.result( FluidValues.GLASS_BLOCK))
                        .save(output, location(meltingFolder + "glass_soul"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedTintedGlass), TinkerFluids.searedStone, FluidValues.BRICK * 4, 2f)
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_BLOCK))
                        .addByproduct(TinkerFluids.moltenAmethyst.result(FluidValues.GEM * 2))
                        .save(output, location(meltingFolder + "glass_tinted"));
    // panes
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedGlassPane), TinkerFluids.searedStone, FluidValues.BRICK, 1.0f)
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_PANE))
                        .save(output, location(meltingFolder + "pane"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedSoulGlassPane), TinkerFluids.searedStone, FluidValues.BRICK, 1.0f)
                        .addByproduct(TinkerFluids.liquidSoul.result(FluidValues.GLASS_PANE))
                        .save(output, location(meltingFolder + "pane_soul"));
    // controllers
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedMelter), TinkerFluids.searedStone, FluidValues.BRICK * 9, 3.5f)
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_PANE * 5))
                        .save(output, location(meltingFolder + "melter"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedHeater), TinkerFluids.searedStone, FluidValues.BRICK * 8, 3f)
                        .save(output, location(meltingFolder + "heater"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedFluidCannon), TinkerFluids.moltenCopper, FluidValues.INGOT * 5, 2.5f)
                        .addByproduct(TinkerFluids.searedStone.result(FluidValues.BRICK * 4))
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_PANE * 5))
                        .save(output, location(meltingFolder + "fluid_cannon"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.smelteryController), TinkerFluids.moltenCopper, FluidValues.INGOT * 4, 3.5f)
                        .addByproduct(TinkerFluids.searedStone.result(FluidValues.BRICK * 4))
                        .save(output, location("smeltery/melting/metal/copper/smeltery_controller"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.copperGauge), TinkerFluids.moltenCopper, FluidValues.INGOT, 1f)
      .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_PANE / 5))
      .save(output, location("smeltery/melting/metal/copper/gauge"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedDrain, TinkerSmeltery.searedChute), TinkerFluids.moltenCopper, FluidValues.INGOT * 2, 2.5f)
                        .addByproduct(TinkerFluids.searedStone.result(FluidValues.BRICK * 4))
                        .save(output, location("smeltery/melting/metal/copper/smeltery_io"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.searedDuct), TinkerFluids.moltenGold, FluidValues.INGOT * 2, 2.5f)
                        .addByproduct(TinkerFluids.searedStone.result(FluidValues.BRICK * 4))
                        .save(output, location("smeltery/melting/metal/cobalt/seared_duct"));
  }

  private void addFoundryRecipes(RecipeOutput output) {
    String folder = "smeltery/scorched/";
    // grout crafting
    Ingredient soulSand = Ingredient.of(Blocks.SOUL_SAND, Blocks.SOUL_SOIL);
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.netherGrout, 2)
                          .requires(Items.MAGMA_CREAM)
                          .requires(soulSand)
                          .requires(Blocks.GRAVEL)
                          .unlockedBy("has_item", has(Items.MAGMA_CREAM))
                          .save(output, RecipeOutput.key(prefix(TinkerSmeltery.netherGrout, folder)));
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.netherGrout, 8)
                          .requires(Blocks.MAGMA_BLOCK)
                          .requires(soulSand).requires(soulSand).requires(soulSand).requires(soulSand)
                          .requires(Blocks.GRAVEL).requires(Blocks.GRAVEL).requires(Blocks.GRAVEL).requires(Blocks.GRAVEL)
                          .unlockedBy("has_item", has(Items.MAGMA_CREAM))
                          .save(output, RecipeOutput.key(wrap(TinkerSmeltery.netherGrout, folder, "_multiple")));

    // scorched bricks from grout
    CookingRecipeBuilder.builder(TinkerSmeltery.scorchedBrick)
      .requires(TinkerSmeltery.netherGrout)
      .experience(0.3f)
      .unlockedBy("has_item", has(TinkerSmeltery.netherGrout))
      .saveSmelting(output, wrap(TinkerSmeltery.scorchedBrick, folder, "_smelting"))
      .saveBlasting(output.withConditions(not(new ModLoadedCondition(ModIds.CERAMICS))), wrap(TinkerSmeltery.scorchedBrick, folder, "_blasting"));

    // block from bricks
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.scorchedBricks)
                       .define('b', TinkerSmeltery.scorchedBrick)
                       .pattern("bb")
                       .pattern("bb")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(wrap(TinkerSmeltery.scorchedBricks, folder, "_from_brick")));
    // ladder from bricks
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.scorchedLadder, 4)
                       .define('b', TinkerSmeltery.scorchedBrick)
                       .define('B', TinkerTags.BlockItems.SCORCHED_BLOCKS.item())
                       .pattern("b b")
                       .pattern("b b")
                       .pattern("BBB")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(prefix(TinkerSmeltery.scorchedLadder, folder)));

    // stone -> polished
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.polishedScorchedStone, 4)
                       .define('b', TinkerSmeltery.scorchedStone)
                       .pattern("bb")
                       .pattern("bb")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedStone))
                       .save(output, RecipeOutput.key(wrap(TinkerSmeltery.polishedScorchedStone, folder, "_crafting")));
    // polished -> bricks
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.scorchedBricks, 4)
                       .define('b', TinkerSmeltery.polishedScorchedStone)
                       .pattern("bb")
                       .pattern("bb")
                       .unlockedBy("has_item", has(TinkerSmeltery.polishedScorchedStone))
                       .save(output, RecipeOutput.key(wrap(TinkerSmeltery.scorchedBricks, folder, "_crafting")));
    // stone -> road
    SimpleCookingRecipeBuilder.smelting(Ingredient.of(TinkerSmeltery.scorchedStone), RecipeCategory.BUILDING_BLOCKS, CookingBookCategory.BLOCKS, TinkerSmeltery.scorchedRoad, 0.1f, 200)
                        .unlockedBy("has_item", has(TinkerSmeltery.scorchedStone))
                        .save(output, RecipeOutput.key(wrap(TinkerSmeltery.scorchedRoad, folder, "_smelting")));
    // brick slabs -> chiseled
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.chiseledScorchedBricks)
                       .define('s', TinkerSmeltery.scorchedBricks.getSlab())
                       .pattern("s")
                       .pattern("s")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBricks.getSlab()))
                       .save(output, RecipeOutput.key(wrap(TinkerSmeltery.chiseledScorchedBricks, folder, "_crafting")));
    // stonecutting
    this.scorchedStonecutter(output, TinkerSmeltery.polishedScorchedStone, folder);
    this.scorchedStonecutter(output, TinkerSmeltery.scorchedBricks, folder);
    this.scorchedStonecutter(output, TinkerSmeltery.chiseledScorchedBricks, folder);

    // scorched glass
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.scorchedGlass)
                       .define('b', TinkerSmeltery.scorchedBrick)
                       .define('G', Tags.Items.GEMS_QUARTZ)
                       .pattern(" b ")
                       .pattern("bGb")
                       .pattern(" b ")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(prefix(TinkerSmeltery.scorchedGlass, folder)));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.scorchedLamp)
      .define('b', TinkerSmeltery.scorchedBrick)
      .define('G', Blocks.GLOWSTONE)
      .pattern(" b ")
      .pattern("bGb")
      .pattern(" b ")
      .unlockedBy("has_item", has(Blocks.GLOWSTONE))
      .save(output, RecipeOutput.key(prefix(TinkerSmeltery.scorchedLamp, folder)));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.scorchedSoulGlass)
                       .define('b', TinkerSmeltery.scorchedBrick)
                       .define('G', TinkerCommons.soulGlass)
                       .pattern(" b ")
                       .pattern("bGb")
                       .pattern(" b ")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(prefix(TinkerSmeltery.scorchedSoulGlass, folder)));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.scorchedTintedGlass)
                       .define('b', TinkerSmeltery.scorchedBrick)
                       .define('G', Tags.Items.GLASS_BLOCKS_TINTED)
                       .pattern(" b ")
                       .pattern("bGb")
                       .pattern(" b ")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(prefix(TinkerSmeltery.scorchedTintedGlass, folder)));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerSmeltery.scorchedGlassPane, 16)
                       .define('#', TinkerSmeltery.scorchedGlass)
                       .pattern("###")
                       .pattern("###")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedGlass))
                       .save(output, RecipeOutput.key(prefix(TinkerSmeltery.scorchedGlassPane, folder)));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerSmeltery.scorchedSoulGlassPane, 16)
                       .define('#', TinkerSmeltery.scorchedSoulGlass)
                       .pattern("###")
                       .pattern("###")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedSoulGlass))
                       .save(output, RecipeOutput.key(prefix(TinkerSmeltery.scorchedSoulGlassPane, folder)));

    // stairs, slabs, and fences
    this.slabStairsCrafting(output, TinkerSmeltery.scorchedBricks, folder, true);
    this.slabStairsCrafting(output, TinkerSmeltery.scorchedRoad, folder, true);
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerSmeltery.scorchedBricks.getFence(), 6)
                       .define('B', TinkerSmeltery.scorchedBricks)
                       .define('b', TinkerSmeltery.scorchedBrick)
                       .pattern("BbB")
                       .pattern("BbB")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBricks))
                       .save(output, RecipeOutput.key(prefix(id(TinkerSmeltery.scorchedBricks.getFence()), folder)));

    // tanks
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.scorchedTank.get(TankType.FUEL_TANK))
                       .define('#', TinkerSmeltery.scorchedBrick)
                       .define('B', Tags.Items.GEMS_QUARTZ)
                       .pattern("###")
                       .pattern("#B#")
                       .pattern("###")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(location(folder + "fuel_tank")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.scorchedTank.get(TankType.FUEL_GAUGE))
                       .define('#', TinkerSmeltery.scorchedBrick)
                       .define('B', Tags.Items.GEMS_QUARTZ)
                       .pattern("#B#")
                       .pattern("BBB")
                       .pattern("#B#")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(location(folder + "fuel_gauge")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.scorchedTank.get(TankType.INGOT_TANK))
                       .define('#', TinkerSmeltery.scorchedBrick)
                       .define('B', Tags.Items.GEMS_QUARTZ)
                       .pattern("#B#")
                       .pattern("#B#")
                       .pattern("#B#")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(location(folder + "ingot_tank")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.scorchedTank.get(TankType.INGOT_GAUGE))
                       .define('#', TinkerSmeltery.scorchedBrick)
                       .define('B', Tags.Items.GEMS_QUARTZ)
                       .pattern("B#B")
                       .pattern("#B#")
                       .pattern("B#B")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(location(folder + "ingot_gauge")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerSmeltery.scorchedLantern.get(), 3)
                       .define('C', Tags.Items.INGOTS_IRON)
                       .define('B', TinkerSmeltery.scorchedBrick)
                       .define('P', TinkerSmeltery.scorchedGlassPane)
                       .pattern(" C ")
                       .pattern("PPP")
                       .pattern("BBB")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(location(folder + "lantern")));

    // fluid transfer
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.scorchedFaucet.get(), 3)
                       .define('#', TinkerSmeltery.scorchedBrick)
                       .pattern("# #")
                       .pattern(" # ")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(location(folder + "faucet")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.scorchedChannel.get(), 5)
                       .define('#', TinkerSmeltery.scorchedBrick)
                       .pattern("# #")
                       .pattern("###")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(location(folder + "channel")));

    // casting
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerSmeltery.scorchedBasin.get())
      .define('#', TinkerSmeltery.scorchedBrick)
      .define('G', TinkerCommons.goldPlatform)
      .pattern("# #")
      .pattern("#G#")
      .pattern("###")
      .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
      .save(output, RecipeOutput.key(location(folder + "basin")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerSmeltery.scorchedTable.get())
      .define('#', TinkerSmeltery.scorchedBrick)
      .define('G', TinkerCommons.goldBars)
      .pattern("###")
      .pattern("#G#")
      .pattern("# #")
      .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
      .save(output, RecipeOutput.key(location(folder + "table")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.scorchedProxyTank.get())
      .define('#', TinkerSmeltery.scorchedBrick)
      .define('G', Tags.Items.GEMS_QUARTZ)
      .define('C', TinkerCommons.obsidianPane)
      .pattern("#G#")
      .pattern("CGC")
      .pattern("#G#")
      .unlockedBy("has_item", has(TinkerCommons.obsidianPane))
      .save(output, RecipeOutput.key(location(folder + "proxy_tank")));


    // peripherals
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.obsidianGauge, 4)
      .define('G', Tags.Items.GLASS_PANES_COLORLESS)
      .define('C', TinkerCommons.obsidianPane)
      .pattern(" C ")
      .pattern("CGC")
      .pattern(" C ")
      .unlockedBy("has_item", has(TinkerCommons.obsidianPane))
      .save(output, RecipeOutput.key(location(folder + "gauge")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.scorchedDrain)
                       .define('#', TinkerSmeltery.scorchedBrick)
                       .define('C', TinkerCommons.obsidianPane)
                       .pattern("# #")
                       .pattern("C C")
                       .pattern("# #")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(location(folder + "drain")));
    ShapedRetexturedRecipeBuilder.shaped(TinkerSmeltery.scorchedDrain)
      .category(RecipeCategory.REDSTONE)
      .define('#', TinkerTags.BlockItems.FOUNDRY_BRICKS.item())
      .define('C', TinkerCommons.obsidianPane)
      .pattern("C#C")
      .unlockedBy("has_item", has(TinkerTags.BlockItems.FOUNDRY_BRICKS.item()))
      .source('#')
      .save(output, location(folder + "drain_retextured"));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.scorchedChute)
      .define('#', TinkerSmeltery.scorchedBrick)
      .define('C', TinkerCommons.obsidianPane)
      .pattern("#C#")
      .pattern("   ")
      .pattern("#C#")
      .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
      .save(output, RecipeOutput.key(location(folder + "chute")));
    ShapedRetexturedRecipeBuilder.shaped(TinkerSmeltery.scorchedChute)
      .category(RecipeCategory.REDSTONE)
      .define('#', TinkerTags.BlockItems.FOUNDRY_BRICKS.item())
      .define('C', TinkerCommons.obsidianPane)
      .pattern("C")
      .pattern("#")
      .pattern("C")
      .unlockedBy("has_item", has(TinkerTags.BlockItems.FOUNDRY_BRICKS.item()))
      .source('#')
      .save(output, location(folder + "chute_retextured"));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.scorchedDuct)
      .define('#', TinkerSmeltery.scorchedBrick)
      .define('C', Tags.Items.INGOTS_GOLD)
      .pattern("# #")
      .pattern("C C")
      .pattern("# #")
      .unlockedBy("has_item", has(Tags.Items.INGOTS_GOLD))
      .save(output, RecipeOutput.key(location(folder + "duct")));
    ShapedRetexturedRecipeBuilder.shaped(TinkerSmeltery.scorchedDuct)
      .category(RecipeCategory.REDSTONE)
      .define('#', TinkerTags.BlockItems.FOUNDRY_BRICKS.item())
      .define('C', Tags.Items.INGOTS_GOLD)
      .pattern("C#C")
      .unlockedBy("has_item", has(TinkerTags.BlockItems.FOUNDRY_BRICKS.item()))
      .source('#')
      .save(output, location(folder + "duct_retextured"));

    // controllers
    Ingredient similarTanks = NoContainerIngredient.of(TinkerSmeltery.scorchedTank.get(TankType.INGOT_GAUGE), TinkerSmeltery.scorchedTank.get(TankType.FUEL_GAUGE));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerSmeltery.scorchedAlloyer)
                       .define('G', similarTanks)
                       .define('B', TinkerSmeltery.scorchedBrick)
                       .pattern("BGB")
                       .pattern("BBB")
                       .unlockedBy("has_item", has(TinkerSmeltery.scorchedBrick))
                       .save(output, RecipeOutput.key(location(folder + "alloyer")));
    // fluid cannon
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerSmeltery.scorchedFluidCannon)
      .define('R', Tags.Items.DUSTS_REDSTONE)
      .define('T', similarTanks)
      .define('C', TinkerMaterials.cobalt.getIngotTag())
      .pattern(" R ")
      .pattern("CTC")
      .pattern("CCC")
      .unlockedBy("has_item", has(TinkerMaterials.cobalt.getIngotTag()))
      .save(output, RecipeOutput.key(location(folder + "fluid_cannon")));

    // casting
    String castingFolder = "smeltery/casting/scorched/";
    ItemCastingRecipeBuilder.basinRecipe(TinkerSmeltery.scorchedStone)
                            .setFluidAndTime(TinkerFluids.scorchedStone, FluidValues.BRICK_BLOCK)
                            .save(output, location(castingFolder + "stone_from_scorched"));
    this.ingotCasting(output, TinkerFluids.scorchedStone, FluidValues.BRICK, TinkerSmeltery.scorchedBrick, castingFolder + "brick");
    ItemCastingRecipeBuilder.basinRecipe(TinkerSmeltery.scorchedGlass)
                            .setFluidAndTime(TinkerFluids.moltenQuartz, FluidValues.GEM)
                            .setCast(TinkerSmeltery.scorchedBricks, true)
                            .save(output, location(castingFolder + "glass"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerSmeltery.scorchedLamp)
      .setFluidAndTime(TinkerFluids.scorchedStone, FluidValues.BRICK_BLOCK)
      .setCast(Blocks.GLOWSTONE, true)
      .save(output, location(castingFolder + "lamp"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerSmeltery.scorchedSoulGlass)
                            .setFluidAndTime(TinkerFluids.scorchedStone, FluidValues.BRICK_BLOCK)
                            .setCast(TinkerCommons.soulGlass, true)
                            .save(output, location(castingFolder + "glass_soul"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerSmeltery.scorchedTintedGlass)
                            .setFluidAndTime(TinkerFluids.scorchedStone, FluidValues.BRICK_BLOCK)
                            .setCast(Tags.Items.GLASS_BLOCKS_TINTED, true)
                            .save(output, location(castingFolder + "glass_tinted"));
    // discount for casting panes
    ItemCastingRecipeBuilder.tableRecipe(TinkerSmeltery.scorchedGlassPane)
                            .setFluidAndTime(TinkerFluids.moltenQuartz, FluidValues.GEM_SHARD)
                            .setCast(TinkerSmeltery.scorchedBrick, true)
                            .save(output, location(castingFolder + "glass_pane"));
    ItemCastingRecipeBuilder.tableRecipe(TinkerSmeltery.scorchedSoulGlassPane)
                            .setFluidAndTime(TinkerFluids.scorchedStone, FluidValues.BRICK)
                            .setCast(TinkerCommons.soulGlassPane, true)
                            .save(output, location(castingFolder + "glass_pane_soul"));
    // craft scorched stone from magma and basalt
    // flint is almost a brick
    ItemCastingRecipeBuilder.tableRecipe(TinkerSmeltery.scorchedBrick)
                            .setFluidAndTime(TinkerFluids.magma, FluidValues.SLIMEBALL / 2)
                            .setCast(Items.FLINT, true)
                            .save(output, location(castingFolder + "brick_composite"));
    scorchedCasting(output, TinkerSmeltery.scorchedStone, Ingredient.of(Blocks.BASALT , Blocks.GRAVEL), castingFolder + "stone_from_magma");
    scorchedCasting(output, TinkerSmeltery.polishedScorchedStone, Ingredient.of(Blocks.POLISHED_BASALT), castingFolder + "polished_from_magma");
    // foundry controller
    ItemCastingRecipeBuilder.retexturedBasinRecipe(ItemOutput.fromItem(TinkerSmeltery.foundryController))
                            .setCast(TinkerTags.BlockItems.FOUNDRY_BRICKS.item(), true)
                            .setFluidAndTime(TinkerFluids.moltenObsidian, FluidValues.GLASS_BLOCK)
                            .save(output, prefix(TinkerSmeltery.foundryController, castingFolder));


    // melting
    String meltingFolder = "smeltery/melting/scorched/";

    // double efficiency when using smeltery for grout
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.netherGrout), TinkerFluids.scorchedStone, FluidValues.BRICK * 2, 1.5f)
                        .save(output, location(meltingFolder + "grout"));

    // scorched stone
    // stairs are here since the cheapest stair recipe is stone cutter, 1 to 1
    MeltingRecipeBuilder.melting(CompoundIngredient.of(Ingredients.of(TinkerTags.BlockItems.SCORCHED_BLOCKS.item()),
                                                       Ingredient.of(TinkerSmeltery.scorchedLadder, TinkerSmeltery.scorchedLamp,
                                                         TinkerSmeltery.scorchedBricks.getStairs(), TinkerSmeltery.scorchedRoad.getStairs())),
																 TinkerFluids.scorchedStone, FluidValues.BRICK_BLOCK, 2.0f)
                        .save(output, location(meltingFolder + "block"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedBricks.getSlab(), TinkerSmeltery.scorchedBricks.getSlab(), TinkerSmeltery.scorchedRoad.getSlab()),
																 TinkerFluids.scorchedStone, FluidValues.BRICK_BLOCK / 2, 1.5f)
                        .save(output, location(meltingFolder + "slab"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedBrick), TinkerFluids.scorchedStone, FluidValues.BRICK, 1.0f)
                        .save(output, location(meltingFolder + "brick"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedBricks.getFence()), TinkerFluids.scorchedStone, FluidValues.BRICK * 3, 1.0f)
                        .save(output, location(meltingFolder + "fence"));

    // melt down foundry components
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedFaucet, TinkerSmeltery.scorchedChannel), TinkerFluids.scorchedStone, FluidValues.BRICK, 1.5f)
                        .save(output, location(meltingFolder + "faucet"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedBasin), TinkerFluids.scorchedStone, FluidValues.BRICK * 7, 2.5f)
      .addByproduct(TinkerFluids.moltenGold.result(FluidValues.NUGGET * 10))
      .save(output, location(meltingFolder + "casting_basin"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedTable), TinkerFluids.scorchedStone, FluidValues.BRICK * 7, 2.5f)
      .addByproduct(TinkerFluids.moltenGold.result(FluidValues.NUGGET * 4))
      .save(output, location(meltingFolder + "casting_table"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedProxyTank), TinkerFluids.moltenObsidian, FluidValues.GLASS_PANE * 2, 2.5f)
      .addByproduct(TinkerFluids.scorchedStone.result(FluidValues.BRICK * 4))
      .addByproduct(TinkerFluids.moltenQuartz.result(FluidValues.GEM * 3))
      .save(output, location(meltingFolder + "proxy_tank"));

    // tanks
    MeltingRecipeBuilder.melting(NoContainerIngredient.of(TinkerSmeltery.scorchedTank.get(TankType.FUEL_TANK)), TinkerFluids.scorchedStone, FluidValues.BRICK * 8, 3f)
                        .addByproduct(TinkerFluids.moltenQuartz.result(FluidValues.GEM))
                        .save(output, location(meltingFolder + "fuel_tank"));
    MeltingRecipeBuilder.melting(NoContainerIngredient.of(TinkerSmeltery.scorchedTank.get(TankType.INGOT_TANK)), TinkerFluids.scorchedStone, FluidValues.BRICK * 6, 2.5f)
                        .addByproduct(TinkerFluids.moltenQuartz.result(FluidValues.GEM * 3))
                        .save(output, location(meltingFolder + "ingot_tank"));
    MeltingRecipeBuilder.melting(NoContainerIngredient.of(TinkerSmeltery.scorchedTank.get(TankType.FUEL_GAUGE), TinkerSmeltery.scorchedTank.get(TankType.INGOT_GAUGE)), TinkerFluids.scorchedStone, FluidValues.BRICK * 4, 2f)
                        .addByproduct(TinkerFluids.moltenQuartz.result(FluidValues.GEM * 5))
                        .save(output, location(meltingFolder + "gauge"));
    MeltingRecipeBuilder.melting(NoContainerIngredient.of(TinkerSmeltery.scorchedLantern), TinkerFluids.scorchedStone, FluidValues.BRICK * 2, 1.0f)
                        .addByproduct(TinkerFluids.moltenQuartz.result(FluidValues.GEM_SHARD))
                        .addByproduct(TinkerFluids.moltenIron.result(FluidValues.NUGGET * 3))
                        .save(output, location(meltingFolder + "lantern"));
    // glass
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedGlass), TinkerFluids.scorchedStone, FluidValues.BRICK * 4, 2f)
                        .addByproduct(TinkerFluids.moltenQuartz.result(FluidValues.GEM))
                        .save(output, location(meltingFolder + "glass"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedSoulGlass), TinkerFluids.scorchedStone, FluidValues.BRICK * 4, 2f)
                        .addByproduct(TinkerFluids.liquidSoul.result(FluidValues.GLASS_BLOCK))
                        .save(output, location(meltingFolder + "glass_soul"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedTintedGlass), TinkerFluids.scorchedStone, FluidValues.BRICK * 4, 2f)
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_BLOCK))
                        .addByproduct(TinkerFluids.moltenAmethyst.result(FluidValues.GEM * 2))
                        .save(output, location(meltingFolder + "glass_tinted"));
    // panes
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedGlassPane), TinkerFluids.scorchedStone, FluidValues.BRICK, 1.0f)
                        .addByproduct(TinkerFluids.moltenQuartz.result(FluidValues.GEM_SHARD))
                        .save(output, location(meltingFolder + "pane"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedSoulGlassPane), TinkerFluids.scorchedStone, FluidValues.BRICK, 1.0f)
                        .addByproduct(TinkerFluids.liquidSoul.result(FluidValues.GLASS_PANE))
                        .save(output, location(meltingFolder + "pane_soul"));
    // controllers
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedAlloyer), TinkerFluids.scorchedStone, FluidValues.BRICK * 9, 3.5f)
                        .addByproduct(TinkerFluids.moltenQuartz.result(FluidValues.GEM * 5))
                        .save(output, location(meltingFolder + "melter"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedFluidCannon), TinkerFluids.moltenCobalt, FluidValues.INGOT * 5, 3.5f)
                        .addByproduct(TinkerFluids.scorchedStone.result(FluidValues.BRICK * 4))
                        .addByproduct(TinkerFluids.moltenQuartz.result(FluidValues.GEM * 5))
                        .save(output, location(meltingFolder + "fluid_cannon"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.foundryController), TinkerFluids.moltenObsidian, FluidValues.GLASS_BLOCK, 3.5f)
                        .addByproduct(TinkerFluids.scorchedStone.result(FluidValues.BRICK * 4))
                        .save(output, location("smeltery/melting/obsidian/foundry_controller"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedDrain, TinkerSmeltery.scorchedChute), TinkerFluids.moltenObsidian, FluidValues.GLASS_PANE * 2, 2.5f)
                        .addByproduct(TinkerFluids.scorchedStone.result(FluidValues.BRICK * 4))
                        .save(output, location("smeltery/melting/obsidian/foundry_io"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.obsidianGauge), TinkerFluids.moltenObsidian, FluidValues.GLASS_PANE, 2.5f)
      .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_PANE / 5))
      .save(output, location("smeltery/melting/obsidian/gauge"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.scorchedDuct), TinkerFluids.moltenGold, FluidValues.INGOT * 2, 2.5f)
                        .addByproduct(TinkerFluids.scorchedStone.result(FluidValues.BRICK * 4))
                        .save(output, location("smeltery/melting/metal/cobalt/scorched_duct"));
  }

  private void addCastingRecipes(RecipeOutput output) {
    // Pure Fluid Recipes
    String folder = "smeltery/casting/";

    // container filling
    ContainerFillingRecipeBuilder.tableRecipe(Items.BUCKET, FluidType.BUCKET_VOLUME)
                                 .save(output, location(folder + "filling/bucket"));
    ContainerFillingRecipeBuilder.tableRecipe(TinkerSmeltery.copperCan, FluidValues.INGOT)
                                 .save(output, location(folder + "filling/copper_can"));
    // potion filling
    SizedFluidIngredient potionBottle = MantleFluids.potion.ingredient(FluidValues.BOTTLE);
    PotionCastingRecipeBuilder.tableRecipe(Items.POTION)
                              .setBottle(Items.GLASS_BOTTLE)
                              .setFluid(potionBottle)
                              .save(output, location(folder + "filling/bottle"));
    PotionCastingRecipeBuilder.tableRecipe(Items.SPLASH_POTION)
                              .setBottle(MantleTags.Items.SPLASH_BOTTLE)
                              .setFluid(potionBottle)
                              .save(output, location(folder + "filling/lingering_bottle"));
    PotionCastingRecipeBuilder.tableRecipe(Items.LINGERING_POTION)
                              .setBottle(MantleTags.Items.LINGERING_BOTTLE)
                              .setFluid(potionBottle)
                              .save(output, location(folder + "filling/splash_bottle"));
    PotionCastingRecipeBuilder.tableRecipe(Items.TIPPED_ARROW)
                              .setBottle(Items.ARROW)
                              .setFluid(MantleFluids.potion.ingredient(FluidValues.BOTTLE / 5))
                              .setCoolingTime(20)
                              .save(output, location(folder + "filling/tipped_arrow"));
    ItemCastingRecipeBuilder.tableRecipe(Items.ARROW)
      .setCast(PotionDisplayIngredient.of(Items.TIPPED_ARROW), true)
      .setFluid(Tags.Fluids.WATER, FluidValues.BOTTLE / 5)
      .setCoolingTime(1)
      .save(output, location(folder + "filling/tipped_arrow_clean"));
    // tank filling - seared
    ContainerFillingRecipeBuilder.basinRecipe(TinkerSmeltery.searedTank.get(TankType.INGOT_TANK), FluidValues.INGOT)
                                 .save(output, location(folder + "filling/seared_ingot_tank"));
    ContainerFillingRecipeBuilder.basinRecipe(TinkerSmeltery.searedTank.get(TankType.INGOT_GAUGE), FluidValues.INGOT)
                                 .save(output, location(folder + "filling/seared_ingot_gauge"));
    ContainerFillingRecipeBuilder.basinRecipe(TinkerSmeltery.searedTank.get(TankType.FUEL_TANK), FluidType.BUCKET_VOLUME / 4)
                                 .save(output, location(folder + "filling/seared_fuel_tank"));
    ContainerFillingRecipeBuilder.basinRecipe(TinkerSmeltery.searedTank.get(TankType.FUEL_GAUGE), FluidType.BUCKET_VOLUME / 4)
                                 .save(output, location(folder + "filling/seared_fuel_gauge"));
    ContainerFillingRecipeBuilder.tableRecipe(TinkerSmeltery.searedLantern, FluidValues.NUGGET)
                                 .save(output, location(folder + "filling/seared_lantern_pixel"));
    ContainerFillingRecipeBuilder.basinRecipe(TinkerSmeltery.searedLantern, FluidValues.LANTERN_CAPACITY)
                                 .save(output, location(folder + "filling/seared_lantern_full"));
    // tank filling - scorched
    ContainerFillingRecipeBuilder.basinRecipe(TinkerSmeltery.scorchedTank.get(TankType.INGOT_TANK), FluidValues.INGOT)
                                 .save(output, location(folder + "filling/scorched_ingot_tank"));
    ContainerFillingRecipeBuilder.basinRecipe(TinkerSmeltery.scorchedTank.get(TankType.INGOT_GAUGE), FluidValues.INGOT)
                                 .save(output, location(folder + "filling/scorched_ingot_gauge"));
    ContainerFillingRecipeBuilder.basinRecipe(TinkerSmeltery.scorchedTank.get(TankType.FUEL_TANK), FluidType.BUCKET_VOLUME / 4)
                                 .save(output, location(folder + "filling/scorched_fuel_tank"));
    ContainerFillingRecipeBuilder.basinRecipe(TinkerSmeltery.scorchedTank.get(TankType.FUEL_GAUGE), FluidType.BUCKET_VOLUME / 4)
                                 .save(output, location(folder + "filling/scorched_fuel_gauge"));
    ContainerFillingRecipeBuilder.tableRecipe(TinkerSmeltery.scorchedLantern, FluidValues.NUGGET)
                                 .save(output, location(folder + "filling/scorched_lantern_pixel"));
    ContainerFillingRecipeBuilder.basinRecipe(TinkerSmeltery.scorchedLantern, FluidValues.LANTERN_CAPACITY)
                                 .save(output, location(folder + "filling/scorched_lantern_full"));

    // Slime
    String slimeFolder = folder + "slime/";
    this.slimeCasting(output, TinkerFluids.earthSlime, SlimeType.EARTH, slimeFolder);
    this.slimeCasting(output, TinkerFluids.skySlime,   SlimeType.SKY,   slimeFolder);
    this.slimeCasting(output, TinkerFluids.enderSlime, SlimeType.ENDER, slimeFolder);
    this.slimeCasting(output, TinkerFluids.ichor,      SlimeType.ICHOR, slimeFolder);
    // magma cream
    ItemCastingRecipeBuilder.basinRecipe(Blocks.MAGMA_BLOCK)
                            .setFluidAndTime(TinkerFluids.magma, FluidValues.SLIME_CONGEALED)
                            .save(output, location(slimeFolder + "magma_block"));
    ItemCastingRecipeBuilder.tableRecipe(TinkerFluids.magmaBottle)
                            .setFluid(TinkerFluids.magma.getTag(), FluidValues.SLIMEBALL)
                            .setCoolingTime(1)
                            .setCast(Items.GLASS_BOTTLE, true)
                            .save(output, location(slimeFolder + "magma_bottle"));

    // glass
    ItemCastingRecipeBuilder.basinRecipe(TinkerCommons.clearGlass)
                            .setFluidAndTime(TinkerFluids.moltenGlass, FluidValues.GLASS_BLOCK)
                            .save(output, location(folder + "glass/block"));
    ItemCastingRecipeBuilder.tableRecipe(TinkerCommons.clearGlassPane)
                            .setFluidAndTime(TinkerFluids.moltenGlass, FluidValues.GLASS_PANE)
                            .save(output, location(folder + "glass/pane"));
    // soul glass
    ItemCastingRecipeBuilder.basinRecipe(TinkerCommons.soulGlass)
                            .setFluidAndTime(TinkerFluids.liquidSoul, FluidValues.GLASS_BLOCK)
                            .save(output, location(folder + "soul/glass"));
    ItemCastingRecipeBuilder.tableRecipe(TinkerCommons.soulGlassPane)
                            .setFluidAndTime(TinkerFluids.liquidSoul, FluidValues.GLASS_PANE)
                            .save(output, location(folder + "soul/pane"));

    // clay
    ItemCastingRecipeBuilder.basinRecipe(Blocks.TERRACOTTA)
                            .setFluidAndTime(TinkerFluids.moltenClay, FluidValues.SLIME_CONGEALED)
                            .save(output, location(folder + "clay/block"));
    this.ingotCasting(output, TinkerFluids.moltenClay, FluidValues.SLIMEBALL, Items.BRICK, folder + "clay/brick");
    this.tagCasting(output, TinkerFluids.moltenClay, FluidValues.SLIMEBALL, TinkerSmeltery.plateCast, "plates/brick", folder + "clay/plate", true);

    // amethyst
    ItemCastingRecipeBuilder.basinRecipe(TinkerCommons.clearTintedGlass)
                            .setCast(Tags.Items.GLASS_BLOCKS_COLORLESS, true)
                            .setFluidAndTime(TinkerFluids.moltenAmethyst, FluidValues.GEM * 2)
                            .save(output, location(folder + "amethyst/glass"));

    // diamond
    ItemCastingRecipeBuilder.tableDuplication()
                            .setCast(CompoundIngredient.of(Ingredient.of(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), trimTemplates()), false)
                            .setFluidAndTime(TinkerFluids.moltenDiamond, FluidValues.GEM * 5)
                            .save(output, location(folder + "diamond/smithing_template"));

    // ender pearls
    ItemCastingRecipeBuilder.tableRecipe(Items.ENDER_PEARL)
                            .setFluidAndTime(TinkerFluids.moltenEnder, FluidValues.SLIMEBALL)
                            .save(output, location(folder + "ender/pearl"));
    ItemCastingRecipeBuilder.tableRecipe(Items.ENDER_EYE)
                            .setFluidAndTime(TinkerFluids.moltenEnder, FluidValues.SLIMEBALL)
                            .setCast(Items.BLAZE_POWDER, true)
                            .save(output, location(folder + "ender/eye"));

    // obsidian
    ItemCastingRecipeBuilder.basinRecipe(Blocks.OBSIDIAN)
                            .setFluidAndTime(TinkerFluids.moltenObsidian, FluidValues.GLASS_BLOCK)
                            .save(output, location(folder + "obsidian/block"));
    ItemCastingRecipeBuilder.tableRecipe(TinkerCommons.obsidianPane)
                            .setFluidAndTime(TinkerFluids.moltenObsidian, FluidValues.GLASS_PANE)
                            .save(output, location(folder + "obsidian/pane"));
    // Molten objects with Bucket, Block, Ingot, and Nugget forms with standard values
    String metalFolder = folder + "metal/";
    this.ingotCasting(output, TinkerFluids.moltenDebris, Items.NETHERITE_SCRAP, metalFolder + "netherite/scrap");
    this.tagCasting(output, TinkerFluids.moltenDebris, FluidValues.NUGGET, TinkerSmeltery.nuggetCast, TinkerTags.Items.NUGGETS_NETHERITE_SCRAP.location().getPath(), metalFolder + "netherite/debris_nugget", false);
    // ancient is not castable, outside of repair kits
    this.castingWithCast(output, TinkerFluids.moltenDebris, FluidValues.INGOT * 2, TinkerSmeltery.repairKitCast, ItemOutput.fromStack(TinkerToolParts.repairKit.get().withMaterialForDisplay(MaterialIds.ancient)), metalFolder + "netherite/ancient_repair_kit");

    // water
    String waterFolder = folder + "water/";
    ItemCastingRecipeBuilder.basinRecipe(Blocks.MUD)
                            .setFluidAndTime(new FluidStack(Fluids.WATER, FluidValues.BOTTLE))
                            .setCast(new BlockTagIngredient(BlockTags.CONVERTIBLE_TO_MUD).toVanilla(), true)
                            .save(output, location(waterFolder + "mud"));
    ItemCastingRecipeBuilder.tableRecipe(ItemOutput.fromStack(PotionContents.createItemStack(Items.POTION, Potions.WATER)))
                            .setFluid(Tags.Fluids.WATER, FluidValues.BOTTLE * 2)
                            .setCoolingTime(1)
                            .setCast(Items.GLASS_BOTTLE, true)
                            .save(output, location(waterFolder + "bottle"));
    ItemCastingRecipeBuilder.tableRecipe(ItemOutput.fromStack(PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER)))
                            .setFluid(Tags.Fluids.WATER, FluidValues.BOTTLE * 2)
                            .setCoolingTime(1)
                            .setCast(MantleTags.Items.SPLASH_BOTTLE, true)
                            .save(output, location(waterFolder + "splash"));
    ItemCastingRecipeBuilder.tableRecipe(ItemOutput.fromStack(PotionContents.createItemStack(Items.LINGERING_POTION, Potions.WATER)))
                            .setFluid(Tags.Fluids.WATER, FluidValues.BOTTLE * 2)
                            .setCoolingTime(1)
                            .setCast(MantleTags.Items.LINGERING_BOTTLE, true)
                            .save(output, location(waterFolder + "lingering"));
    ItemCastingRecipeBuilder.basinRecipe(Blocks.WET_SPONGE)
      .setFluid(Fluids.WATER, FluidValues.BOTTLE)
      .setCoolingTime(1)
      .setCast(Blocks.SPONGE, true)
      .save(output, location(waterFolder + "wet_sponge"));

    // casting concrete
    BiConsumer<Block,Block> concreteCasting = (powder, block) ->
      ItemCastingRecipeBuilder.basinRecipe(block)
                              .setFluidAndTime(new FluidStack(Fluids.WATER, FluidType.BUCKET_VOLUME / 10))
                              .setCast(powder, true)
                              .save(output, prefix(id(block), waterFolder));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.WHITE),      Blocks.CONCRETE.pick(DyeColor.WHITE));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.ORANGE),     Blocks.CONCRETE.pick(DyeColor.ORANGE));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.MAGENTA),    Blocks.CONCRETE.pick(DyeColor.MAGENTA));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.LIGHT_BLUE), Blocks.CONCRETE.pick(DyeColor.LIGHT_BLUE));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.YELLOW),     Blocks.CONCRETE.pick(DyeColor.YELLOW));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.LIME),       Blocks.CONCRETE.pick(DyeColor.LIME));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.PINK),       Blocks.CONCRETE.pick(DyeColor.PINK));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.GRAY),       Blocks.CONCRETE.pick(DyeColor.GRAY));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.LIGHT_GRAY), Blocks.CONCRETE.pick(DyeColor.LIGHT_GRAY));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.CYAN),       Blocks.CONCRETE.pick(DyeColor.CYAN));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.PURPLE),     Blocks.CONCRETE.pick(DyeColor.PURPLE));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.BLUE),       Blocks.CONCRETE.pick(DyeColor.BLUE));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.BROWN),      Blocks.CONCRETE.pick(DyeColor.BROWN));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.GREEN),      Blocks.CONCRETE.pick(DyeColor.GREEN));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.RED),        Blocks.CONCRETE.pick(DyeColor.RED));
    concreteCasting.accept(Blocks.CONCRETE_POWDER.pick(DyeColor.BLACK),      Blocks.CONCRETE.pick(DyeColor.BLACK));

    // blazewood
    ItemCastingRecipeBuilder.basinRecipe(TinkerMaterials.blazewood)
                            .setFluidAndTime(TinkerFluids.blazingBlood, FluidType.BUCKET_VOLUME / 5)
                            .setCast(TinkerWorld.bloodshroom, true)
                            .save(output, prefix(TinkerMaterials.blazewood, folder));
    ItemCastingRecipeBuilder.basinRecipe(TinkerMaterials.blazewood.getSlab())
                            .setFluidAndTime(TinkerFluids.blazingBlood, FluidType.BUCKET_VOLUME / 10)
                            .setCast(TinkerWorld.bloodshroom.getSlab(), true)
                            .save(output, wrap(TinkerMaterials.blazewood, folder, "_slab"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerMaterials.blazewood.getStairs())
                            .setFluidAndTime(TinkerFluids.blazingBlood, FluidType.BUCKET_VOLUME / 5)
                            .setCast(TinkerWorld.bloodshroom.getStairs(), true)
                            .save(output, wrap(TinkerMaterials.blazewood, folder, "_stairs"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerMaterials.blazewood.getFence())
                            .setFluidAndTime(TinkerFluids.blazingBlood, FluidType.BUCKET_VOLUME / 5)
                            .setCast(TinkerWorld.bloodshroom.getFence(), true)
                            .save(output, wrap(TinkerMaterials.blazewood, folder, "_fence"));

    // cast molten blaze into blazing stuff
    castingWithCast(output, TinkerFluids.blazingBlood, FluidType.BUCKET_VOLUME / 10, TinkerSmeltery.rodCast, Items.BLAZE_ROD, folder + "blaze/rod");
    ItemCastingRecipeBuilder.tableRecipe(Items.MAGMA_CREAM)
                            .setFluidAndTime(TinkerFluids.blazingBlood, FluidType.BUCKET_VOLUME / 20)
                            .setCast(SlimeType.EARTH.getSlimeballTag(), true)
                            .save(output, location(folder + "blaze/cream"));
    ItemCastingRecipeBuilder.basinRecipe(Blocks.MAGMA_BLOCK)
                            .setFluidAndTime(TinkerFluids.blazingBlood, FluidType.BUCKET_VOLUME / 5)
                            .setCast(TinkerWorld.congealedSlime.get(SlimeType.EARTH), true)
                            .save(output, location(folder + "blaze/congealed"));
    ItemCastingRecipeBuilder.tableRecipe(TinkerMaterials.blazingBone)
                            .setFluidAndTime(TinkerFluids.blazingBlood, FluidType.BUCKET_VOLUME / 5)
                            .setCast(TinkerTags.Items.WITHER_BONES, true)
                            .save(output, location(folder + "blaze/bone"));
    // blazing blood burns the slag out of iron and leaves steel
    ItemCastingRecipeBuilder.tableRecipe(TinkerMaterials.steel.getIngot())
                            .setFluidAndTime(TinkerFluids.blazingBlood, FluidType.BUCKET_VOLUME / 10)
                            .setCast(Tags.Items.INGOTS_IRON, true)
                            .save(output, location(folder + "blaze/steel_ingot"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerMaterials.steel)
                            .setFluidAndTime(TinkerFluids.blazingBlood, FluidType.BUCKET_VOLUME * 9 / 10)
                            .setCast(Tags.Items.STORAGE_BLOCKS_IRON, true)
                            .save(output, location(folder + "blaze/steel_block"));

    // honey
    ItemCastingRecipeBuilder.tableRecipe(Items.HONEY_BOTTLE)
                            .setFluid(MantleFluids.honey.getTag(), FluidValues.BOTTLE)
                            .setCoolingTime(1)
                            .setCast(Items.GLASS_BOTTLE, true)
                            .save(output, location(folder + "honey/bottle"));
    ItemCastingRecipeBuilder.basinRecipe(Items.HONEY_BLOCK)
                            .setFluidAndTime(MantleFluids.honey, FluidValues.BOTTLE * 4)
                            .save(output, location(folder + "honey/block"));
    // soup
    ItemCastingRecipeBuilder.tableRecipe(Items.BEETROOT_SOUP)
                            .setFluid(MantleFluids.beetrootSoup.getTag(), FluidValues.BOWL)
                            .setCast(Items.BOWL, true)
                            .setCoolingTime(1)
                            .save(output, location(folder + "soup/beetroot"));
    ItemCastingRecipeBuilder.tableRecipe(Items.MUSHROOM_STEW)
                            .setFluid(MantleFluids.mushroomStew.getTag(), FluidValues.BOWL)
                            .setCast(Items.BOWL, true)
                            .setCoolingTime(1)
                            .save(output, location(folder + "soup/mushroom"));
    ItemCastingRecipeBuilder.tableRecipe(Items.RABBIT_STEW)
                            .setFluid(MantleFluids.rabbitStew.getTag(), FluidValues.BOWL)
                            .setCast(Items.BOWL, true)
                            .setCoolingTime(1)
                            .save(output, location(folder + "soup/rabbit"));
    ItemCastingRecipeBuilder.tableRecipe(TinkerFluids.meatSoupBowl)
                            .setFluid(TinkerFluids.meatSoup.getTag(), FluidValues.BOWL)
                            .setCast(Items.BOWL, true)
                            .setCoolingTime(1)
                            .save(output, location(folder + "soup/meat"));
    // venom
    ItemCastingRecipeBuilder.tableRecipe(TinkerFluids.venomBottle)
                            .setFluid(TinkerFluids.venom.getTag(), FluidValues.BOTTLE)
                            .setCoolingTime(1)
                            .setCast(Items.GLASS_BOTTLE, true)
                            .save(output, location(slimeFolder + "venom/bottle"));
    ItemCastingRecipeBuilder.tableRecipe(TinkerMaterials.venombone)
                            .setFluidAndTime(TinkerFluids.venom, FluidValues.SLIMEBALL)
                            .setCast(Tags.Items.BONES, true)
                            .save(output, location(slimeFolder + "venom/bone"));

    // cheese
    ItemCastingRecipeBuilder.tableRecipe(TinkerCommons.cheeseIngot)
                            .setFluid(Tags.Fluids.MILK, FluidValues.BOTTLE)
                            .setCast(TinkerSmeltery.ingotCast.getMultiUseTag(), false)
                            .setCoolingTime(20*60*2)
                            .save(output, location(folder + "cheese_ingot_gold_cast"));
    ItemCastingRecipeBuilder.tableRecipe(TinkerCommons.cheeseIngot)
                            .setFluid(Tags.Fluids.MILK, FluidValues.BOTTLE)
                            .setCast(TinkerSmeltery.ingotCast.getSingleUseTag(), true)
                            .setCoolingTime(20*60*2)
                            .save(output, location(folder + "cheese_ingot_sand_cast"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerCommons.cheeseBlock)
                            .setFluid(Tags.Fluids.MILK, FluidType.BUCKET_VOLUME)
                            .setCoolingTime(20*60*5)
                            .save(output, location(folder + "cheese_block"));
    ItemCastingRecipeBuilder.tableRecipe(Items.BONE)
      .setFluid(Tags.Fluids.MILK, FluidType.BUCKET_VOLUME / 5)
      .setCoolingTime(50)
      .setCast(TinkerTags.Items.WITHER_BONES, true)
      .save(output, location(folder + "bone_purifying"));


    String castFolder = "smeltery/casts/";
    this.castCreation(output, CompoundIngredient.of(
      // fake ingots are in the ingot tag, but you get the default "missing" ingot from that
      // so subtract it out and replace with the material version for nicer display
      DifferenceIngredient.of(Ingredients.of(Tags.Items.INGOTS), Ingredients.of(TinkerToolParts.fakeIngot)),
      MaterialIngredient.of(TinkerToolParts.fakeIngot)
    ), TinkerSmeltery.ingotCast, castFolder, "ingots");
    this.castCreation(output, Tags.Items.NUGGETS, TinkerSmeltery.nuggetCast, castFolder);
    this.castCreation(output, Tags.Items.GEMS, TinkerSmeltery.gemCast, castFolder);
    this.castCreation(output, Tags.Items.RODS, TinkerSmeltery.rodCast, castFolder);
    // other casts are added if needed
    this.castCreation(output.withConditions(tagCondition("plates")), getItemTag(COMMON, "plates"), TinkerSmeltery.plateCast, castFolder);
    this.castCreation(output.withConditions(tagCondition("gears")),  getItemTag(COMMON, "gears"),  TinkerSmeltery.gearCast,  castFolder);
    this.castCreation(output.withConditions(tagCondition("coins")),  getItemTag(COMMON, "coins"),  TinkerSmeltery.coinCast,  castFolder);
    this.castCreation(output.withConditions(tagCondition("wires")),  getItemTag(COMMON, "wires"),  TinkerSmeltery.wireCast,  castFolder);

    // misc casting - gold
    ItemCastingRecipeBuilder.tableRecipe(TinkerCommons.goldBars)
                            .setFluidAndTime(TinkerFluids.moltenGold, FluidValues.NUGGET * 3)
                            .save(output, location(metalFolder + "gold/bars"));
    ItemCastingRecipeBuilder.tableRecipe(Items.GOLDEN_APPLE)
                            .setFluidAndTime(TinkerFluids.moltenGold, FluidValues.INGOT * 8)
                            .setCast(Items.APPLE, true)
                            .save(output, location(metalFolder + "gold/apple"));
    ItemCastingRecipeBuilder.tableRecipe(Items.GLISTERING_MELON_SLICE)
                            .setFluidAndTime(TinkerFluids.moltenGold, FluidValues.NUGGET * 8)
                            .setCast(Items.MELON_SLICE, true)
                            .save(output, location(metalFolder + "gold/melon"));
    ItemCastingRecipeBuilder.tableRecipe(Items.GOLDEN_CARROT)
                            .setFluidAndTime(TinkerFluids.moltenGold, FluidValues.NUGGET * 8)
                            .setCast(Items.CARROT, true)
                            .save(output, location(metalFolder + "gold/carrot"));
    ItemCastingRecipeBuilder.tableRecipe(Items.CLOCK)
                            .setFluidAndTime(TinkerFluids.moltenGold, FluidValues.INGOT * 4)
                            .setCast(Items.REDSTONE, true)
                            .save(output, location(metalFolder + "gold/clock"));
    // misc casting - iron
    ItemCastingRecipeBuilder.tableRecipe(Blocks.IRON_BARS)  // cheaper by 6mb, not a duplication as the melting recipe was adjusted too (like panes)
                            .setFluidAndTime(TinkerFluids.moltenIron, FluidValues.NUGGET * 3)
                            .save(output, location(metalFolder + "iron/bars"));
    ItemCastingRecipeBuilder.tableRecipe(Items.LANTERN)
                            .setFluidAndTime(TinkerFluids.moltenIron, FluidValues.NUGGET * 8)
                            .setCast(Blocks.TORCH, true)
                            .save(output, location(metalFolder + "iron/lantern"));
    ItemCastingRecipeBuilder.tableRecipe(Items.SOUL_LANTERN)
                            .setFluidAndTime(TinkerFluids.moltenIron, FluidValues.NUGGET * 8)
                            .setCast(Blocks.SOUL_TORCH, true)
                            .save(output, location(metalFolder + "iron/soul_lantern"));
    ItemCastingRecipeBuilder.tableRecipe(Items.COMPASS)
                            .setFluidAndTime(TinkerFluids.moltenIron, FluidValues.INGOT * 4)
                            .setCast(Items.REDSTONE, true)
                            .save(output, location(metalFolder + "iron/compass"));
    // ender chest
    ItemCastingRecipeBuilder.basinRecipe(Blocks.ENDER_CHEST)
                            .setFluidAndTime(TinkerFluids.moltenObsidian, FluidValues.GLASS_BLOCK * 8)
                            .setCast(Items.ENDER_EYE, true)
                            .save(output, location(folder + "obsidian/chest"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerMaterials.nahuatl)
                            .setFluidAndTime(TinkerFluids.moltenObsidian, FluidValues.GLASS_PANE)
                            .setCast(ItemTags.PLANKS, true)
                            .save(output, location(folder + "obsidian/nahuatl"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerMaterials.nahuatl.getSlab())
                            .setFluidAndTime(TinkerFluids.moltenObsidian, FluidValues.GLASS_PANE / 2)
                            .setCast(ItemTags.WOODEN_SLABS, true)
                            .save(output, location(folder + "obsidian/nahuatl_slab"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerMaterials.nahuatl.getStairs())
                            .setFluidAndTime(TinkerFluids.moltenObsidian, FluidValues.GLASS_PANE)
                            .setCast(ItemTags.WOODEN_STAIRS, true)
                            .save(output, location(folder + "obsidian/nahuatl_stairs"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerMaterials.nahuatl.getFence())
                            .setFluidAndTime(TinkerFluids.moltenObsidian, FluidValues.GLASS_PANE)
                            .setCast(ItemTags.WOODEN_FENCES, true)
                            .save(output, location(folder + "obsidian/nahuatl_fence"));
    // overworld stones from quartz
    ItemCastingRecipeBuilder.basinRecipe(Blocks.ANDESITE)
                            .setFluidAndTime(TinkerFluids.moltenQuartz, FluidValues.GEM / 2)
                            .setCast(Tags.Items.COBBLESTONES, true)
                            .save(output, prefix(id(Blocks.ANDESITE), folder + "quartz/"));
    ItemCastingRecipeBuilder.basinRecipe(Blocks.DIORITE)
                            .setFluidAndTime(TinkerFluids.moltenQuartz, FluidValues.GEM / 2)
                            .setCast(Blocks.ANDESITE, true)
                            .save(output, prefix(id(Blocks.DIORITE), folder + "quartz/"));
    ItemCastingRecipeBuilder.basinRecipe(Blocks.GRANITE)
                            .setFluidAndTime(TinkerFluids.moltenQuartz, FluidValues.GEM)
                            .setCast(Blocks.DIORITE, true)
                            .save(output, prefix(id(Blocks.GRANITE), folder + "quartz/"));
  }

  private void addMeltingRecipes(RecipeOutput output) {
    String folder = "smeltery/melting/";

    // water from ice
    MeltingRecipeBuilder.melting(Ingredient.of(Items.ICE), Fluids.WATER, FluidType.BUCKET_VOLUME, 1.0f)
                        .save(output, location(folder + "water/ice"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.PACKED_ICE), Fluids.WATER, FluidType.BUCKET_VOLUME * 9, 3.0f)
                        .save(output, location(folder + "water/packed_ice"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.BLUE_ICE), Fluids.WATER, FluidType.BUCKET_VOLUME * 81, 9.0f)
                        .save(output, location(folder + "water/blue_ice"));
    // water from snow
    MeltingRecipeBuilder.melting(Ingredient.of(Items.SNOWBALL), Fluids.WATER, FluidType.BUCKET_VOLUME / 8, 0.5f)
                        .save(output, location(folder + "water/snowball"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.SNOW_BLOCK), Fluids.WATER, FluidType.BUCKET_VOLUME / 2, 0.75f)
                        .save(output, location(folder + "water/snow_block"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.SNOW), Fluids.WATER, FluidType.BUCKET_VOLUME / 8, 0.5f)
                        .save(output, location(folder + "water/snow_layer"));

    // ores
    String metalFolder = folder + "metal/";
    MeltingRecipeBuilder.melting(Ingredients.of(Tags.Items.ORES_NETHERITE_SCRAP), TinkerFluids.moltenDebris, FluidValues.INGOT, 2.0f)
                        .setOre(OreRateType.METAL)
                        .addByproduct(TinkerFluids.moltenNetherite.result(FluidValues.NUGGET * 3))
                        .save(output, location(metalFolder + "molten_debris/ore"));
    MeltingRecipeBuilder.melting(Ingredients.of(TinkerTags.Items.INGOTS_NETHERITE_SCRAP), TinkerFluids.moltenDebris, FluidValues.INGOT, 1.0f)
                        .save(output, location(metalFolder + "molten_debris/scrap"));
    MeltingRecipeBuilder.melting(Ingredients.of(TinkerTags.Items.NUGGETS_NETHERITE_SCRAP), TinkerFluids.moltenDebris, FluidValues.NUGGET, 1 / 3f)
                        .save(output, location(metalFolder + "molten_debris/debris_nugget"));
    
    // venom
    MeltingRecipeBuilder.melting(Ingredient.of(Items.SPIDER_EYE), TinkerFluids.venom, FluidValues.BOTTLE, 1.0f)
                        .save(output, location(folder + "venom/eye"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.FERMENTED_SPIDER_EYE), TinkerFluids.venom, FluidValues.BOTTLE * 2, 1.0f)
                        .save(output, location(folder + "venom/fermented_eye"));

    // glass
    MeltingRecipeBuilder.melting(Ingredients.of(ItemTags.SMELTS_TO_GLASS), TinkerFluids.moltenGlass, FluidValues.GLASS_BLOCK, 1.5f)
                        .save(output, location(folder + "glass/sand"));
    MeltingRecipeBuilder.melting(Ingredients.of(TinkerTags.BlockItems.GLASS_BLOCKS_SILICA.item()), TinkerFluids.moltenGlass, FluidValues.GLASS_BLOCK, 1.0f)
                        .save(output, location(folder + "glass/block"));
    MeltingRecipeBuilder.melting(Ingredients.of(TinkerTags.BlockItems.GLASS_PANES_SILICA.item()), TinkerFluids.moltenGlass, FluidValues.GLASS_PANE, 0.5f)
                        .save(output, location(folder + "glass/pane"));
    MeltingRecipeBuilder.melting(CompoundIngredient.of(Ingredients.of(Items.GLASS_BOTTLE), Ingredients.of(MantleTags.Items.SPLASH_BOTTLE), Ingredients.of(MantleTags.Items.LINGERING_BOTTLE)),
      TinkerFluids.moltenGlass, FluidValues.GLASS_BLOCK, 1.25f).save(output, location(folder + "glass/bottle"));
    // melt extra sand casts back
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.blankSandCast, TinkerSmeltery.blankRedSandCast),
                                 TinkerFluids.moltenGlass, FluidValues.GLASS_PANE, 0.75f)
                        .save(output, location(folder + "glass/sand_cast"));

    // liquid soul
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.SOUL_SAND, Blocks.SOUL_SOIL), TinkerFluids.liquidSoul, FluidValues.GLASS_BLOCK, 1.5f)
                        .save(output, location(folder + "soul/sand"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerCommons.soulGlass), TinkerFluids.liquidSoul, FluidValues.GLASS_BLOCK, 1.0f)
                        .save(output, location(folder + "soul/glass"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerCommons.soulGlassPane), TinkerFluids.liquidSoul, FluidValues.GLASS_PANE, 0.5f)
                        .save(output, location(folder + "soul/pane"));

    // clay
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.CLAY), TinkerFluids.moltenClay, FluidValues.BRICK_BLOCK, 1.0f)
                        .save(output, location(folder + "clay/block"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.CLAY_BALL), TinkerFluids.moltenClay, FluidValues.BRICK, 0.5f)
                        .save(output, location(folder + "clay/ball"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.FLOWER_POT), TinkerFluids.moltenClay, FluidValues.BRICK * 3, 2.0f)
                        .save(output, location(folder + "clay/pot"));
    tagMelting(output, TinkerFluids.moltenClay, FluidValues.BRICK, "plates/brick", 1.0f, folder + "clay/plate", true);
    // terracotta
    Ingredient terracottaBlock = Ingredient.of(
      Blocks.TERRACOTTA, Blocks.BRICKS, Blocks.BRICK_WALL, Blocks.BRICK_STAIRS,
      Blocks.DYED_TERRACOTTA.pick(DyeColor.WHITE), Blocks.DYED_TERRACOTTA.pick(DyeColor.ORANGE), Blocks.DYED_TERRACOTTA.pick(DyeColor.MAGENTA), Blocks.DYED_TERRACOTTA.pick(DyeColor.LIGHT_BLUE),
      Blocks.DYED_TERRACOTTA.pick(DyeColor.YELLOW), Blocks.DYED_TERRACOTTA.pick(DyeColor.LIME), Blocks.DYED_TERRACOTTA.pick(DyeColor.PINK), Blocks.DYED_TERRACOTTA.pick(DyeColor.GRAY),
      Blocks.DYED_TERRACOTTA.pick(DyeColor.LIGHT_GRAY), Blocks.DYED_TERRACOTTA.pick(DyeColor.CYAN), Blocks.DYED_TERRACOTTA.pick(DyeColor.PURPLE), Blocks.DYED_TERRACOTTA.pick(DyeColor.BLUE),
      Blocks.DYED_TERRACOTTA.pick(DyeColor.BROWN), Blocks.DYED_TERRACOTTA.pick(DyeColor.GREEN), Blocks.DYED_TERRACOTTA.pick(DyeColor.RED), Blocks.DYED_TERRACOTTA.pick(DyeColor.BLACK),
      Blocks.GLAZED_TERRACOTTA.pick(DyeColor.WHITE), Blocks.GLAZED_TERRACOTTA.pick(DyeColor.ORANGE), Blocks.GLAZED_TERRACOTTA.pick(DyeColor.MAGENTA), Blocks.GLAZED_TERRACOTTA.pick(DyeColor.LIGHT_BLUE),
      Blocks.GLAZED_TERRACOTTA.pick(DyeColor.YELLOW), Blocks.GLAZED_TERRACOTTA.pick(DyeColor.LIME), Blocks.GLAZED_TERRACOTTA.pick(DyeColor.PINK), Blocks.GLAZED_TERRACOTTA.pick(DyeColor.GRAY),
      Blocks.GLAZED_TERRACOTTA.pick(DyeColor.LIGHT_GRAY), Blocks.GLAZED_TERRACOTTA.pick(DyeColor.CYAN), Blocks.GLAZED_TERRACOTTA.pick(DyeColor.PURPLE), Blocks.GLAZED_TERRACOTTA.pick(DyeColor.BLUE),
      Blocks.GLAZED_TERRACOTTA.pick(DyeColor.BROWN), Blocks.GLAZED_TERRACOTTA.pick(DyeColor.GREEN), Blocks.GLAZED_TERRACOTTA.pick(DyeColor.RED), Blocks.GLAZED_TERRACOTTA.pick(DyeColor.BLACK), Blocks.DECORATED_POT);
    MeltingRecipeBuilder.melting(terracottaBlock, TinkerFluids.moltenClay, FluidValues.BRICK_BLOCK, 2.0f)
                        .save(output, location(folder + "clay/terracotta"));
    MeltingRecipeBuilder.melting(CompoundIngredient.of(Ingredients.of(Items.BRICK), Ingredients.of(ItemTags.DECORATED_POT_SHERDS)), TinkerFluids.moltenClay, FluidValues.BRICK, 1.0f)
                        .save(output, location(folder + "clay/brick"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.BRICK_SLAB),
                                 TinkerFluids.moltenClay, FluidValues.BRICK_BLOCK / 2, 1.5f)
                        .save(output, location(folder + "clay/brick_slab"));

    // slime
    String slimeFolder = folder + "slime/";
    slimeMelting(output, TinkerFluids.earthSlime, SlimeType.EARTH, slimeFolder);
    slimeMelting(output, TinkerFluids.skySlime,   SlimeType.SKY, slimeFolder);
    slimeMelting(output, TinkerFluids.enderSlime, SlimeType.ENDER, slimeFolder);
    // ichor is special, it requires a byproduct to melt
    String ichorFolder = slimeFolder + SlimeType.ICHOR.getSerializedName() + "/";
    MeltingRecipeBuilder.melting(Ingredients.of(SlimeType.ICHOR.getSlimeballTag()), TinkerFluids.blazingBlood, FluidValues.ICHOR_BLAZING_BLOOD, 1.0f)
                        .addByproduct(TinkerFluids.ichor.result(FluidValues.ICHOR_BYPRODUCT))
                        .save(output, location(ichorFolder + "ball"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.congealedSlime.get(SlimeType.ICHOR)), TinkerFluids.blazingBlood, FluidValues.ICHOR_BLAZING_BLOOD * 4, 2.0f)
                        .addByproduct(TinkerFluids.ichor.result(FluidValues.ICHOR_BYPRODUCT * 4))
                        .save(output, location(ichorFolder + "congealed"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.slime.get(SlimeType.ICHOR)), TinkerFluids.blazingBlood, FluidValues.ICHOR_BLAZING_BLOOD * 9, 3.0f)
                        .addByproduct(TinkerFluids.ichor.result(FluidValues.ICHOR_BYPRODUCT * 9))
                        .save(output, location(ichorFolder + "block"));
    // magma cream
    MeltingRecipeBuilder.melting(Ingredient.of(Items.MAGMA_CREAM), TinkerFluids.magma, FluidValues.SLIMEBALL, 1.0f)
                        .save(output, location(slimeFolder + "magma/ball"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.MAGMA_BLOCK), TinkerFluids.magma, FluidValues.SLIME_CONGEALED, 3.0f)
                        .save(output, location(slimeFolder + "magma/block"));

    // copper cans if empty
    MeltingRecipeBuilder.melting(NoContainerIngredient.of(TinkerSmeltery.copperCan), TinkerFluids.moltenCopper, FluidValues.INGOT, 1.0f)
                        .save(output, location(metalFolder + "copper/can"));
    // ender
    MeltingRecipeBuilder.melting(
      CompoundIngredient.of(Ingredients.of(Tags.Items.ENDER_PEARLS), Ingredients.of(Items.ENDER_EYE)),
      TinkerFluids.moltenEnder, FluidValues.SLIMEBALL, 1.0f)
                        .save(output, location(folder + "ender/pearl"));

    // obsidian
    MeltingRecipeBuilder.melting(Ingredients.of(Tags.Items.OBSIDIANS), TinkerFluids.moltenObsidian, FluidValues.GLASS_BLOCK, 2.0f)
                        .save(output, location(folder + "obsidian/block"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerCommons.obsidianPane), TinkerFluids.moltenObsidian, FluidValues.GLASS_PANE, 1.5f)
                        .save(output, location(folder + "obsidian/pane"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.ENDER_CHEST), TinkerFluids.moltenObsidian, FluidValues.GLASS_BLOCK * 8, 5.0f)
                        .addByproduct(TinkerFluids.moltenEnder.result(FluidValues.SLIMEBALL))
                        .save(output, location(folder + "obsidian/chest"));
    tagMelting(output, TinkerFluids.moltenObsidian, FluidValues.GLASS_PANE, "dusts/obsidian", 1.0f, folder + "obsidian/dust", true);

    // emerald
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerModifiers.emeraldReinforcement), TinkerFluids.moltenEmerald, FluidValues.GEM_SHARD)
                        .addByproduct(TinkerFluids.moltenObsidian.result(FluidValues.GLASS_PANE))
                        .save(output, location(metalFolder + "emerald/reinforcement"));

    // quartz
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.SMOOTH_QUARTZ, Blocks.QUARTZ_PILLAR, Blocks.QUARTZ_BRICKS, Blocks.CHISELED_QUARTZ_BLOCK, Blocks.QUARTZ_STAIRS, Blocks.SMOOTH_QUARTZ_STAIRS),
      TinkerFluids.moltenQuartz, FluidValues.SMALL_GEM_BLOCK, 2.0f)
                        .save(output, location(folder + "quartz/decorative_block"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.QUARTZ_SLAB, Blocks.SMOOTH_QUARTZ_SLAB), TinkerFluids.moltenQuartz, FluidValues.GEM * 2, 1.5f)
                        .save(output, location(folder + "quartz/slab"));

    // amethyst
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.AMETHYST_CLUSTER), TinkerFluids.moltenAmethyst, FluidValues.GEM * 4, 4.0f)
                        .addByproduct(TinkerFluids.moltenQuartz.result(FluidValues.GEM * 4))
                        .setOre(OreRateType.GEM)
                        .save(output, location(folder + "amethyst/cluster"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.SMALL_AMETHYST_BUD), TinkerFluids.moltenAmethyst, FluidValues.GEM, 1.0f)
                        .addByproduct(TinkerFluids.moltenQuartz.result(FluidValues.GEM))
                        .setOre(OreRateType.GEM)
                        .save(output, location(folder + "amethyst/bud_small"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.MEDIUM_AMETHYST_BUD), TinkerFluids.moltenAmethyst, FluidValues.GEM * 2, 2.0f)
                        .addByproduct(TinkerFluids.moltenQuartz.result(FluidValues.GEM * 2))
                        .setOre(OreRateType.GEM)
                        .save(output, location(folder + "amethyst/bud_medium"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.LARGE_AMETHYST_BUD), TinkerFluids.moltenAmethyst, FluidValues.GEM * 3, 3.0f)
                        .addByproduct(TinkerFluids.moltenQuartz.result(FluidValues.GEM * 3))
                        .setOre(OreRateType.GEM)
                        .save(output, location(folder + "amethyst/bud_large"));

    // iron melting - standard values
    MeltingRecipeBuilder.melting(Ingredient.of(Items.ACTIVATOR_RAIL, Items.DETECTOR_RAIL, Blocks.STONECUTTER, Blocks.PISTON, Blocks.STICKY_PISTON), TinkerFluids.moltenIron, FluidValues.INGOT)
                        .save(output, location(metalFolder + "iron/ingot_1"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.HEAVY_WEIGHTED_PRESSURE_PLATE, Items.IRON_DOOR, Blocks.SMITHING_TABLE), TinkerFluids.moltenIron, FluidValues.INGOT * 2)
                        .save(output, location(metalFolder + "iron/ingot_2"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.BUCKET), TinkerFluids.moltenIron, FluidValues.INGOT * 3)
                        .save(output, location(metalFolder + "iron/bucket"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.COMPASS, Blocks.IRON_TRAPDOOR), TinkerFluids.moltenIron, FluidValues.INGOT * 4)
                        .save(output, location(metalFolder + "iron/ingot_4"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.BLAST_FURNACE, Blocks.HOPPER, Items.MINECART), TinkerFluids.moltenIron, FluidValues.INGOT * 5)
                        .save(output, location(metalFolder + "iron/ingot_5"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.CAULDRON), TinkerFluids.moltenIron, FluidValues.INGOT * 7)
                        .save(output, location(metalFolder + "iron/cauldron"));
    // non-standard
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.IRON_CHAIN), TinkerFluids.moltenIron, FluidValues.INGOT + FluidValues.NUGGET * 2)
                        .save(output, location(metalFolder + "iron/chain"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.ANVIL, Blocks.CHIPPED_ANVIL, Blocks.DAMAGED_ANVIL), TinkerFluids.moltenIron, FluidValues.INGOT * 4 + FluidValues.METAL_BLOCK * 3)
                        .save(output, location(metalFolder + "iron/anvil"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.IRON_BARS, Blocks.RAIL), TinkerFluids.moltenIron, FluidValues.NUGGET * 3)
                        .save(output, location(metalFolder + "iron/nugget_3"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerCommons.ironPlatform), TinkerFluids.moltenIron, FluidValues.NUGGET * 10)
                        .save(output, location(metalFolder + "iron/platform"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.TRIPWIRE_HOOK), TinkerFluids.moltenIron, FluidValues.NUGGET * 4)
                        .save(output, location(metalFolder + "iron/tripwire"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.LANTERN, Blocks.SOUL_LANTERN), TinkerFluids.moltenIron, FluidValues.NUGGET * 8)
                        .save(output, location(metalFolder + "iron/lantern"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerModifiers.ironReinforcement), TinkerFluids.moltenIron, FluidValues.INGOT)
                        .save(output, location(metalFolder + "iron/reinforcement"));
    // tools
    MeltingRecipeBuilder.melting(Ingredient.of(Items.CROSSBOW), TinkerFluids.moltenIron, FluidValues.NUGGET * 13) // tripwire hook is 4 nuggets, ingot is 9 nuggets
                        .setDamagable(FluidValues.NUGGET)
                        .save(output, location(metalFolder + "iron/crossbow"));
    // unique melting
    MeltingRecipeBuilder.melting(Ingredient.of(Items.IRON_HORSE_ARMOR), TinkerFluids.moltenIron, FluidValues.INGOT * 7)
                        .save(output, location(metalFolder + "iron/horse_armor"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.IRON_NAUTILUS_ARMOR), TinkerFluids.moltenIron, FluidValues.INGOT * 7)
                        .save(output, location(metalFolder + "iron/nautilus_armor"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.GOLDEN_NAUTILUS_ARMOR), TinkerFluids.moltenGold, FluidValues.INGOT * 7)
                        .save(output, location(metalFolder + "gold/nautilus_armor"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.COPPER_HORSE_ARMOR, Items.COPPER_NAUTILUS_ARMOR), TinkerFluids.moltenCopper, FluidValues.INGOT * 7)
                        .save(output, location(metalFolder + "copper/mount_armor"));
    // a golem's statue is the block of copper it was built from
    MeltingRecipeBuilder.melting(Ingredient.of(Items.COPPER_GOLEM_STATUE.asList().stream()), TinkerFluids.moltenCopper, FluidValues.INGOT * 9)
                        .save(output, location(metalFolder + "copper/golem_statue"));
    // chainmail armor to steel
    // working off the assumption that some mods out there decided to craft chainmail for an ingots worth of material at minimum, possibly a bit more if they used chains (which is nonsensical)
    final int chainIron = FluidValues.NUGGET * 6;
    final int chainSteel = FluidValues.NUGGET * 3;
    MeltingRecipeBuilder.melting(Ingredient.of(Items.CHAINMAIL_HELMET), TinkerFluids.moltenIron, chainIron * 5)
                        .addByproduct(TinkerFluids.moltenSteel.result(chainSteel * 5))
                        .setDamagable(FluidValues.NUGGET, FluidValues.NUGGET)
                        .save(output, location(metalFolder + "iron/chain_helmet"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.CHAINMAIL_CHESTPLATE), TinkerFluids.moltenIron, chainIron * 8)
                        .addByproduct(TinkerFluids.moltenSteel.result(chainSteel * 8))
                        .setDamagable(FluidValues.NUGGET, FluidValues.NUGGET)
                        .save(output, location(metalFolder + "iron/chain_chestplate"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.CHAINMAIL_LEGGINGS), TinkerFluids.moltenIron, chainIron * 7)
                        .addByproduct(TinkerFluids.moltenSteel.result(chainSteel * 7))
                        .setDamagable(FluidValues.NUGGET, FluidValues.NUGGET)
                        .save(output, location(metalFolder + "iron/chain_leggings"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.CHAINMAIL_BOOTS), TinkerFluids.moltenIron, chainIron * 4)
                        .addByproduct(TinkerFluids.moltenSteel.result(chainSteel * 4))
                        .setDamagable(FluidValues.NUGGET, FluidValues.NUGGET)
                        .save(output, location(metalFolder + "iron/chain_boots"));



    // gold melting
    MeltingRecipeBuilder.melting(Ingredients.of(TinkerTags.Items.GOLD_CASTS), TinkerFluids.moltenGold, FluidValues.INGOT)
                        .save(output, location(metalFolder + "gold/cast"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.POWERED_RAIL), TinkerFluids.moltenGold, FluidValues.INGOT)
                        .save(output, location(metalFolder + "gold/powered_rail"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE), TinkerFluids.moltenGold, FluidValues.INGOT * 2)
                        .save(output, location(metalFolder + "gold/pressure_plate"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.CLOCK), TinkerFluids.moltenGold, FluidValues.INGOT * 4)
                        .save(output, location(metalFolder + "gold/clock"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.GOLDEN_APPLE), TinkerFluids.moltenGold, FluidValues.INGOT * 8)
                        .save(output, location(metalFolder + "gold/apple"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.GLISTERING_MELON_SLICE, Items.GOLDEN_CARROT), TinkerFluids.moltenGold, FluidValues.NUGGET * 8)
                        .save(output, location(metalFolder + "gold/produce"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerModifiers.goldReinforcement), TinkerFluids.moltenGold, FluidValues.INGOT)
                        .save(output, location(metalFolder + "gold/reinforcement"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerCommons.goldBars), TinkerFluids.moltenGold, FluidValues.NUGGET * 3)
                        .save(output, location(metalFolder + "gold/nugget_3"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerCommons.goldPlatform), TinkerFluids.moltenGold, FluidValues.NUGGET * 10)
                        .save(output, location(metalFolder + "gold/platform"));
    // unique melting
    MeltingRecipeBuilder.melting(Ingredient.of(Items.GOLDEN_HORSE_ARMOR), TinkerFluids.moltenGold, FluidValues.INGOT * 7)
                        .save(output, location(metalFolder + "gold/horse_armor"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.ENCHANTED_GOLDEN_APPLE), TinkerFluids.moltenGold, FluidValues.METAL_BLOCK * 8)
                        .save(output, location(metalFolder + "gold/enchanted_apple"));
    // we directly add the recipe for nether gold ore instead of doing a sparse gold ore as we want to change the byproduct
    // if you add a sparse non-nether gold ore and need it meltable, let us know and we can add support
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.NETHER_GOLD_ORE), TinkerFluids.moltenGold, FluidValues.INGOT)
                        .addByproduct(TinkerFluids.moltenCopper.result(FluidValues.INGOT))
                        .setOre(OreRateType.METAL)
                        .save(output, location(metalFolder + "gold/nether_gold_ore"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.GILDED_BLACKSTONE), TinkerFluids.moltenGold, FluidValues.NUGGET * 3) // bit below average, ore rate will bring you bit above average
                        .addByproduct(TinkerFluids.moltenCopper.result(FluidValues.INGOT))
                        .setOre(OreRateType.METAL)
                        .save(output, location(metalFolder + "gold/gilded_blackstone"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.BELL), TinkerFluids.moltenGold, FluidValues.INGOT * 4) // bit arbitrary, I am happy to change the value if someone has a better one
                        .save(output, location(metalFolder + "gold/bell"));


    // copper melting
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.COPPER_BLOCK.asList().stream().filter(block -> block != Blocks.COPPER_BLOCK.weathering().unaffected())),
                                 TinkerFluids.moltenCopper, FluidValues.METAL_BLOCK)
                        .save(output, location(metalFolder + "copper/decorative_block"));
    MeltingRecipeBuilder.melting(Ingredient.of(Stream.concat(Blocks.CUT_COPPER.asList().stream(), Blocks.CUT_COPPER_STAIRS.asList().stream())),
                                 TinkerFluids.moltenCopper, FluidValues.NUGGET * 20)
                        .save(output, location(metalFolder + "copper/cut_block"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.CUT_COPPER_SLAB.asList().stream()),
                                 TinkerFluids.moltenCopper, FluidValues.NUGGET * 10)
                        .save(output, location(metalFolder + "copper/cut_slab"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.LIGHTNING_ROD.asList().stream()), TinkerFluids.moltenCopper, FluidValues.INGOT * 3)
                        .save(output, location(metalFolder + "copper/lightning_rod"));
    MeltingRecipeBuilder.melting(Ingredients.of(TinkerTags.BlockItems.COPPER_PLATFORMS.item()), TinkerFluids.moltenCopper, FluidValues.NUGGET * 10)
                        .save(output, location(metalFolder + "copper/platform"));

    // amethyst melting
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.TINTED_GLASS, TinkerCommons.clearTintedGlass), TinkerFluids.moltenAmethyst, FluidValues.GEM * 2)
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_BLOCK / 2))
                        .save(output, location(folder + "amethyst/tinted_glass"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.SPYGLASS), TinkerFluids.moltenAmethyst, FluidValues.GEM)
                        .addByproduct(TinkerFluids.moltenCopper.result(FluidValues.INGOT * 2))
                        .save(output, location(folder + "amethyst/spyglass"));

    // diamond melting
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.JUKEBOX), TinkerFluids.moltenDiamond, FluidValues.GEM)
                        .save(output, location(folder + "diamond/jukebox"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.ENCHANTING_TABLE), TinkerFluids.moltenDiamond, FluidValues.GEM * 2)
                        .addByproduct(TinkerFluids.moltenObsidian.result(FluidValues.GLASS_BLOCK * 4))
                        .save(output, location(folder + "diamond/enchanting_table"));
    // not the full copy cost as we have a discount recipe
    MeltingRecipeBuilder.melting(CompoundIngredient.of(Ingredient.of(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), trimTemplates()), TinkerFluids.moltenDiamond, FluidValues.GEM * 5)
                        .save(output, location(folder + "diamond/smithing_template"));
    // unique melting
    MeltingRecipeBuilder.melting(Ingredient.of(Items.DIAMOND_HORSE_ARMOR), TinkerFluids.moltenDiamond, FluidValues.GEM * 7)
                        .save(output, location(folder + "diamond/horse_armor"));

    // netherite
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.LODESTONE), TinkerFluids.moltenNetherite, FluidValues.INGOT)
                        .save(output, location(metalFolder + "netherite/lodestone"));
    // armor
    int[] netheriteSizes = {FluidValues.NUGGET, FluidValues.GEM_SHARD};
    MeltingRecipeBuilder.melting(Ingredient.of(Items.NETHERITE_HELMET), TinkerFluids.moltenNetherite, FluidValues.INGOT)
                        .setDamagable(netheriteSizes)
                        .addByproduct(TinkerFluids.moltenDiamond.result(FluidValues.GEM * 5))
                        .save(output, location(metalFolder + "netherite/helmet"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.NETHERITE_CHESTPLATE), TinkerFluids.moltenNetherite, FluidValues.INGOT)
                        .setDamagable(netheriteSizes)
                        .addByproduct(TinkerFluids.moltenDiamond.result(FluidValues.GEM * 8))
                        .save(output, location(metalFolder + "netherite/chestplate"));
    // leggings use tag for the sake of paxels from mekanism
    MeltingRecipeBuilder.melting(Ingredients.of(getItemTag(TConstruct.MOD_ID, "melting/netherite/tools_costing_" + 7)), TinkerFluids.moltenNetherite, FluidValues.INGOT)
                        .setDamagable(netheriteSizes)
                        .addByproduct(TinkerFluids.moltenDiamond.result(FluidValues.GEM * 7))
                        .save(output, location(metalFolder + "netherite/leggings"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.NETHERITE_BOOTS), TinkerFluids.moltenNetherite, FluidValues.INGOT)
                        .setDamagable(netheriteSizes)
                        .addByproduct(TinkerFluids.moltenDiamond.result(FluidValues.GEM * 4))
                        .save(output, location(metalFolder + "netherite/boots"));
    // tools
    // axes uses tag for tools complement sickle
    MeltingRecipeBuilder.melting(Ingredients.of(getItemTag(TConstruct.MOD_ID, "melting/netherite/tools_costing_" + 3)), TinkerFluids.moltenNetherite, FluidValues.INGOT)
                        .setDamagable(netheriteSizes)
                        .addByproduct(TinkerFluids.moltenDiamond.result(FluidValues.GEM * 3))
                        .save(output, location(metalFolder + "netherite/axes"));
    // tools costing 2 only has vanilla sword and hoe, but its easier to use the tag then not for other metals so we use it here
    MeltingRecipeBuilder.melting(Ingredients.of(getItemTag(TConstruct.MOD_ID, "melting/netherite/tools_costing_" + 2)), TinkerFluids.moltenNetherite, FluidValues.INGOT)
                        .setDamagable(netheriteSizes)
                        .addByproduct(TinkerFluids.moltenDiamond.result(FluidValues.GEM * 2))
                        .save(output, location(metalFolder + "netherite/sword"));
    // shovels use tags for tools complement knife
    MeltingRecipeBuilder.melting(Ingredients.of(getItemTag(TConstruct.MOD_ID, "melting/netherite/tools_costing_" + 1)), TinkerFluids.moltenNetherite, FluidValues.INGOT)
                        .setDamagable(netheriteSizes)
                        .addByproduct(TinkerFluids.moltenDiamond.result(FluidValues.GEM))
                        .save(output, location(metalFolder + "netherite/shovel"));
    // tools complement compat - excavators and hammers
    Function<String,Ingredient> toolsComplement = name -> Ingredient.of(FakeRegistryEntry.item(Identifier.fromNamespaceAndPath(ModIds.TOOLS_COMPLEMENT, name)));
    MeltingRecipeBuilder.melting(toolsComplement.apply("netherite_excavator"), TinkerFluids.moltenNetherite, FluidValues.INGOT)
                        .setDamagable(netheriteSizes)
                        .addByproduct(TinkerFluids.moltenDiamond.result(FluidValues.GEM * 11))
                        .save(output.withConditions(new ItemExistsCondition(ModIds.TOOLS_COMPLEMENT, "netherite_excavator")), location(metalFolder + "netherite/excavator"));
    MeltingRecipeBuilder.melting(toolsComplement.apply("netherite_hammer"), TinkerFluids.moltenNetherite, FluidValues.INGOT)
                        .setDamagable(netheriteSizes)
                        .addByproduct(TinkerFluids.moltenDiamond.result(FluidValues.GEM * 13))
                        .save(output.withConditions(new ItemExistsCondition(ModIds.TOOLS_COMPLEMENT, "netherite_hammer")), location(metalFolder + "netherite/hammer"));

    // quartz
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.OBSERVER, Blocks.COMPARATOR), TinkerFluids.moltenQuartz, FluidValues.GEM)
                        .save(output, location(folder + "quartz/gem_1"));
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.DAYLIGHT_DETECTOR), TinkerFluids.moltenQuartz, FluidValues.GEM * 3)
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_BLOCK * 3))
                        .save(output, location(folder + "quartz/daylight_detector"));

    // obsidian, if you are crazy i guess
    MeltingRecipeBuilder.melting(Ingredient.of(Blocks.BEACON), TinkerFluids.moltenObsidian, FluidValues.GLASS_BLOCK * 3)
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_BLOCK * 5))
                        .save(output, location(folder + "obsidian/beacon"));

    // knightmetal recycling
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerSmeltery.endFluidCannon), TinkerFluids.moltenKnightmetal, FluidValues.INGOT * 5, 2.5f)
      .save(output, location(folder + "metal/knightmetal/fluid_cannon"));

    // ender
    MeltingRecipeBuilder.melting(Ingredient.of(Items.END_CRYSTAL), TinkerFluids.moltenEnder, FluidValues.SLIMEBALL)
                        .addByproduct(TinkerFluids.moltenGlass.result(FluidValues.GLASS_BLOCK * 7))
                        .save(output, location(folder + "ender/end_crystal"));
    // it may be silky, but its still rose gold
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerModifiers.silkyCloth), TinkerFluids.moltenRoseGold, FluidValues.INGOT)
                        .save(output, location(metalFolder + "rose_gold/silky_cloth"));

    // durability reinforcements
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerModifiers.slimesteelReinforcement), TinkerFluids.moltenSlimesteel, FluidValues.NUGGET * 3)
                        .addByproduct(TinkerFluids.moltenObsidian.result(FluidValues.GLASS_PANE))
                        .save(output, location(metalFolder + "slimesteel/reinforcement"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerModifiers.obsidianReinforcement), TinkerFluids.moltenObsidian, FluidValues.GLASS_BLOCK)
                        .save(output, location(metalFolder + "obsidian/reinforcement"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerModifiers.cobaltReinforcement), TinkerFluids.moltenCobalt, FluidValues.INGOT)
                        .save(output, location(metalFolder + "cobalt/reinforcement"));

    MeltingRecipeBuilder.melting(Ingredient.of(TinkerCommons.cobaltPlatform), TinkerFluids.moltenCobalt, FluidValues.NUGGET * 10)
                        .save(output, location(metalFolder + "cobalt/platform"));

    // geode stuff
    crystalMelting(output, TinkerWorld.earthGeode, TinkerFluids.earthSlime, slimeFolder + "earth/");
    crystalMelting(output, TinkerWorld.skyGeode,   TinkerFluids.skySlime,   slimeFolder + "sky/");
    crystalMelting(output, TinkerWorld.enderGeode, TinkerFluids.enderSlime, slimeFolder + "ender/");
    // ichor is again special, melting via byproduct
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.ichorGeode), TinkerFluids.blazingBlood, FluidValues.ICHOR_BLAZING_BLOOD, 1.0f)
                        .addByproduct(TinkerFluids.ichor.result(FluidValues.ICHOR_BYPRODUCT))
                        .save(output, location(slimeFolder + "ichor/crystal"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.ichorGeode.getBlock()), TinkerFluids.blazingBlood, FluidValues.ICHOR_BLAZING_BLOOD * 4, 2.0f)
                        .addByproduct(TinkerFluids.ichor.result(FluidValues.ICHOR_BYPRODUCT * 4))
                        .save(output, location(slimeFolder + "ichor/crystal_block"));
    for (BudSize bud : BudSize.values()) {
      int size = bud.getSize();
      MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.ichorGeode.getBud(bud)), TinkerFluids.blazingBlood, FluidValues.ICHOR_BLAZING_BLOOD * size, (size + 1) / 2f)
                          .addByproduct(TinkerFluids.ichor.result(FluidValues.ICHOR_BYPRODUCT * size))
                          .setOre(OreRateType.GEM)
                          .save(output, location(slimeFolder + "ichor/bud_" + bud.getName()));
    }
    // clusters
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.steelCluster), TinkerFluids.moltenSteel, FluidValues.NUGGET * 4, 5/2f)
      .save(output, location(folder + "metal/steel/cluster"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.cobaltCluster), TinkerFluids.moltenCobalt, FluidValues.NUGGET * 4, 5/2f)
      .save(output, location(folder + "metal/cobalt/cluster"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.knightmetalCluster), TinkerFluids.moltenKnightmetal, FluidValues.NUGGET * 4, 5/2f)
      .save(output, location(folder + "metal/knightmetal/cluster"));

    // recycle saplings
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.slimeSapling.get(FoliageType.EARTH)), TinkerFluids.earthSlime, FluidValues.SLIMEBALL)
                        .save(output, location(slimeFolder + "earth/sapling"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.slimeSapling.get(FoliageType.SKY)), TinkerFluids.skySlime, FluidValues.SLIMEBALL)
                        .save(output, location(slimeFolder + "sky/sapling"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.slimeSapling.get(FoliageType.ENDER)), TinkerFluids.enderSlime, FluidValues.SLIMEBALL)
                        .save(output, location(slimeFolder + "ender/sapling"));

    // honey
    MeltingRecipeBuilder.melting(Ingredient.of(Items.HONEY_BLOCK), MantleFluids.honey, FluidValues.BOTTLE * 4)
                        .save(output, location(slimeFolder + "honey_block"));
    // soup
    MeltingRecipeBuilder.melting(Ingredient.of(Items.BEETROOT), MantleFluids.beetrootSoup, FluidValues.BOTTLE / 5, 1)
                        .save(output, location(slimeFolder + "beetroot_soup"));
    MeltingRecipeBuilder.melting(Ingredients.of(Tags.Items.MUSHROOMS), MantleFluids.mushroomStew, FluidValues.BOTTLE / 2, 1)
                        .save(output, location(slimeFolder + "mushroom_stew"));

    // fuels
    MeltingFuelBuilder.solid(800)
                      .save(output, location(folder + "fuel/solid"));
    MeltingFuelBuilder.fuel(new FluidStack(Fluids.LAVA, 50), 100)
                      .save(output, location(folder + "fuel/lava"));
    MeltingFuelBuilder.fuel(new FluidStack(TinkerFluids.blazingBlood.get(), 50), 150)
                      .save(output, location(folder + "fuel/blaze"));
  }


  private void addAlloyRecipes(RecipeOutput output) {
    String folder = "smeltery/alloys/";

    // alloy recipes are in terms of ingots

    // tier 3

    // slimesteel: 1 iron + 1 skyslime + 1 seared brick = 2
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenSlimesteel, FluidValues.INGOT * 2)
                      .addInput(TinkerFluids.moltenIron.ingredient(FluidValues.INGOT))
                      .addInput(TinkerFluids.skySlime.ingredient(FluidValues.SLIMEBALL))
                      .addInput(TinkerFluids.searedStone.ingredient(FluidValues.BRICK))
                      .save(output, prefix(TinkerFluids.moltenSlimesteel, folder));

    // amethyst bronze: 1 copper + 1 amethyst = 1
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenAmethystBronze, FluidValues.INGOT)
                      .addInput(TinkerFluids.moltenCopper.ingredient(FluidValues.INGOT))
                      .addInput(TinkerFluids.moltenAmethyst.ingredient(FluidValues.GEM))
                      .save(output, prefix(TinkerFluids.moltenAmethystBronze, folder));

    // rose gold: 1 copper + 1 gold = 2
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenRoseGold, FluidValues.INGOT * 2)
                      .addInput(TinkerFluids.moltenCopper.ingredient(FluidValues.INGOT))
                      .addInput(TinkerFluids.moltenGold.ingredient(FluidValues.INGOT))
                      .save(output, prefix(TinkerFluids.moltenRoseGold, folder));
    // pig iron: 1 iron + 2 blood + 1 honey = 2
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenPigIron, FluidValues.INGOT * 2)
                      .addInput(TinkerFluids.moltenIron.ingredient(FluidValues.INGOT))
                      .addInput(TinkerFluids.meatSoup.ingredient(FluidValues.SLIMEBALL * 2))
                      .addInput(MantleFluids.honey.ingredient(FluidValues.BOTTLE))
                      .save(output, prefix(TinkerFluids.moltenPigIron, folder));
    // alumite: 1 iron + 2 clay + 1 obsidian pane = 2; the clay stands in for the aluminum nobody mines here
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenAlumite, FluidValues.INGOT * 2)
                      .addInput(TinkerFluids.moltenIron.ingredient(FluidValues.INGOT))
                      .addInput(TinkerFluids.moltenClay.ingredient(FluidValues.BRICK * 2))
                      .addInput(TinkerFluids.moltenObsidian.ingredient(FluidValues.GLASS_PANE))
                      .save(output, prefix(TinkerFluids.moltenAlumite, folder));
    // obsidian: 1 lava = 1 obsidian, but require some water is present
    // water being a catalyst makes this friendlier in the nether as we just need 1 bottle instead of collecting a bunch
    // note this is not a progression break, as the same tier lets you make other alloys like amethyst bronze
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenObsidian, FluidValues.GLASS_BLOCK / 10)
                      .addCatalyst(SizedFluidIngredient.of(Fluids.WATER, FluidValues.BOTTLE))
                      .addInput(Fluids.LAVA, FluidType.BUCKET_VOLUME / 10)
                      .save(output, prefix(TinkerFluids.moltenObsidian, folder));

    // tier 4

    // cinderslime: 1 gold + 1 ichor + 1 scorched stone = 2
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenCinderslime, FluidValues.INGOT * 2)
                      .addInput(TinkerFluids.moltenGold.ingredient(FluidValues.INGOT))
                      .addInput(TinkerFluids.ichor.ingredient(FluidValues.SLIMEBALL))
                      .addInput(TinkerFluids.scorchedStone.ingredient(FluidValues.BRICK))
                      .save(output, prefix(TinkerFluids.moltenCinderslime, folder));

    // queens slime: 1 cobalt + 1 gold + 1 magma cream = 2
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenQueensSlime, FluidValues.INGOT * 2)
                      .addInput(TinkerFluids.moltenCobalt.ingredient(FluidValues.INGOT))
                      .addInput(TinkerFluids.moltenGold.ingredient(FluidValues.INGOT))
                      .addInput(TinkerFluids.magma.ingredient(FluidValues.SLIMEBALL))
                      .save(output, prefix(TinkerFluids.moltenQueensSlime, folder));

    // manyullyn: 3 cobalt + 1 debris = 3
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenManyullyn, FluidValues.INGOT * 4)
                      .addInput(TinkerFluids.moltenCobalt.ingredient(FluidValues.INGOT * 3))
                      .addInput(TinkerFluids.moltenDebris.ingredient(FluidValues.INGOT))
                      .save(output, prefix(TinkerFluids.moltenManyullyn, folder));

    // heptazion: 2 copper + 1 cobalt + 1 quartz = 2
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenHepatizon, FluidValues.INGOT * 2)
                      .addInput(TinkerFluids.moltenCopper.ingredient(FluidValues.INGOT * 2))
                      .addInput(TinkerFluids.moltenCobalt.ingredient(FluidValues.INGOT))
                      .addInput(TinkerFluids.moltenQuartz.ingredient(FluidValues.GEM))
                      .save(output, prefix(TinkerFluids.moltenHepatizon, folder));

    // cheaper netherite: 4 debris + 2 gold = 1
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenNetherite, FluidValues.NUGGET)
      .addInput(TinkerFluids.moltenDebris.ingredient(FluidValues.NUGGET * 4))
      .addInput(TinkerFluids.moltenGold.ingredient(FluidValues.NUGGET * 2))
      .save(output.withConditions(ConfigEnabledCondition.CHEAPER_NETHERITE_ALLOY), wrap(TinkerFluids.moltenNetherite, folder, "_cheaper"));
    // vanilla netherite: 4 debris + 4 gold = 1 (why is this so dense vanilla?)
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenNetherite, FluidValues.NUGGET)
      .addInput(TinkerFluids.moltenDebris.ingredient(FluidValues.NUGGET * 4))
      .addInput(TinkerFluids.moltenGold.ingredient(FluidValues.NUGGET * 4))
      .save(output.withConditions(not(ConfigEnabledCondition.CHEAPER_NETHERITE_ALLOY)), wrap(TinkerFluids.moltenNetherite, folder, "_vanilla"));

    // knightslime: 1 cobalt + 1 enderslime + 1 obsidian = 2
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenKnightslime, FluidValues.INGOT * 2)
      .addInput(TinkerFluids.moltenCobalt.ingredient(FluidValues.INGOT))
      .addInput(TinkerFluids.enderSlime.ingredient(FluidValues.SLIMEBALL))
      .addInput(TinkerFluids.moltenObsidian.ingredient(FluidValues.BRICK))
      .save(output, prefix(TinkerFluids.moltenKnightslime, folder));


    // tier 3 compat
    RecipeOutput wrapped;

    // bronze
    wrapped = output.withConditions(tagCondition("ingots/tin"), or(ConfigEnabledCondition.ALLOW_INGOTLESS_ALLOYS, tagCondition("ingots/bronze")));
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenBronze, FluidValues.INGOT * 4)
                      .addInput(TinkerFluids.moltenCopper.ingredient(FluidValues.INGOT * 3))
                      .addInput(TinkerFluids.moltenTin.ingredient(FluidValues.INGOT))
                      .save(wrapped, prefix(TinkerFluids.moltenBronze, folder));

    // brass
    wrapped = output.withConditions(tagCondition("ingots/zinc"), or(ConfigEnabledCondition.ALLOW_INGOTLESS_ALLOYS, tagCondition("ingots/brass")));
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenBrass, FluidValues.INGOT * 2)
                      .addInput(TinkerFluids.moltenCopper.ingredient(FluidValues.INGOT))
                      .addInput(TinkerFluids.moltenZinc.ingredient(FluidValues.INGOT))
                      .save(wrapped, prefix(TinkerFluids.moltenBrass, folder));

    // electrum
    wrapped = output.withConditions(tagCondition("ingots/silver"), or(ConfigEnabledCondition.ALLOW_INGOTLESS_ALLOYS, tagCondition("ingots/electrum")));
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenElectrum, FluidValues.INGOT * 2)
                      .addInput(TinkerFluids.moltenGold.ingredient(FluidValues.INGOT))
                      .addInput(TinkerFluids.moltenSilver.ingredient(FluidValues.INGOT))
                      .save(wrapped, prefix(TinkerFluids.moltenElectrum, folder));

    // invar
    wrapped = output.withConditions(tagCondition("ingots/nickel"), or(ConfigEnabledCondition.ALLOW_INGOTLESS_ALLOYS, tagCondition("ingots/invar")));
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenInvar, FluidValues.INGOT * 3)
                      .addInput(TinkerFluids.moltenIron.ingredient(FluidValues.INGOT * 2))
                      .addInput(TinkerFluids.moltenNickel.ingredient(FluidValues.INGOT))
                      .save(wrapped, prefix(TinkerFluids.moltenInvar, folder));

    // constantan
    wrapped = output.withConditions(tagCondition("ingots/nickel"), or(ConfigEnabledCondition.ALLOW_INGOTLESS_ALLOYS, tagCondition("ingots/constantan")));
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenConstantan, FluidValues.INGOT * 2)
                      .addInput(TinkerFluids.moltenCopper.ingredient(FluidValues.INGOT))
                      .addInput(TinkerFluids.moltenNickel.ingredient(FluidValues.INGOT))
                      .save(wrapped, prefix(TinkerFluids.moltenConstantan, folder));

    // pewter
    ICondition lead = tagCondition("ingots/lead");
    ICondition tin = tagCondition("ingots/tin");
    ICondition pewter = or(ConfigEnabledCondition.ALLOW_INGOTLESS_ALLOYS, tagCondition("ingots/pewter"));
    // if we have both tin and lead, do the combined recipe. Ratio is from Metalborn/Allomancy
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenPewter, FluidValues.INGOT * 4)
      .addInput(TinkerFluids.moltenTin.ingredient(FluidValues.INGOT * 3))
      .addInput(TinkerFluids.moltenLead.ingredient(FluidValues.INGOT))
      .save(output.withConditions(lead, tin, pewter), wrap(TinkerFluids.moltenPewter, folder, "_from_tin_lead"));
    // otherwise, substitute iron for the missing part
    // metalborn does pewter without lead - ratio from Metalborn
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenPewter, FluidValues.INGOT * 4)
      .addInput(TinkerFluids.moltenTin.ingredient(FluidValues.INGOT * 3))
      .addInput(TinkerFluids.moltenIron.ingredient(FluidValues.INGOT))
      .save(output.withConditions(not(lead), tin, pewter), wrap(TinkerFluids.moltenPewter, folder, "_from_tin_iron"));
    // Edilon does pewter without tin, ratio from Edilon
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenPewter, FluidValues.INGOT * 2)
      .addInput(TinkerFluids.moltenIron.ingredient(FluidValues.INGOT))
      .addInput(TinkerFluids.moltenLead.ingredient(FluidValues.INGOT))
      .save(output.withConditions(lead, not(tin), pewter), wrap(TinkerFluids.moltenPewter, folder, "_from_iron_lead"));

    // thermal alloys
    Function<String,ICondition> fluidTagLoaded = name -> new TagFilledCondition<>(Registries.FLUID, commonResource(name));
    Function<String,TagKey<Fluid>> fluidTag = name -> TagKey.create(Registries.FLUID, commonResource(name));
    // enderium
    wrapped = output.withConditions(tagCondition("ingots/enderium"), tagCondition("ingots/lead"));
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenEnderium, FluidValues.INGOT * 2)
                      .addInput(TinkerFluids.moltenLead.ingredient(FluidValues.INGOT * 3))
                      .addInput(TinkerFluids.moltenDiamond.ingredient(FluidValues.GEM))
                      .addInput(TinkerFluids.moltenEnder.ingredient(FluidValues.SLIMEBALL * 2))
                      .save(wrapped, prefix(TinkerFluids.moltenEnderium, folder));
    // lumium
    wrapped = output.withConditions(tagCondition("ingots/lumium"), tagCondition("ingots/tin"), tagCondition("ingots/silver"), fluidTagLoaded.apply("glowstone"));
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenLumium, FluidValues.INGOT * 4)
                      .addInput(TinkerFluids.moltenTin.ingredient(FluidValues.INGOT * 3))
                      .addInput(TinkerFluids.moltenSilver.ingredient(FluidValues.INGOT))
                      .addInput(SizedFluidIngredient.of(fluidTag.apply("glowstone"), FluidValues.SLIMEBALL * 2))
                      .save(wrapped, prefix(TinkerFluids.moltenLumium, folder));
    // signalum
    wrapped = output.withConditions(tagCondition("ingots/signalum"), tagCondition("ingots/copper"), tagCondition("ingots/silver"), fluidTagLoaded.apply("redstone"));
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenSignalum, FluidValues.INGOT * 4)
                      .addInput(TinkerFluids.moltenCopper.ingredient(FluidValues.INGOT * 3))
                      .addInput(TinkerFluids.moltenSilver.ingredient(FluidValues.INGOT))
                      .addInput(SizedFluidIngredient.of(fluidTag.apply("redstone"), 400))
                      .save(wrapped, prefix(TinkerFluids.moltenSignalum, folder));

    // refined obsidian, note glowstone is done as a composite
    wrapped = output.withConditions(tagCondition("ingots/refined_obsidian"), tagCondition("ingots/osmium"));
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenRefinedObsidian, FluidValues.INGOT)
                      .addInput(TinkerFluids.moltenObsidian.ingredient(FluidValues.GLASS_PANE))
                      .addInput(TinkerFluids.moltenDiamond.ingredient(FluidValues.GEM))
                      .addInput(TinkerFluids.moltenOsmium.ingredient(FluidValues.INGOT))
                      .save(wrapped, prefix(TinkerFluids.moltenRefinedObsidian, folder));

    // nicrosil
    ICondition chromium = tagCondition("ingots/chromium");
    ICondition nickel = tagCondition("ingots/nickel");
    ICondition nicrosil = or(ConfigEnabledCondition.ALLOW_INGOTLESS_ALLOYS, tagCondition("ingots/nicrosil"));
    // if we have both chromium and nickel, can do the proper recipe
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenNicrosil, FluidValues.INGOT * 4)
      .addInput(TinkerFluids.moltenNickel.ingredient(FluidValues.INGOT * 2))
      .addInput(TinkerFluids.moltenChromium.ingredient(FluidValues.INGOT))
      .addInput(TinkerFluids.moltenQuartz.ingredient(FluidValues.GEM))
      .save(output.withConditions(nickel, chromium, nicrosil), wrap(TinkerFluids.moltenNicrosil, folder, "_from_nickel_chromium"));
    // if chromium is missing, sub in emerald (trace chromium) per metalborn
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenNicrosil, FluidValues.INGOT * 4)
      .addInput(TinkerFluids.moltenNickel.ingredient(FluidValues.INGOT * 2))
      .addInput(TinkerFluids.moltenEmerald.ingredient(FluidValues.GEM))
      .addInput(TinkerFluids.moltenQuartz.ingredient(FluidValues.GEM))
      .save(output.withConditions(nickel, not(chromium), nicrosil), wrap(TinkerFluids.moltenNicrosil, folder, "_from_nickel_emerald"));
    // nickel missing? use more chromium and sub in a bit of iron per allomancy
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenNicrosil, FluidValues.INGOT * 4)
      .addInput(TinkerFluids.moltenChromium.ingredient(FluidValues.INGOT * 2))
      .addInput(TinkerFluids.moltenIron.ingredient(FluidValues.INGOT))
      .addInput(TinkerFluids.moltenQuartz.ingredient(FluidValues.GEM))
      .save(output.withConditions(not(nickel), chromium, nicrosil), wrap(TinkerFluids.moltenNicrosil, folder, "_from_iron_chromium"));
    // no nickel or chromium? just use tin and emerald per metalborn
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenNicrosil, FluidValues.INGOT * 4)
      .addInput(TinkerFluids.moltenTin.ingredient(FluidValues.INGOT * 2))
      .addInput(TinkerFluids.moltenEmerald.ingredient(FluidValues.GEM))
      .addInput(TinkerFluids.moltenQuartz.ingredient(FluidValues.GEM))
      .save(output.withConditions(not(nickel), not(chromium), tagCondition("ingots/tin"), nicrosil), wrap(TinkerFluids.moltenNicrosil, folder, "_from_tin_emerald"));

    // duralumin
    wrapped = output.withConditions(tagCondition("ingots/duralumin"), tagCondition("ingots/aluminum"));
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenDuralumin, FluidValues.INGOT * 4)
      .addInput(TinkerFluids.moltenAluminum.ingredient(FluidValues.INGOT * 3))
      .addInput(TinkerFluids.moltenCopper.ingredient(FluidValues.INGOT))
      .save(wrapped, prefix(TinkerFluids.moltenDuralumin, folder));

    // bendalloy
    wrapped = output.withConditions(tagCondition("ingots/bendalloy"), tagCondition("ingots/tin"), tagCondition("ingots/lead"), tagCondition("ingots/cadmium"));
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenBendalloy, FluidValues.INGOT * 4)
      .addInput(TinkerFluids.moltenTin.ingredient(FluidValues.INGOT * 2))
      .addInput(TinkerFluids.moltenLead.ingredient(FluidValues.INGOT))
      .addInput(TinkerFluids.moltenCadmium.ingredient(FluidValues.INGOT))
      .save(wrapped, prefix(TinkerFluids.moltenBendalloy, folder));
  }

  private void addEntityMeltingRecipes(RecipeOutput output) {
    String folder = "smeltery/entity_melting/";
    String headFolder = "smeltery/entity_melting/heads/";

    // meat soup just comes from edible creatures
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.MELTABLE_FARM_ANIMALS), TinkerFluids.meatSoup.result(FluidValues.BOWL / 5)).save(output, location(folder + "meat_soup"));

    // zombies give iron, they drop it sometimes
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.MELTABLE_ZOMBIE), TinkerFluids.moltenIron.result(FluidValues.NUGGET), 4)
                              .save(output, location(folder + "zombie"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.ZOMBIE_HEAD, TinkerWorld.heads.get(TinkerHeadType.HUSK)), TinkerFluids.moltenIron, FluidValues.INGOT)
                        .save(output, location(headFolder + "zombie"));
    // drowned drop copper instead
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.MELTABLE_DROWNED), TinkerFluids.moltenCopper.result(FluidValues.NUGGET), 4)
                              .save(output, location(folder + "drowned"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.heads.get(TinkerHeadType.DROWNED)), TinkerFluids.moltenCopper, FluidValues.INGOT)
                        .save(output, location(headFolder + "drowned"));
    // and piglins gold
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.PIGLINS), TinkerFluids.moltenGold.result(FluidValues.NUGGET), 4)
                              .save(output, location(folder + "piglin"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.PIGLIN_HEAD, TinkerWorld.heads.get(TinkerHeadType.PIGLIN_BRUTE), TinkerWorld.heads.get(TinkerHeadType.ZOMBIFIED_PIGLIN)), TinkerFluids.moltenGold, FluidValues.INGOT)
                        .save(output, location(headFolder + "piglin"));

    // melt spiders into venom
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.SPIDERS), TinkerFluids.venom.result(FluidValues.BOTTLE / 10), 2)
                              .save(output, location(folder + "spider"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.heads.get(TinkerHeadType.SPIDER), TinkerWorld.heads.get(TinkerHeadType.CAVE_SPIDER)), TinkerFluids.venom, FluidValues.SLIMEBALL * 2)
                        .save(output, location(headFolder + "spider"));

    // creepers are based on explosives, tnt is explosive, tnt is made from sand, sand melts into glass. therefore, creepers melt into glass
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.CREEPERS), TinkerFluids.moltenGlass.result(FluidValues.GLASS_BLOCK / 20), 2)
                              .save(output, location(folder + "creeper"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.CREEPER_HEAD), TinkerFluids.moltenGlass, FluidType.BUCKET_VOLUME / 4)
                        .save(output, location(headFolder + "creeper"));

    // ghasts melt into potions, because ghast tears or something, idk
    // axolotls like regen too, you monster!
    EntityMeltingRecipeBuilder.melting(entityTags(TinkerTags.EntityTypes.GHASTS, TinkerTags.EntityTypes.AXOLOTLS), PotionFluidType.potionResult(Potions.REGENERATION, FluidValues.BOTTLE / 5), 2)
                              .save(output, location(folder + "regeneration"));
    // likewise, phantoms give slow falling
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.PHANTOMS), PotionFluidType.potionResult(Potions.SLOW_FALLING, FluidValues.BOTTLE / 5), 4)
                              .save(output, location(folder + "phantom"));
    // its not quite levitation, but close enough
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.SHULKERS), PotionFluidType.potionResult(TinkerEffects.levitationPotion.getHolder(PotionType.NORMAL), FluidValues.BOTTLE / 5), 3)
                              .save(output, location(folder + "shulker"));
    // frogs leap too
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.FROGS), PotionFluidType.potionResult(Potions.LEAPING, FluidValues.BOTTLE / 5), 2)
                              .save(output, location(folder + "frog"));
    // just making brewing recipes now
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(EntityTypes.SQUID, EntityTypes.PUFFERFISH), PotionFluidType.potionResult(Potions.WATER_BREATHING, FluidValues.BOTTLE / 5), 2)
                              .save(output, location(folder + "water_breathing"));
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(EntityTypes.BAT, EntityTypes.GLOW_SQUID), PotionFluidType.potionResult(Potions.NIGHT_VISION, FluidValues.BOTTLE / 5), 2)
                              .save(output, location(folder + "night_vision"));
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.TURTLES), PotionFluidType.potionResult(Potions.TURTLE_MASTER, FluidValues.BOTTLE / 10), 3)
                              .save(output, location(folder + "turtle"));
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(EntityTypes.DOLPHIN, EntityTypes.FOX, EntityTypes.HORSE, EntityTypes.DONKEY, EntityTypes.MULE, EntityTypes.LLAMA, EntityTypes.TRADER_LLAMA, EntityTypes.OCELOT),
                                       PotionFluidType.potionResult(Potions.SWIFTNESS, FluidValues.BOTTLE / 5), 2)
                              .save(output, location(folder + "swiftness"));
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.STRIDERS), PotionFluidType.potionResult(Potions.FIRE_RESISTANCE, FluidValues.BOTTLE / 5), 4)
                              .save(output, location(folder + "strider"));
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(EntityTypes.POLAR_BEAR, EntityTypes.PANDA, EntityTypes.RAVAGER, EntityTypes.ZOGLIN), PotionFluidType.potionResult(Potions.STRENGTH, FluidValues.BOTTLE / 5), 4)
                              .save(output, location(folder + "strength"));

    // melt skeletons to get the milk out
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.MELTABLE_SKELETON), TinkerFluids.milk.result(FluidType.BUCKET_VOLUME / 10))
                              .save(output, location(folder + "skeletons"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.SKELETON_SKULL, Items.WITHER_SKELETON_SKULL, TinkerWorld.heads.get(TinkerHeadType.STRAY)), TinkerFluids.milk, FluidType.BUCKET_VOLUME / 4)
                        .save(output, location(headFolder + "skeleton"));

    // slimes melt into slime, shocker
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.MELTABLE_SLIME), TinkerFluids.earthSlime.result(FluidValues.SLIMEBALL / 10))
                              .save(output, location(folder + "slime"));
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerWorld.skySlimeEntity.get()), TinkerFluids.skySlime.result(FluidValues.SLIMEBALL / 10))
                              .save(output, prefix(TinkerWorld.skySlimeEntity, folder));
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerWorld.enderSlimeEntity.get()), TinkerFluids.enderSlime.result(FluidValues.SLIMEBALL / 10))
                              .save(output, prefix(TinkerWorld.enderSlimeEntity, folder));
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerWorld.terracubeEntity.get()), TinkerFluids.moltenClay.result(FluidValues.SLIMEBALL / 10))
                              .save(output, prefix(TinkerWorld.terracubeEntity, folder));
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.MELTABLE_MAGMA), TinkerFluids.magma.result(FluidValues.SLIMEBALL / 10))
                              .save(output, location(folder + "magma_cube"));
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.BEES), MantleFluids.honey.result(FluidValues.BOTTLE / 10))
                              .save(output, location(folder + "bee"));

    // iron golems can be healed using an iron ingot 25 health
    // 4 * 9 gives 36, which is larger
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(EntityTypes.IRON_GOLEM), TinkerFluids.moltenIron.result(FluidValues.NUGGET), 4)
                              .save(output, location(folder + "iron_golem"));
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(EntityTypes.SNOW_GOLEM), new FluidStack(Fluids.WATER, FluidType.BUCKET_VOLUME / 10))
                              .save(output, location(folder + "snow_golem"));

    // "melt" blazes to get fuel
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.BLAZES), TinkerFluids.blazingBlood.result(FluidType.BUCKET_VOLUME / 50), 2)
                              .save(output, location(folder + "blaze"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.heads.get(TinkerHeadType.BLAZE)), TinkerFluids.blazingBlood.result(FluidType.BUCKET_VOLUME / 10), 1000, IMeltingRecipe.calcTime(1500, 1.0f))
                        .save(output, location(headFolder + "blaze"));

    // guardians are rock, seared stone is rock, don't think about it too hard
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.GUARDIANS), TinkerFluids.searedStone.result(FluidValues.BRICK / 5), 4)
                              .save(output, location(folder + "guardian"));
    // silverfish also seem like rock, sorta?
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.SILVERFISH), TinkerFluids.searedStone.result(FluidValues.BRICK / 5), 2)
                              .save(output, location(folder + "silverfish"));

    // villagers melt into emerald, but they die quite quick
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.VILLAGERS), TinkerFluids.moltenEmerald.result(FluidValues.GEM_SHARD), 5)
                              .save(output, location(folder + "villager"));
    // illagers are more resistant, they resist the villager culture afterall
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.ILLAGERS), TinkerFluids.moltenEmerald.result(FluidValues.GEM_SHARD), 2)
                              .save(output, location(folder + "illager"));

    // melt ender for the molten ender
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(TinkerTags.EntityTypes.MELTABLE_ENDER),
                                       TinkerFluids.moltenEnder.result(FluidValues.SLIMEBALL / 10), 2)
                              .save(output, location(folder + "ender"));
    MeltingRecipeBuilder.melting(Ingredient.of(TinkerWorld.heads.get(TinkerHeadType.ENDERMAN)), TinkerFluids.moltenEnder, FluidValues.SLIMEBALL * 2)
                        .save(output, location(headFolder + "enderman"));
    MeltingRecipeBuilder.melting(Ingredient.of(Items.DRAGON_HEAD), TinkerFluids.moltenEnder, FluidValues.SLIMEBALL * 4)
                        .save(output, location(headFolder + "ender_dragon"));

    // if you can get him to stay, wither is a source of free liquid soul
    EntityMeltingRecipeBuilder.melting(EntityIngredient.of(EntityTypes.WITHER), TinkerFluids.liquidSoul.result(FluidValues.GLASS_BLOCK / 20), 2)
                              .save(output, location(folder + "wither"));
  }

  @Override
  public SmelteryRecipeBuilder fluid(RecipeOutput output, String name, FluidObject<?> fluid) {
    return ISmelteryRecipeHelper.super.fluid(output, name, fluid).castingFolder("smeltery/casting").meltingFolder("smeltery/melting");
  }

  /** Creates a metal from a tag */
  public SmelteryRecipeBuilder metal(RecipeOutput output, String name, TagKey<Fluid> fluid) {
    return SmelteryRecipeBuilder.fluid(output, location(name), fluid).castingFolder("smeltery/casting/metal").meltingFolder("smeltery/melting/metal");
  }

  /** Creates a smeltery builder for a metal fluid */
  public SmelteryRecipeBuilder metal(RecipeOutput consumer, FluidObject<?> fluid) {
    return molten(consumer, fluid).castingFolder("smeltery/casting/metal").meltingFolder("smeltery/melting/metal");
  }

  /** Handles tag based melting and casting recipes using the builder */
  private void addTagRecipes(RecipeOutput output) {
    // tools complement support - they want us to use the cost 1 tag for shovels, and an excavator and hammer
    ToolItemMelting EXCAVATOR = new ToolItemMelting(11, ModIds.TOOLS_COMPLEMENT, "excavator");
    ToolItemMelting HAMMER = new ToolItemMelting(13, ModIds.TOOLS_COMPLEMENT, "hammer");
    CommonRecipe[] TOOLS_COMPLEMENT = { SHOVEL_PLUS, SWORD, AXES, EXCAVATOR, HAMMER };
    // mekanism support - they want us to use the cost 7 tag for leggings, and a shield
    ToolItemMelting MEKANISM_SHIELD = new ToolItemMelting(6, "mekanism", "shield");
    CommonRecipe[] MEKANISM_ARMOR = {HELMET, CHESTPLATE, LEGGINGS_PLUS, BOOTS, MEKANISM_SHIELD};
    CommonRecipe FLAKES = new MetalMelting(1/3f, "allomancy", "flakes");

    // metal ores
    // copper has the brush for cost 1, so always keep that one around
    metal(output, TinkerFluids.moltenCopper).ore(Byproduct.SMALL_GOLD   ).metal().dust().plate().gear().coin().sheetmetal().geore().oreberry().wire().common(SWORD, AXES, EXCAVATOR, HAMMER, FLAKES)
      .minecraftArmorMelting(5, "copper", "helmet").minecraftArmorMelting(8, "copper", "chestplate").minecraftArmorMelting(7, "copper", "leggings").minecraftArmorMelting(4, "copper", "boots").toolCostMelting(1, "shovel", false);
    // iron has both railcraft spikemaul and tools complement excavator at cost 11
    metal(output, TinkerFluids.moltenIron  ).ore(Byproduct.STEEL        ).metal().dust().plate().gear().coin().sheetmetal().geore().oreberry().minecraftTools().toolCostMelting(11, "tools_costing_11").common(HAMMER, FLAKES).rod();
    metal(output, TinkerFluids.moltenCobalt).ore(Byproduct.SMALL_DIAMOND).metal().dust()
      .melting(1/9f, "raw_nugget", 1/2f, false);
    metal(output, TinkerFluids.moltenArdite).ore(Byproduct.SMALL_GOLD).metal();
    metal(output, TinkerFluids.moltenSteel ).metal().dust().plate().gear().coin().sheetmetal().common(SHOVEL_PLUS, SWORD, AXES, MEKANISM_SHIELD, FLAKES).common(ARMOR_PLUS).wire().rod().optional().rawOre(Byproduct.IRON)
      .toolItemMelting(11, "railcraft", "spike_maul")
      .melting(1/9f, "raw_nugget", 1/2f, false);
    // gold ore does non-standard byproduct handling, as it wants sparse gold ore to have a different byproduct, hence moving byproducts so we don't have ores for the metal call
    metal(output, TinkerFluids.moltenGold).metal().ore(Byproduct.COBALT).dust().plate().gear().coin().sheetmetal().geore().oreberry().minecraftTools("golden", true).common(EXCAVATOR, HAMMER, FLAKES).rawOre().singularOre(2).denseOre(6);
    // gem ores
    // diamond has both railcraft spikemaul and tools complement excavator at cost 11
    molten(output, TinkerFluids.moltenDiamond).ore(Byproduct.DEBRIS ).largeGem().dust().gear().geore().minecraftTools("diamond", true).toolCostMelting(11, "tools_costing_11").common(HAMMER);
    molten(output, TinkerFluids.moltenEmerald).ore(Byproduct.DIAMOND).largeGem().dust().gear().geore();
    molten(output, TinkerFluids.moltenQuartz ).ore(Byproduct.IRON   ).smallGem().dust().gear().geore();
    molten(output, TinkerFluids.moltenAmethyst).smallGem();

    // standard alloys
    metal(output, TinkerFluids.moltenNetherite).metal().dust().plate().gear().coin(); // handles tools elsewhere due to byproducts
    // tier 3
    metal(output, TinkerFluids.moltenSlimesteel    ).metal();
    metal(output, TinkerFluids.moltenAmethystBronze).metal().dust();
    metal(output, TinkerFluids.moltenRoseGold      ).metal().dust().plate().coin().gear();
    metal(output, TinkerFluids.moltenPigIron       ).metal();
    metal(output, TinkerFluids.moltenAlumite       ).metal();
    // tier 4
    metal(output, TinkerFluids.moltenManyullyn  ).metal();
    metal(output, TinkerFluids.moltenHepatizon  ).metal();
    metal(output, TinkerFluids.moltenCinderslime).metal();
    metal(output, TinkerFluids.moltenQueensSlime).metal();
    metal(output, TinkerFluids.moltenKnightslime).metal();
    CommonRecipe tfHelmet     = new ToolItemMelting(5, ModIds.TWILIGHT_FOREST, "helmet");
    CommonRecipe tfChestplate = new ToolItemMelting(8, ModIds.TWILIGHT_FOREST, "chestplate");
    CommonRecipe tfBoots      = new ToolItemMelting(4, ModIds.TWILIGHT_FOREST, "boots");
    CommonRecipe tfSword      = new ToolItemMelting(2, ModIds.TWILIGHT_FOREST, "sword");
    metal(output, TinkerFluids.moltenKnightmetal).metal().common(AXES, tfHelmet, tfChestplate, LEGGINGS_PLUS, tfBoots, tfSword)
      .metalMelting(4, ModIds.TWILIGHT_FOREST, "ring", false)
      .itemMelting(16, ModIds.TWILIGHT_FOREST, "block_and_chain", true)
      // not using a traditional ore recipe as there isn't a reasonable byproduct, plus crafting a 3x3 doesn't feel like enough for a 3 nugget bonus
      .melting(1, "raw", "raw_materials", false, true)
      .melting(1/9f, "raw_nugget", 1/2f, false);

    // compat ores
    metal(output, TinkerFluids.moltenTin     ).ore(Byproduct.NICKEL, Byproduct.COPPER).optional().metal().dust().oreberry().plate().gear().coin().common(TOOLS_COMPLEMENT).common(ARMOR).common(FLAKES);
    metal(output, TinkerFluids.moltenAluminum).ore(Byproduct.IRON                    ).optional().metal().dust().oreberry().plate().gear().coin().sheetmetal().wire().rod().common(FLAKES);
    metal(output, TinkerFluids.moltenLead    ).ore(Byproduct.SILVER, Byproduct.GOLD  ).optional().metal().dust().oreberry().plate().gear().coin().common(TOOLS_COMPLEMENT).common(ARMOR).common(FLAKES).sheetmetal().wire();
    metal(output, TinkerFluids.moltenSilver  ).ore(Byproduct.LEAD, Byproduct.GOLD    ).optional().metal().dust().oreberry().plate().gear().coin().common(TOOLS_COMPLEMENT).common(ARMOR).common(FLAKES).sheetmetal();
    metal(output, TinkerFluids.moltenNickel  ).ore(Byproduct.PLATINUM, Byproduct.IRON).optional().metal().dust().oreberry().plate().gear().coin().common(TOOLS_COMPLEMENT).common(ARMOR).sheetmetal();
    metal(output, TinkerFluids.moltenZinc    ).ore(Byproduct.TIN, Byproduct.COPPER   ).optional().metal().dust().oreberry().plate().gear().geore().common(FLAKES);
    metal(output, TinkerFluids.moltenPlatinum).ore(Byproduct.GOLD                    ).optional().metal().dust();
    metal(output, TinkerFluids.moltenTungsten).ore(Byproduct.PLATINUM, Byproduct.GOLD).optional().metal().dust();
    metal(output, TinkerFluids.moltenChromium).ore(Byproduct.ALUMINUM, Byproduct.IRON).optional().metal().dust().common(FLAKES);
    metal(output, TinkerFluids.moltenCadmium ).ore(Byproduct.LEAD, Byproduct.COPPER  ).optional().metal().dust().common(FLAKES);
    metal(output, TinkerFluids.moltenOsmium  ).ore(Byproduct.IRON                    ).optional().metal().dust().oreberry().common(TOOLS).common(MEKANISM_ARMOR);
    metal(output, TinkerFluids.moltenUranium ).ore(Byproduct.LEAD, Byproduct.COPPER  ).optional().metal().dust().oreberry().plate().gear().coin().sheetmetal();
    // compat alloys
    metal(output, TinkerFluids.moltenBronze    ).optional().metal().dust().plate().gear().coin().common(TOOLS_COMPLEMENT).common(MEKANISM_ARMOR).common(FLAKES).rawOre(Byproduct.COPPER);
    metal(output, TinkerFluids.moltenBrass     ).optional().metal().dust().plate().gear().common(FLAKES).rawOre(Byproduct.ZINC, Byproduct.COPPER);
    metal(output, TinkerFluids.moltenElectrum  ).optional().metal().dust().plate().gear().rawOre(Byproduct.SILVER, Byproduct.GOLD).coin().common(TOOLS_COMPLEMENT).common(ARMOR).sheetmetal().wire().common(FLAKES);
    metal(output, TinkerFluids.moltenInvar     ).optional().metal().dust().plate().gear().coin().common(TOOLS_COMPLEMENT).common(ARMOR);
    metal(output, TinkerFluids.moltenConstantan).optional().metal().dust().plate().gear().coin().common(TOOLS_COMPLEMENT).common(ARMOR).sheetmetal();
    metal(output, TinkerFluids.moltenPewter    ).optional().metal().dust().common(FLAKES).rawOre(Byproduct.TIN, Byproduct.LEAD, Byproduct.IRON);
    metal(output, TinkerFluids.moltenNicrosil  ).optional().metal().dust().common(FLAKES).rawOre(Byproduct.CHROMIUM);
    metal(output, TinkerFluids.moltenDuralumin ).optional().metal().dust().common(FLAKES).rawOre(Byproduct.ALUMINUM, Byproduct.COPPER);
    metal(output, TinkerFluids.moltenBendalloy ).optional().metal().dust().common(FLAKES).rawOre(Byproduct.CADMIUM);
    // specialty alloys
    metal(output, TinkerFluids.moltenEnderium).optional().metal().dust().plate().gear().coin();
    metal(output, TinkerFluids.moltenLumium  ).optional().metal().dust().plate().gear().coin();
    metal(output, TinkerFluids.moltenSignalum).optional().metal().dust().plate().gear().coin();
    metal(output, TinkerFluids.moltenRefinedObsidian ).optional().metal().common(TOOLS).common(MEKANISM_ARMOR);
    metal(output, TinkerFluids.moltenRefinedGlowstone).optional().metal().common(TOOLS).common(MEKANISM_ARMOR);
    // embers provides their own fluid. so we just have to add the recipes
    TagKey<Fluid> dawnstone = getFluidTag(COMMON, "molten_dawnstone");
    metal(output.withConditions(new TagFilledCondition<>(dawnstone)), "dawnstone", dawnstone).temperature(900).optional().metal().plate();
    // twilight forest
    CommonRecipe tfLeggings = new ToolItemMelting(7, ModIds.TWILIGHT_FOREST, "leggings");
    CommonRecipe tfShovel = new ToolItemMelting(1, ModIds.TWILIGHT_FOREST, "shovel");
    metal(output, TinkerFluids.moltenSteeleaf).optional().metal()
      .common(AXES, SWORD, tfShovel, tfHelmet, tfChestplate, tfLeggings, tfBoots);
    // fiery doesn't have a molten form, rather its composite the whole way
    fluid(output, "fiery", TinkerFluids.fieryLiquid).optional()
      .baseUnit(FluidValues.BOTTLE).damageUnit(FluidValues.SIP).unitByproducts(Byproduct.IRON)
      // block and ingot
      .melting(9, "block", "storage_blocks", 3.0f, false, false)
      .blockCasting(9, Ingredients.of(Tags.Items.STORAGE_BLOCKS_IRON), false)
      .meltingCasting(1, "ingot", "iron", 1, false)
      // armor and tools
      .common(tfSword, tfHelmet, tfChestplate, tfLeggings, tfBoots)
      .metalMelting(3, ModIds.TWILIGHT_FOREST, "pickaxe", true);
    fluid(output, "ironwood", TinkerFluids.moltenIron).optional()
      .baseUnit(FluidValues.INGOT).damageUnit(FluidValues.NUGGET).unitByproducts(Byproduct.TINY_GOLD)
      // block and ingot melting
      .melting(9, "block", "storage_blocks", 3.0f, false, false)
      .melting(1, "ingot", 1f, false)
      .melting(1, "raw", "raw_materials", false, false)
      // armor and tools
      .common(AXES, SWORD, tfShovel, tfHelmet, tfChestplate, tfLeggings, tfBoots);
  }

  private void addCompatRecipes(RecipeOutput output) {
    String folder = "compat/";
    // create - cast andesite alloy
    ItemOutput andesiteAlloy = ItemOutput.fromItem(FakeRegistryEntry.item(Identifier.fromNamespaceAndPath(ModIds.CREATE, "andesite_alloy")));
    RecipeOutput createConsumer = output.withConditions(new ItemExistsCondition(ModIds.CREATE, "andesite_alloy"));
    ItemCastingRecipeBuilder.basinRecipe(andesiteAlloy)
                            .setCast(Blocks.ANDESITE, true)
                            .setFluidAndTime(TinkerFluids.moltenIron, FluidValues.NUGGET)
                            .save(createConsumer, location(folder + "create/andesite_alloy_iron"));
    ItemCastingRecipeBuilder.basinRecipe(andesiteAlloy)
                            .setCast(Blocks.ANDESITE, true)
                            .setFluidAndTime(TinkerFluids.moltenZinc, FluidValues.NUGGET)
                            .save(createConsumer, location(folder + "create/andesite_alloy_zinc"));

    // immersive engineering - casting treated wood
    String treatedWood = "treated_wood";
    TagKey<Fluid> creosote = getFluidTag(COMMON, "creosote");
    ItemCastingRecipeBuilder.basinRecipe(ItemOutput.fromTag(getItemTag(COMMON, treatedWood)))
                            .setCast(ItemTags.PLANKS, true)
                            .setFluid(creosote, 125)
                            .setCoolingTime(100)
                            .save(output.withConditions(tagCondition(treatedWood), new TagFilledCondition<>(creosote)), location(folder + "treated_wood"));

    // farmers delight - cast dough with a small discount to make numbers work out nicer
    Identifier dough = Identifier.fromNamespaceAndPath(ModIds.FARMERS_DELIGHT, "wheat_dough");
    ItemCastingRecipeBuilder.tableRecipe(ItemOutput.fromItem(FakeRegistryEntry.item(dough)))
      .setCast(Items.WHEAT, true)
      .setFluid(Tags.Fluids.WATER, 250)
      .setCoolingTime(50)
      .save(output.withConditions(new ItemExistsCondition(dough)), location(folder + "wheat_dough"));

    // ceramics compat: a lot of melting and some casting

    // ceramics constants //
    // normally its 1/8 of a bucket per lava (125mb), but we give a small discount on casting to make the slab math work out nicer (100 is divisible by 2)
    int lavaPerBlock = FluidType.BUCKET_VOLUME / 10;
    // normally a quarter of a glass pane, but thats 62.5, so round down to 50 for a nice number
    int gaugeGlass = FluidValues.GLASS_PANE / 5;
    // normally its 1 ingot per 8, we do 1 nugget giving a small discount
    int goldPerBlock = FluidValues.NUGGET;

    // ID helpers
    String ceramicsFolder = folder + ModIds.CERAMICS + "/";
    Function<String,Item> ceramicsItem = name -> FakeRegistryEntry.item(Identifier.fromNamespaceAndPath(ModIds.CERAMICS, name));
    Function<String,Ingredient> ceramicsInput = name -> Ingredient.of(ceramicsItem.apply(name));
    Function<String,Ingredient> ceramicsTag = name -> Ingredients.of(TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(ModIds.CERAMICS, name)));
    Function<String,ItemOutput> ceramicsResult = name -> ItemOutput.fromItem(ceramicsItem.apply(name));
    RecipeOutput ceramicsOutput = output.withConditions(new ModLoadedCondition(ModIds.CERAMICS));

    // fill clay and cracked clay buckets
    ContainerFillingRecipeBuilder.tableRecipe(ceramicsItem.apply("empty_clay_bucket"), FluidType.BUCKET_VOLUME)
      .save(ceramicsOutput, location(ceramicsFolder + "filling_clay_bucket"));
    ContainerFillingRecipeBuilder.tableRecipe(ceramicsItem.apply("cracked_empty_clay_bucket"), FluidType.BUCKET_VOLUME)
      .save(ceramicsOutput, location(ceramicsFolder + "filling_cracked_clay_bucket"));

    // porcelain for ceramics
    AlloyRecipeBuilder.alloy(TinkerFluids.moltenPorcelain, FluidValues.BRICK * 4)
                      .addInput(TinkerFluids.moltenClay.getTag(), FluidValues.BRICK * 3)
                      .addInput(TinkerFluids.moltenQuartz.getTag(), FluidValues.GEM)
                      .save(ceramicsOutput, location(ceramicsFolder + "alloy_porcelain"));

    // melting clay
    String clayFolder = ceramicsFolder + "clay/";

    // unfired clay
    MeltingRecipeBuilder.melting(ceramicsInput.apply("unfired_clay_plate"), TinkerFluids.moltenClay, FluidValues.BRICK, 0.5f)
      .save(ceramicsOutput, location(clayFolder + "clay_1"));
    MeltingRecipeBuilder.melting(Ingredient.of(ceramicsItem.apply("clay_faucet"), ceramicsItem.apply("clay_channel")), TinkerFluids.moltenClay, FluidValues.BRICK * 2, 0.65f)
      .save(ceramicsOutput, location(clayFolder + "clay_2"));
    MeltingRecipeBuilder.melting(Ingredient.of(ceramicsItem.apply("unfired_clay_bucket"), ceramicsItem.apply("clay_cistern")), TinkerFluids.moltenClay, FluidValues.BRICK * 3, 0.9f)
      .save(ceramicsOutput, location(clayFolder + "clay_3"));

    // 2 bricks
    MeltingRecipeBuilder.melting(Ingredient.of(
        ceramicsItem.apply("dark_bricks_slab"), ceramicsItem.apply("dragon_bricks_slab"),
        ceramicsItem.apply("terracotta_faucet"), ceramicsItem.apply("terracotta_channel")
      ), TinkerFluids.moltenClay, FluidValues.BRICK * 2, 1.33f)
      .save(ceramicsOutput, location(clayFolder + "bricks_2"));
    // 3 bricks
    MeltingRecipeBuilder.melting(CompoundIngredient.of(
      ceramicsTag.apply("terracotta_cisterns"),
      ceramicsInput.apply("empty_clay_bucket"),
      // can't ue no container for cracked bucket as the bucket breaks on emptying
      ceramicsInput.apply("cracked_empty_clay_bucket")
    ), TinkerFluids.moltenClay, FluidValues.BRICK * 3, 1.67f)
      .save(ceramicsOutput, location(clayFolder + "bricks_3"));
    // 4 bricks
    MeltingRecipeBuilder.melting(Ingredient.of(
      ceramicsItem.apply("dark_bricks"), ceramicsItem.apply("dark_bricks_stairs"), ceramicsItem.apply("dark_bricks_wall"),
      ceramicsItem.apply("dragon_bricks"), ceramicsItem.apply("dragon_bricks_stairs"), ceramicsItem.apply("dragon_bricks_wall")
    ), TinkerFluids.moltenClay, FluidValues.BRICK * 4, 2.0f)
      .save(ceramicsOutput, location(clayFolder + "block"));
    MeltingRecipeBuilder.melting(ceramicsInput.apply("kiln"), TinkerFluids.moltenClay, FluidValues.BRICK_BLOCK * 3 + FluidValues.BRICK * 5, 4.0f)
      .save(ceramicsOutput, location(clayFolder + "kiln"));

    // lava bricks, lava byproduct
    MeltingRecipeBuilder.melting(ceramicsInput.apply("lava_bricks_slab"), TinkerFluids.moltenClay, FluidValues.BRICK * 2, 1.33f)
      .addByproduct(new FluidStack(Fluids.LAVA, lavaPerBlock / 2))
      .save(ceramicsOutput, location(clayFolder + "lava_bricks_slab"));
    MeltingRecipeBuilder.melting(Ingredient.of(
      ceramicsItem.apply("lava_bricks"), ceramicsItem.apply("lava_bricks_stairs"), ceramicsItem.apply("lava_bricks_wall")
    ), TinkerFluids.moltenClay, FluidValues.BRICK_BLOCK, 2f)
      .addByproduct(new FluidStack(Fluids.LAVA, lavaPerBlock))
      .save(ceramicsOutput, location(clayFolder + "lava_bricks_block"));

    // gauge, partially glass
    MeltingRecipeBuilder.melting(ceramicsInput.apply("terracotta_gauge"), TinkerFluids.moltenClay, FluidValues.BRICK, 1f)
      .addByproduct(TinkerFluids.moltenGlass.result(gaugeGlass))
      .save(ceramicsOutput, location(clayFolder + "gauge"));

    // clay armor
    int brickPart = FluidValues.BRICK / 5;
    MeltingRecipeBuilder.melting(ceramicsInput.apply("clay_helmet"), TinkerFluids.moltenClay, FluidValues.BRICK * 5, 2.25f)
      .setDamagable(brickPart)
      .save(ceramicsOutput, location(clayFolder + "clay_helmet"));
    MeltingRecipeBuilder.melting(ceramicsInput.apply("clay_chestplate"), TinkerFluids.moltenClay, FluidValues.BRICK * 8, 3f)
      .setDamagable(brickPart)
      .save(ceramicsOutput, location(clayFolder + "clay_chestplate"));
    MeltingRecipeBuilder.melting(ceramicsInput.apply("clay_leggings"), TinkerFluids.moltenClay, FluidValues.BRICK * 7, 2.75f)
      .setDamagable(brickPart)
      .save(ceramicsOutput, location(clayFolder + "clay_leggings"));
    MeltingRecipeBuilder.melting(ceramicsInput.apply("clay_boots"), TinkerFluids.moltenClay, FluidValues.BRICK * 4, 2f)
      .setDamagable(brickPart)
      .save(ceramicsOutput, location(clayFolder + "clay_boots"));

    // melting porcelain
    String porcelainFolder = ceramicsFolder + "porcelain/";
    // unfired
    MeltingRecipeBuilder.melting(ceramicsInput.apply("unfired_porcelain"), TinkerFluids.moltenPorcelain, FluidValues.BRICK, 0.5f)
      .save(ceramicsOutput, location(porcelainFolder + "unfired_1"));
    MeltingRecipeBuilder.melting(Ingredient.of(ceramicsItem.apply("unfired_faucet"), ceramicsItem.apply("unfired_channel")), TinkerFluids.moltenPorcelain, FluidValues.BRICK * 2, 0.65f)
      .save(ceramicsOutput, location(porcelainFolder + "unfired_2"));
    MeltingRecipeBuilder.melting(ceramicsInput.apply("unfired_cistern"), TinkerFluids.moltenPorcelain, FluidValues.BRICK * 3, 0.9f)
      .save(ceramicsOutput, location(porcelainFolder + "unfired_3"));
    MeltingRecipeBuilder.melting(ceramicsInput.apply("unfired_porcelain_block"), TinkerFluids.moltenPorcelain, FluidValues.BRICK_BLOCK, 1f)
      .save(ceramicsOutput, location(porcelainFolder + "unfired_4"));

    // 1 brick
    MeltingRecipeBuilder.melting(ceramicsInput.apply("porcelain_brick"), TinkerFluids.moltenPorcelain, FluidValues.BRICK, 1f)
      .save(ceramicsOutput, location(porcelainFolder + "bricks_1"));
    // 2 bricks
    MeltingRecipeBuilder.melting(Ingredient.of(
      ceramicsItem.apply("porcelain_bricks_slab"), ceramicsItem.apply("monochrome_bricks_slab"), ceramicsItem.apply("marine_bricks_slab"), ceramicsItem.apply("rainbow_bricks_slab"),
      ceramicsItem.apply("porcelain_faucet"), ceramicsItem.apply("porcelain_channel")
    ), TinkerFluids.moltenPorcelain, FluidValues.BRICK * 2, 1.33f)
      .save(ceramicsOutput, location(porcelainFolder + "bricks_2"));
    // 3 bricks
    MeltingRecipeBuilder.melting(ceramicsTag.apply("porcelain_cisterns"), TinkerFluids.moltenPorcelain, FluidValues.BRICK * 3, 1.67f)
      .save(ceramicsOutput, location(porcelainFolder + "bricks_3"));
    // 4 bricks
    MeltingRecipeBuilder.melting(CompoundIngredient.of(
      ceramicsTag.apply("porcelain_block"),
      ceramicsTag.apply("rainbow_porcelain"),
        Ingredient.of(
        ceramicsItem.apply("porcelain_bricks"), ceramicsItem.apply("porcelain_bricks_stairs"), ceramicsItem.apply("porcelain_bricks_wall"),
        ceramicsItem.apply("monochrome_bricks"), ceramicsItem.apply("monochrome_bricks_stairs"), ceramicsItem.apply("monochrome_bricks_wall"),
        ceramicsItem.apply("marine_bricks"), ceramicsItem.apply("marine_bricks_stairs"), ceramicsItem.apply("marine_bricks_wall"),
        ceramicsItem.apply("rainbow_bricks"), ceramicsItem.apply("rainbow_bricks_stairs"), ceramicsItem.apply("rainbow_bricks_wall")
      )), TinkerFluids.moltenPorcelain, FluidValues.BRICK * 4, 2.0f)
      .save(ceramicsOutput, location(porcelainFolder + "blocks"));

    // gold bricks
    MeltingRecipeBuilder.melting(ceramicsInput.apply("golden_bricks_slab"), TinkerFluids.moltenPorcelain, FluidValues.BRICK * 2, 1.33f)
      .addByproduct(TinkerFluids.moltenGold.result(goldPerBlock / 2))
      .save(ceramicsOutput, location(porcelainFolder + "golden_bricks_slab"));
    MeltingRecipeBuilder.melting(Ingredient.of(
      ceramicsItem.apply("golden_bricks"), ceramicsItem.apply("golden_bricks_stairs"), ceramicsItem.apply("golden_bricks_wall")
    ), TinkerFluids.moltenPorcelain, FluidValues.BRICK * 4, 2f)
      .addByproduct(TinkerFluids.moltenGold.result(goldPerBlock))
      .save(ceramicsOutput, location(porcelainFolder + "golden_bricks_block"));

    // gauge, partially glass
    MeltingRecipeBuilder.melting(ceramicsInput.apply("porcelain_gauge"), TinkerFluids.moltenPorcelain, FluidValues.BRICK, 1f)
      .addByproduct(TinkerFluids.moltenGlass.result(gaugeGlass))
      .save(ceramicsOutput, location(porcelainFolder + "gauge"));

    // casting bricks
    String castingFolder = ceramicsFolder + "casting/";
    castingWithCast(ceramicsOutput, TinkerFluids.moltenPorcelain, FluidValues.BRICK, TinkerSmeltery.ingotCast, ceramicsResult.apply("porcelain_brick"), castingFolder + "porcelain_brick");
    ItemCastingRecipeBuilder.basinRecipe(ceramicsResult.apply("white_porcelain"))
      .setFluidAndTime(TinkerFluids.moltenPorcelain, FluidValues.SLIME_CONGEALED)
      .save(ceramicsOutput, location(castingFolder + "porcelain"));

    // lava bricks
    ItemCastingRecipeBuilder.basinRecipe(ceramicsResult.apply("lava_bricks"))
      .setCast(Blocks.BRICKS, true)
      .setFluidAndTime(new FluidStack(Fluids.LAVA, lavaPerBlock))
      .save(ceramicsOutput, location(castingFolder + "lava_bricks"));
    ItemCastingRecipeBuilder.basinRecipe(ceramicsResult.apply("lava_bricks_slab"))
      .setCast(Blocks.BRICK_SLAB, true)
      .setFluidAndTime(new FluidStack(Fluids.LAVA, lavaPerBlock / 2))
      .save(ceramicsOutput, location(castingFolder + "lava_bricks_slab"));
    ItemCastingRecipeBuilder.basinRecipe(ceramicsResult.apply("lava_bricks_stairs"))
      .setCast(Blocks.BRICK_STAIRS, true)
      .setFluidAndTime(new FluidStack(Fluids.LAVA, lavaPerBlock))
      .save(ceramicsOutput, location(castingFolder + "lava_bricks_stairs"));
    ItemCastingRecipeBuilder.basinRecipe(ceramicsResult.apply("lava_bricks_wall"))
      .setCast(Blocks.BRICK_WALL, true)
      .setFluidAndTime(new FluidStack(Fluids.LAVA, lavaPerBlock))
      .save(ceramicsOutput, location(castingFolder + "lava_bricks_wall"));

    // golden bricks
    ItemCastingRecipeBuilder.basinRecipe(ceramicsResult.apply("golden_bricks"))
      .setCast(ceramicsInput.apply("porcelain_bricks"), true)
      .setFluidAndTime(TinkerFluids.moltenGold, goldPerBlock)
      .save(ceramicsOutput, location(castingFolder + "golden_bricks"));
    ItemCastingRecipeBuilder.basinRecipe(ceramicsResult.apply("golden_bricks_slab"))
      .setCast(ceramicsInput.apply("porcelain_bricks_slab"), true)
      .setFluidAndTime(TinkerFluids.moltenGold, goldPerBlock / 2)
      .save(ceramicsOutput, location(castingFolder + "golden_bricks_slab"));
    ItemCastingRecipeBuilder.basinRecipe(ceramicsResult.apply("golden_bricks_stairs"))
      .setCast(ceramicsInput.apply("porcelain_bricks_stairs"), true)
      .setFluidAndTime(TinkerFluids.moltenGold, goldPerBlock)
      .save(ceramicsOutput, location(castingFolder + "golden_bricks_stairs"));
    ItemCastingRecipeBuilder.basinRecipe(ceramicsResult.apply("golden_bricks_wall"))
      .setCast(ceramicsInput.apply("porcelain_bricks_wall"), true)
      .setFluidAndTime(TinkerFluids.moltenGold, goldPerBlock)
      .save(ceramicsOutput, location(castingFolder + "golden_bricks_wall"));

    // refined glowstone composite
    RecipeOutput wrapped = output.withConditions(tagCondition("ingots/refined_glowstone"), tagCondition("ingots/osmium"));
    ItemCastingRecipeBuilder.tableRecipe(ItemOutput.fromTag(getItemTag(COMMON, "ingots/refined_glowstone")))
      .setCast(Tags.Items.DUSTS_GLOWSTONE, true)
      .setFluidAndTime(TinkerFluids.moltenOsmium, FluidValues.INGOT)
      .save(wrapped, location(folder + "refined_glowstone_ingot"));
    wrapped = output.withConditions(tagCondition("ingots/refined_obsidian"), tagCondition("ingots/osmium"));
    ItemCastingRecipeBuilder.tableRecipe(ItemOutput.fromTag(getItemTag(COMMON, "ingots/refined_obsidian")))
      .setCast(getItemTag(COMMON, "dusts/refined_obsidian"), true)
      .setFluidAndTime(TinkerFluids.moltenOsmium, FluidValues.INGOT)
      .save(wrapped, location(folder + "refined_obsidian_ingot"));
    ItemCastingRecipeBuilder.tableRecipe(TinkerMaterials.necroniumBone)
      .setFluidAndTime(TinkerFluids.moltenUranium, FluidValues.INGOT)
      .setCast(TinkerTags.Items.WITHER_BONES, true)
      .save(output.withConditions(tagCondition("ingots/uranium")), location(folder + "necronium_bone"));
  }


  /** Creates an ingredient from a list of tags */
  @SafeVarargs
  private static EntityIngredient entityTags(TagKey<EntityType<?>>... tags) {
    return EntityIngredient.of(new OrHolderSet<>(Arrays.stream(tags).map(tag -> IngredientHelper.tagSet(BuiltInRegistries.ENTITY_TYPE, tag)).toList()));
  }


  /* Seared casting */

  /**
   * Adds a stonecutting recipe with automatic name and criteria
   * @param output    Recipe output
   * @param result    Recipe result
   * @param folder    Recipe folder path
   */
  private void searedStonecutter(RecipeOutput output, ItemLike result, String folder) {
    SingleItemRecipeBuilder.stonecutting(
      CompoundIngredient.of(
        Ingredients.of(TinkerSmeltery.searedStone),
        DifferenceIngredient.of(Ingredients.of(TinkerTags.BlockItems.SEARED_BRICKS.item()), Ingredients.of(result))), RecipeCategory.BUILDING_BLOCKS, result, 1)
      .unlockedBy("has_stone", has(TinkerSmeltery.searedStone))
      .unlockedBy("has_bricks", has(TinkerTags.BlockItems.SEARED_BRICKS.item()))
      .save(output, RecipeOutput.key(wrap(id(result), folder, "_stonecutting")));
  }

  /**
   * Adds a recipe to create the given seared block using molten clay on stone
   * @param output    Recipe output
   * @param block     Output block
   * @param cast      Cast item
   * @param location  Recipe location
   */
  private void searedCasting(RecipeOutput output, ItemLike block, Ingredient cast, String location) {
    searedCasting(output, block, cast, FluidValues.SLIMEBALL * 2, location);
  }

  /**
   * Adds a recipe to create the given seared slab block using molten clay on stone
   * @param output    Recipe output
   * @param block     Output block
   * @param cast      Cast item
   * @param location  Recipe location
   */
  private void searedSlabCasting(RecipeOutput output, ItemLike block, Ingredient cast, String location) {
    searedCasting(output, block, cast, FluidValues.SLIMEBALL, location);
  }

  /**
   * Adds a recipe to create the given seared block using molten clay on stone
   * @param output    Recipe output
   * @param block     Output block
   * @param cast      Cast item
   * @param amount    Amount of fluid needed
   * @param location  Recipe location
   */
  private void searedCasting(RecipeOutput output, ItemLike block, Ingredient cast, int amount, String location) {
    ItemCastingRecipeBuilder.basinRecipe(block)
      .setFluidAndTime(TinkerFluids.moltenClay, amount)
      .setCast(cast, true)
      .save(output, location(location));
  }


  /* Scorched casting */

  /**
   * Adds a stonecutting recipe with automatic name and criteria
   * @param output  Recipe output
   * @param result  Recipe result
   * @param folder  Recipe folder path
   */
  private void scorchedStonecutter(RecipeOutput output, ItemLike result, String folder) {
    SingleItemRecipeBuilder.stonecutting(DifferenceIngredient.of(Ingredients.of(TinkerTags.BlockItems.SCORCHED_BLOCKS.item()), Ingredients.of(result)), RecipeCategory.BUILDING_BLOCKS, result, 1)
      .unlockedBy("has_block", has(TinkerTags.BlockItems.SCORCHED_BLOCKS.item()))
      .save(output, RecipeOutput.key(wrap(id(result), folder, "_stonecutting")));
  }

  /**
   * Adds a recipe to create the given seared block using molten clay on stone
   * @param output    Recipe output
   * @param block     Output block
   * @param cast      Cast item
   * @param location  Recipe location
   */
  private void scorchedCasting(RecipeOutput output, ItemLike block, Ingredient cast, String location) {
    scorchedCasting(output, block, cast, FluidValues.SLIMEBALL * 2, location);
  }

  /**
   * Adds a recipe to create the given seared block using molten clay on stone
   * @param consumer  Recipe consumer
   * @param block     Output block
   * @param cast      Cast item
   * @param amount    Amount of fluid needed
   * @param location  Recipe location
   */
  @SuppressWarnings("SameParameterValue")
  private void scorchedCasting(RecipeOutput consumer, ItemLike block, Ingredient cast, int amount, String location) {
    ItemCastingRecipeBuilder.basinRecipe(block)
      .setFluidAndTime(TinkerFluids.magma, amount)
      .setCast(cast, true)
      .save(consumer, location(location));
  }


  /* Casting */

  /**
   * Adds melting recipes for slime
   * @param output  Recipe output
   * @param fluid   Fluid
   * @param type    Slime type
   * @param folder  Output folder
   */
  private void slimeMelting(RecipeOutput output, FluidObject<?> fluid, SlimeType type, String folder) {
    String slimeFolder = folder + type.getSerializedName() + "/";
    MeltingRecipeBuilder.melting(Ingredients.of(type.getSlimeballTag()), fluid, FluidValues.SLIMEBALL, 1.0f)
      .save(output, location(slimeFolder + "ball"));
    ItemLike item = TinkerWorld.congealedSlime.get(type);
    MeltingRecipeBuilder.melting(Ingredient.of(item), fluid, FluidValues.SLIME_CONGEALED, 2.0f)
      .save(output, location(slimeFolder + "congealed"));
    item = TinkerWorld.slime.get(type);
    MeltingRecipeBuilder.melting(Ingredient.of(item), fluid, FluidValues.SLIME_BLOCK, 3.0f)
      .save(output, location(slimeFolder + "block"));
  }

  /**
   * Adds slime related casting recipes
   * @param output      Recipe output
   * @param fluid       Fluid matching the slime type
   * @param slimeType   SlimeType for this recipe
   * @param folder      Output folder
   */
  private void slimeCasting(RecipeOutput output, FluidObject<?> fluid, SlimeType slimeType, String folder) {
    String colorFolder = folder + slimeType.getSerializedName() + "/";
    ItemCastingRecipeBuilder.basinRecipe(TinkerWorld.congealedSlime.get(slimeType))
      .setFluidAndTime(fluid, FluidValues.SLIME_CONGEALED)
      .save(output, location(colorFolder + "congealed"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerWorld.slimyEnderbarkRoots.get(slimeType))
      .setFluidAndTime(fluid, FluidValues.SLIME_CONGEALED)
      .setCast(TinkerWorld.enderbarkRoots, true)
      .save(output, location(colorFolder + "roots"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerWorld.slime.get(slimeType))
      .setFluidAndTime(fluid, FluidValues.SLIME_BLOCK - FluidValues.SLIME_CONGEALED)
      .setCast(TinkerWorld.congealedSlime.get(slimeType), true)
      .save(output, location(colorFolder + "block"));
    ItemCastingRecipeBuilder.tableRecipe(TinkerCommons.slimeball.get(slimeType))
      .setFluidAndTime(fluid, FluidValues.SLIMEBALL)
      .save(output, location(colorFolder + "slimeball"));
    ItemCastingRecipeBuilder.tableRecipe(TinkerFluids.slimeBottle.get(slimeType))
      .setFluid(fluid.ingredient(FluidValues.SLIMEBALL))
      .setCoolingTime(1)
      .setCast(Items.GLASS_BOTTLE, true)
      .save(output, location(colorFolder + "bottle"));
    ItemCastingRecipeBuilder.basinRecipe(TinkerWorld.slimeDirt.get(slimeType.asDirt()))
      .setFluidAndTime(fluid, FluidValues.SLIMEBALL * 2)
      .setCast(Blocks.DIRT, true)
      .save(output, location(colorFolder + "dirt"));
  }

  /** Adds recipes for melting slime crystals */
  private void crystalMelting(RecipeOutput output, GeodeItemObject geode, FluidObject<?> fluid, String folder) {
    MeltingRecipeBuilder.melting(Ingredient.of(geode), fluid, FluidValues.SLIMEBALL, 1.0f).save(output, location(folder + "crystal"));
    MeltingRecipeBuilder.melting(Ingredient.of(geode.getBlock()), fluid, FluidValues.SLIMEBALL * 4, 2.0f).save(output, location(folder + "crystal_block"));
    for (BudSize bud : BudSize.values()) {
      int size = bud.getSize();
      MeltingRecipeBuilder.melting(Ingredient.of(geode.getBud(bud)), fluid, FluidValues.SLIMEBALL * size, (size + 1) / 2f)
        .setOre(OreRateType.GEM)
        .save(output, location(folder + "bud_" + bud.getName()));
    }
  }

  /** Every armour trim template, as the item tag that listed them is gone */
  private static Ingredient trimTemplates() {
    return Ingredient.of(BuiltInRegistries.ITEM.stream().filter(item -> {
      Identifier id = BuiltInRegistries.ITEM.getKey(item);
      return "minecraft".equals(id.getNamespace()) && id.getPath().endsWith("_armor_trim_smithing_template");
    }));
  }
}
