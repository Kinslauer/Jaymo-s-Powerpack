package slimeknights.tconstruct.world.data;

import net.minecraft.world.item.crafting.CookingBookCategory;
import com.jaymostinkering.neo.data.recipes.RecipeProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.BrewingRecipeBuilder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.BrewingRecipe;
import net.minecraft.world.item.crafting.PotionIngredient;
import slimeknights.mantle.datagen.MantleTags;
import slimeknights.mantle.registration.deferred.PotionDeferredRegister.PotionType;
import slimeknights.mantle.registration.object.EnumObject;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.library.TinkerEffects;
import java.util.Locale;
import java.util.Optional;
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
    addBrewingRecipes(output);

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


  /* Brewing */

  /** Potions of the slime effects, and bottles brewed out of glass bottles */
  private void addBrewingRecipes(RecipeOutput output) {
    potion(output, "experienced", TinkerEffects.experiencedPotion, SlimeType.EARTH);
    potion(output, "ricochet", TinkerEffects.ricochetPotion, SlimeType.SKY);
    potion(output, "levitation", TinkerEffects.levitationPotion, SlimeType.ICHOR);
    potion(output, "enderference", TinkerEffects.enderferencePotion, SlimeType.ENDER);

    String folder = "brewing/bottle/";
    // brew bottles into each other, a bit weird but feels better than shapeless
    bottle(output, folder + "splash", PotionIngredient.of(Items.GLASS_BOTTLE), Items.GUNPOWDER, TinkerFluids.splashBottle.get());
    bottle(output, folder + "lingering", new PotionIngredient(Ingredient.of(items().getOrThrow(MantleTags.Items.SPLASH_BOTTLE)), Optional.empty()), Items.DRAGON_BREATH, TinkerFluids.lingeringBottle.get());
    // brew congealed slime into bottles to get slime bottles, easy melting
    for (SlimeType slime : SlimeType.values()) {
      bottle(output, folder + slime.getSerializedName() + "_slime", PotionIngredient.of(Items.GLASS_BOTTLE), TinkerWorld.congealedSlime.get(slime), TinkerFluids.slimeBottle.get(slime));
    }
    bottle(output, folder + "magma", PotionIngredient.of(Items.GLASS_BOTTLE), Blocks.MAGMA_BLOCK, TinkerFluids.magmaBottle.get());
  }

  /** Brews something other than a potion */
  private void bottle(RecipeOutput output, String name, PotionIngredient input, ItemLike reagent, Item result) {
    output.accept(location(name), new BrewingRecipe(input, PotionIngredient.of(reagent.asItem()), new ItemStackTemplate(result)), null);
  }

  /** Adds a potion brewed from congealed slime with its longer and stronger kinds, each in all three bottles */
  private void potion(RecipeOutput output, String name, EnumObject<PotionType,Potion> potion, SlimeType slime) {
    String folder = "brewing/" + name + "/";
    Holder<Potion> normal = potion.getHolder(PotionType.NORMAL);
    Holder<Potion> longer = potion.getHolderOrNull(PotionType.LONG);
    Holder<Potion> strong = potion.getHolderOrNull(PotionType.STRONG);
    for (Item bottle : new Item[] {Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION}) {
      String prefix = folder + BuiltInRegistries.ITEM.getKey(bottle).getPath();
      BrewingRecipeBuilder.brewingMix(bottle, Potions.AWKWARD, TinkerWorld.congealedSlime.get(slime).asItem(), normal).save(output, RecipeOutput.key(location(prefix)));
      if (longer != null) {
        BrewingRecipeBuilder.brewingMix(bottle, normal, Items.REDSTONE, longer).save(output, RecipeOutput.key(location(prefix + "_long")));
      }
      if (strong != null) {
        BrewingRecipeBuilder.brewingMix(bottle, normal, Items.GLOWSTONE_DUST, strong).save(output, RecipeOutput.key(location(prefix + "_strong")));
      }
    }
    for (PotionType type : PotionType.values()) {
      Holder<Potion> holder = potion.getHolderOrNull(type);
      if (holder != null) {
        String suffix = type == PotionType.NORMAL ? "" : "_" + type.name().toLowerCase(Locale.ROOT);
        BrewingRecipeBuilder.brewingContainerTransform(Items.POTION, holder, Items.GUNPOWDER, Items.SPLASH_POTION).save(output, RecipeOutput.key(location(folder + "to_splash" + suffix)));
        BrewingRecipeBuilder.brewingContainerTransform(Items.SPLASH_POTION, holder, Items.DRAGON_BREATH, Items.LINGERING_POTION).save(output, RecipeOutput.key(location(folder + "to_lingering" + suffix)));
      }
    }
  }
}
