package slimeknights.tconstruct.world.data;

import net.minecraft.world.item.crafting.CookingBookCategory;
import com.jaymostinkering.neo.data.recipes.RecipeProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.recipes.ShapelessRecipeBuilder;
import net.minecraft.data.recipes.SimpleCookingRecipeBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import com.jaymostinkering.neo.common.Tags;
import slimeknights.mantle.recipe.data.ICommonRecipeHelper;
import slimeknights.tconstruct.common.config.ConfigEnabledCondition;
import slimeknights.tconstruct.common.data.BaseRecipeProvider;
import slimeknights.tconstruct.common.registration.object.GeodeItemObject;
import slimeknights.tconstruct.shared.TinkerCommons;
import slimeknights.tconstruct.shared.block.SlimeType;
import slimeknights.tconstruct.world.TinkerWorld;

import java.util.concurrent.CompletableFuture;

public class WorldRecipeProvider extends BaseRecipeProvider implements ICommonRecipeHelper {
  public WorldRecipeProvider(PackOutput packOutput, CompletableFuture<HolderLookup.Provider> registries) {
    super(packOutput, registries);
  }

  @Override
  public String getName() {
    return "Tinkers' Construct World Recipes";
  }

  @Override
  protected void buildRecipes(RecipeOutput output, HolderLookup.Provider registries) {
    // Add recipe for all slimeball <-> congealed and slimeblock <-> slimeball
    // only earth slime recipe we need here slime
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerWorld.congealedSlime.get(SlimeType.EARTH))
      .define('#', SlimeType.EARTH.getSlimeballTag())
      .pattern("##")
      .pattern("##")
      .unlockedBy("has_item", has(SlimeType.EARTH.getSlimeballTag()))
      .group("tconstruct:congealed_slime")
      .save(output, RecipeOutput.key(location("common/slime/earth/congealed")));

    // does not need green as its the fallback
    for (SlimeType slimeType : SlimeType.TINKER) {
      Identifier name = location("common/slime/" + slimeType.getSerializedName() + "/congealed");
      ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, TinkerWorld.congealedSlime.get(slimeType))
        .define('#', slimeType.getSlimeballTag())
        .pattern("##")
        .pattern("##")
        .unlockedBy("has_item", has(slimeType.getSlimeballTag()))
        .group("tconstruct:congealed_slime")
        .save(output, RecipeOutput.key(name));
      Identifier blockName = location("common/slime/" + slimeType.getSerializedName() + "/slimeblock");
      ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, TinkerWorld.slime.get(slimeType))
        .define('#', slimeType.getSlimeballTag())
        .pattern("###")
        .pattern("###")
        .pattern("###")
        .unlockedBy("has_item", has(slimeType.getSlimeballTag()))
        .group("slime_blocks")
        .save(output, RecipeOutput.key(blockName));
      // green already can craft into slime balls
      ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.MISC, TinkerCommons.slimeball.get(slimeType), 9)
        .requires(TinkerWorld.slime.get(slimeType))
        .unlockedBy("has_item", has(TinkerWorld.slime.get(slimeType)))
        .group("tconstruct:slime_balls")
        .save(output, "tconstruct:common/slime/" + slimeType.getSerializedName() + "/slimeball_from_block");
    }
    // all types of congealed need a recipe to a block
    for (SlimeType slimeType : SlimeType.values()) {
      ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.MISC, TinkerCommons.slimeball.get(slimeType), 4)
        .requires(TinkerWorld.congealedSlime.get(slimeType))
        .unlockedBy("has_item", has(TinkerWorld.congealedSlime.get(slimeType)))
        .group("tconstruct:slime_balls")
        .save(output, "tconstruct:common/slime/" + slimeType.getSerializedName() + "/slimeball_from_congealed");
    }

    // craft other slime based items, forge does not automatically add recipes using the tag anymore
    RecipeOutput slimeOutput = output.withConditions(ConfigEnabledCondition.SLIME_RECIPE_FIX);
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.REDSTONE, Blocks.STICKY_PISTON)
      .pattern("#")
      .pattern("P")
      .define('#', Tags.Items.SLIME_BALLS)
      .define('P', Blocks.PISTON)
      .unlockedBy("has_slime_ball", has(Tags.Items.SLIME_BALLS))
      .save(slimeOutput, RecipeOutput.key(location("common/slime/sticky_piston")));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.TOOLS, Items.LEAD, 2)
      .define('~', Items.STRING)
      .define('O', Tags.Items.SLIME_BALLS)
      .pattern("~~ ")
      .pattern("~O ")
      .pattern("  ~")
      .unlockedBy("has_slime_ball", has(Tags.Items.SLIME_BALLS))
      .save(slimeOutput, RecipeOutput.key(location("common/slime/lead")));

    // wood
    String woodFolder = "world/wood/";
    woodCrafting(output, TinkerWorld.greenheart, woodFolder + "greenheart/");
    woodCrafting(output, TinkerWorld.skyroot, woodFolder + "skyroot/");
    woodCrafting(output, TinkerWorld.bloodshroom, woodFolder + "bloodshroom/");
    woodCrafting(output, TinkerWorld.enderbark, woodFolder + "enderbark/");

    // geodes
    geodeRecipes(output, TinkerWorld.earthGeode, SlimeType.EARTH, "common/slime/earth/");
    geodeRecipes(output, TinkerWorld.skyGeode,   SlimeType.SKY,   "common/slime/sky/");
    geodeRecipes(output, TinkerWorld.ichorGeode, SlimeType.ICHOR, "common/slime/ichor/");
    geodeRecipes(output, TinkerWorld.enderGeode, SlimeType.ENDER, "common/slime/ender/");
  }

  private void geodeRecipes(RecipeOutput output, GeodeItemObject geode, SlimeType slime, String folder) {
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.BUILDING_BLOCKS, geode.getBlock())
      .define('#', geode.asItem())
      .pattern("##")
      .pattern("##")
      .unlockedBy("has_item", has(geode.asItem()))
      .group("tconstruct:slime_crystal_block")
      .save(output, RecipeOutput.key(location(folder + "crystal_block")));
    SimpleCookingRecipeBuilder.blasting(Ingredient.of(geode), RecipeCategory.MISC, CookingBookCategory.MISC, TinkerCommons.slimeball.get(slime), 0.2f, 200)
      .unlockedBy("has_crystal", has(geode))
      .group("tconstruct:slime_crystal")
      .save(output, RecipeOutput.key(location(folder + "crystal_smelting")));
    ItemLike dirt = TinkerWorld.slimeDirt.get(slime.asDirt());
    SimpleCookingRecipeBuilder.blasting(Ingredient.of(dirt), RecipeCategory.MISC, CookingBookCategory.MISC, geode, 0.2f, 400)
      .unlockedBy("has_dirt", has(dirt))
      .group("tconstruct:slime_dirt")
      .save(output, RecipeOutput.key(location(folder + "crystal_growing")));
  }
}
