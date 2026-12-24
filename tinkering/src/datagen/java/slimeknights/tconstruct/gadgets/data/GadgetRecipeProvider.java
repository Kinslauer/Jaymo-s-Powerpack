package slimeknights.tconstruct.gadgets.data;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import com.jaymostinkering.neo.data.recipes.RecipeProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.recipes.ShapelessRecipeBuilder;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import com.jaymostinkering.neo.common.Tags;
import slimeknights.mantle.fluid.MantleFluids;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.data.BaseRecipeProvider;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.gadgets.TinkerGadgets;
import slimeknights.tconstruct.gadgets.entity.FancyArmorStandEntity.StandType;
import slimeknights.tconstruct.gadgets.entity.FrameType;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.library.recipe.casting.item.ItemCastingRecipeBuilder;
import slimeknights.tconstruct.shared.TinkerCommons;
import slimeknights.tconstruct.shared.TinkerMaterials;
import slimeknights.tconstruct.shared.block.SlimeType;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.tables.TinkerTables;
import slimeknights.tconstruct.world.TinkerWorld;
import slimeknights.tconstruct.world.block.FoliageType;

import java.util.concurrent.CompletableFuture;

public class GadgetRecipeProvider extends BaseRecipeProvider {
  public GadgetRecipeProvider(PackOutput packOutput, CompletableFuture<HolderLookup.Provider> registries) {
    super(packOutput, registries);
  }

  @Override
  public String getName() {
    return "Tinkers' Construct Gadget Recipes";
  }

  @Override
  protected void buildRecipes(RecipeOutput output, HolderLookup.Provider registries) {
    String folder = "gadgets/";
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerGadgets.punji)
                       .define('b', Items.BAMBOO)
                       .pattern(" b ")
                       .pattern("bbb")
                       .unlockedBy("has_item", has(Items.BAMBOO))
                       .save(output, RecipeOutput.key(prefix(TinkerGadgets.punji, folder)));

    // frames
    folder = "gadgets/fancy_frame/";
    frameCrafting(output, Tags.Items.NUGGETS_GOLD, FrameType.GOLD);
    frameCrafting(output, TinkerMaterials.manyullyn.getNuggetTag(), FrameType.MANYULLYN);
    frameCrafting(output, TinkerTags.Items.NUGGETS_NETHERITE, FrameType.NETHERITE);
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerGadgets.itemFrame.get(FrameType.DIAMOND))
                       .define('e', TinkerCommons.obsidianPane)
                       .define('M', Tags.Items.GEMS_DIAMOND)
                       .pattern(" e ")
                       .pattern("eMe")
                       .pattern(" e ")
                       .unlockedBy("has_item", has(Tags.Items.GEMS_DIAMOND))
                       .group(prefix("fancy_item_frame"))
                       .save(output, RecipeOutput.key(location("gadgets/frame/" + FrameType.DIAMOND.getSerializedName())));
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerGadgets.itemFrame.get(FrameType.CLEAR))
                       .define('e', TinkerCommons.clearGlassPane)
                       .define('M', TinkerCommons.clearGlass)
                       .pattern(" e ")
                       .pattern("eMe")
                       .pattern(" e ")
                       .unlockedBy("has_item", has(TinkerCommons.clearGlassPane))
                       .group(prefix("fancy_item_frame"))
                       .save(output, RecipeOutput.key(location(folder + FrameType.CLEAR.getSerializedName())));
    Item goldFrame = TinkerGadgets.itemFrame.get(FrameType.GOLD);
    Item reversedFrame = TinkerGadgets.itemFrame.get(FrameType.REVERSED_GOLD);
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.DECORATIONS, reversedFrame)
                          .requires(goldFrame)
                          .requires(Items.REDSTONE_TORCH)
                          .unlockedBy("has_item", has(goldFrame))
                          .group(prefix("reverse_fancy_item_frame"))
                          .save(output, RecipeOutput.key(location(folder + FrameType.REVERSED_GOLD.getSerializedName())));
    ShapelessRecipeBuilder.shapeless(RecipeProvider.items(), RecipeCategory.DECORATIONS, goldFrame)
                          .requires(reversedFrame)
                          .requires(Items.REDSTONE_TORCH)
                          .unlockedBy("has_item", has(reversedFrame))
                          .group(prefix("reverse_fancy_item_frame"))
                          .save(output, RecipeOutput.key(location(folder + "reversed_reversed_gold")));

    String cakeFolder = "gadgets/cake/";
    TinkerGadgets.cake.forEach((foliage, cake) -> {
      if (foliage != FoliageType.ICHOR) {
        SlimeType slime = foliage.asSlime();
        ItemLike grass = TinkerWorld.slimeTallGrass.get(foliage);
        ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.FOOD, cake)
                           .define('M', slime != null ? TinkerFluids.slime.get(slime).getBucket() : MantleFluids.honey.asItem())
                           .define('S', foliage.isNether()
                             ? Ingredients.of(Tags.Items.DUSTS_GLOWSTONE)
                             : foliage == FoliageType.ENDER ? Ingredients.of(Tags.Items.DUSTS_REDSTONE) : Ingredients.of(Items.SUGAR))
                           .define('E', Items.EGG)
                           .define('W', TinkerWorld.slimeTallGrass.get(foliage))
                           .pattern("MMM").pattern("SES").pattern("WWW")
                           .unlockedBy("has_slime", has(grass))
                           .save(output, RecipeOutput.key(location(cakeFolder + foliage.getSerializedName())));
      }
    });
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.FOOD, TinkerGadgets.cake.get(FoliageType.ICHOR))
      .define('M', TinkerFluids.ichor)
      .define('S', Ingredients.of(Tags.Items.DUSTS_GLOWSTONE))
      .define('E', Items.EGG)
      .define('W', Blocks.WARPED_ROOTS) // TODO: switch to ichor foliage one day
      .pattern("WWW").pattern("SES").pattern("MMM")
      .unlockedBy("has_slime", has(TinkerFluids.ichor))
      .save(output, RecipeOutput.key(location(cakeFolder + "ichor")));
    Item bucket = TinkerFluids.magma.asItem();
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.FOOD, TinkerGadgets.magmaCake)
                       .define('M', bucket)
                       .define('S', Ingredients.of(Tags.Items.DUSTS_GLOWSTONE))
                       .define('E', Items.EGG)
                       .define('W', Blocks.CRIMSON_ROOTS)
                       .pattern("MMM").pattern("SES").pattern("WWW")
                       .unlockedBy("has_slime", has(bucket))
                       .save(output, RecipeOutput.key(location(cakeFolder + "magma")));

    // armor stands
    String standFolder = "gadgets/armor_stands/";
    // bamboo - small
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerGadgets.armorStand.get(StandType.BAMBOO))
      .define('S', Items.BAMBOO)
      .define('B', TinkerTables.pattern)
      .pattern("SSS").pattern(" S ").pattern("SBS")
      .unlockedBy("has_base", has(TinkerTables.pattern))
      .save(output, RecipeOutput.key(location(standFolder + "bamboo")));
    // bone - arms
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerGadgets.armorStand.get(StandType.BONE))
      .define('S', TinkerTags.Items.BONES)
      .define('B', TinkerSmeltery.searedPaver.getSlab())
      .pattern("SSS").pattern(" S ").pattern("SBS")
      .unlockedBy("has_base", has(TinkerSmeltery.searedPaver.getSlab()))
      .save(output, RecipeOutput.key(location(standFolder + "bone")));
    // necrotic bone - fullbright
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerGadgets.armorStand.get(StandType.NECROTIC_BONE))
      .define('S', TinkerTags.Items.WITHER_BONES)
      .define('B', TinkerMaterials.blazewood.getSlab())
      .pattern("SSS").pattern(" S ").pattern("SBS")
      .unlockedBy("has_base", has(TinkerMaterials.blazewood.getSlab()))
      .save(output, RecipeOutput.key(location(standFolder + "necrotic_bone")));
    // clear - glass base
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerGadgets.armorStand.get(StandType.CLEAR))
      .define('S', TinkerCommons.clearGlassPane)
      .define('B', TinkerCommons.clearGlass)
      .pattern("SSS").pattern(" S ").pattern("SBS")
      .unlockedBy("has_base", has(TinkerCommons.clearGlass))
      .save(output, RecipeOutput.key(location(standFolder + "clear")));
  }


  /* Helpers */

  /**
   * Adds a recipe for an item frame type
   * @param output  Recipe output
   * @param edges   Edge item
   * @param type    Frame type
   */
  private void frameCrafting(RecipeOutput output, TagKey<Item> edges, FrameType type) {
    ShapedRecipeBuilder.shaped(RecipeProvider.items(), RecipeCategory.DECORATIONS, TinkerGadgets.itemFrame.get(type))
      .define('e', edges)
      .define('M', TinkerCommons.obsidianPane)
      .pattern(" e ")
      .pattern("eMe")
      .pattern(" e ")
      .unlockedBy("has_item", has(edges))
      .group(prefix("fancy_item_frame"))
      .save(output, RecipeOutput.key(location("gadgets/frame/" + type.getSerializedName())));
  }
}
