package slimeknights.tconstruct.tools.data;

import net.minecraft.world.entity.EntityTypes;
import com.jaymostinkering.neo.common.crafting.Ingredients;
import com.mojang.serialization.Codec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.data.PackOutput;
import com.jaymostinkering.neo.data.recipes.RecipeOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import com.jaymostinkering.neo.common.Tags;
import com.jaymostinkering.neo.common.Tags.Fluids;
import com.jaymostinkering.neo.common.crafting.CompoundIngredient;
import com.jaymostinkering.neo.common.crafting.DifferenceIngredient;
import com.jaymostinkering.neo.common.crafting.IntersectionIngredient;
import com.jaymostinkering.neo.common.crafting.SizedIngredient;
import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.fluids.crafting.CompoundFluidIngredient;
import com.jaymostinkering.neo.fluids.crafting.FluidIngredient;
import com.jaymostinkering.neo.fluids.crafting.SizedFluidIngredient;
import slimeknights.mantle.data.predicate.IJsonPredicate;
import slimeknights.mantle.datagen.MantleTags;
import slimeknights.mantle.fluid.MantleFluids;
import slimeknights.mantle.recipe.condition.TagFilledCondition;
import slimeknights.mantle.recipe.helper.ItemOutput;
import slimeknights.mantle.recipe.ingredient.EntityIngredient;
import slimeknights.mantle.recipe.ingredient.item.FluidContainerIngredient;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.data.BaseRecipeProvider;
import slimeknights.tconstruct.common.data.FakeRegistryEntry;
import slimeknights.tconstruct.common.registration.object.GeodeItemObject.BudSize;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.gadgets.TinkerGadgets;
import slimeknights.tconstruct.gadgets.entity.FrameType;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.json.predicate.modifier.ModifierPredicate;
import slimeknights.tconstruct.library.json.predicate.modifier.SlotTypeModifierPredicate;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.recipe.FluidValues;
import slimeknights.tconstruct.library.recipe.casting.item.ItemCastingRecipeBuilder;
import slimeknights.tconstruct.library.recipe.casting.potion.PotionCastingRecipeBuilder;
import slimeknights.tconstruct.library.recipe.ingredient.MaterialIngredient;
import slimeknights.tconstruct.library.recipe.ingredient.NoContainerIngredient;
import slimeknights.tconstruct.library.recipe.ingredient.ToolHookIngredient;
import slimeknights.tconstruct.library.recipe.modifiers.adding.IncrementalModifierRecipeBuilder;
import slimeknights.tconstruct.library.recipe.modifiers.adding.ModifierRecipeBuilder;
import slimeknights.tconstruct.library.recipe.modifiers.adding.MultilevelIncrementalModifierRecipeBuilder;
import slimeknights.tconstruct.library.recipe.modifiers.adding.MultilevelModifierRecipeBuilder;
import slimeknights.tconstruct.library.recipe.modifiers.adding.OverslimeModifierRecipeBuilder;
import slimeknights.tconstruct.library.recipe.modifiers.adding.SwappableModifierRecipeBuilder;
import slimeknights.tconstruct.library.recipe.modifiers.adding.variant.SwappableDataComponent;
import slimeknights.tconstruct.library.recipe.modifiers.adding.variant.SwappableMaterial;
import slimeknights.tconstruct.library.recipe.modifiers.adding.variant.SwappableSlotType;
import slimeknights.tconstruct.library.recipe.modifiers.adding.variant.SwappableString;
import slimeknights.tconstruct.library.recipe.modifiers.severing.SeveringRecipeBuilder;
import slimeknights.tconstruct.library.recipe.tinkerstation.repairing.ModifierRepairRecipeBuilder;
import slimeknights.tconstruct.library.recipe.worktable.ModifierSetWorktableRecipeBuilder;
import slimeknights.tconstruct.library.tools.SlotType;
import slimeknights.tconstruct.library.tools.definition.module.ToolHooks;
import slimeknights.tconstruct.plugin.ModIds;
import slimeknights.tconstruct.shared.TinkerCommons;
import slimeknights.tconstruct.shared.TinkerMaterials;
import slimeknights.tconstruct.shared.block.SlimeType;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.tables.TinkerTables;
import slimeknights.tconstruct.tools.TinkerModifiers;
import slimeknights.tconstruct.tools.TinkerToolParts;
import slimeknights.tconstruct.tools.TinkerTools;
import slimeknights.tconstruct.tools.data.material.MaterialIds;
import slimeknights.tconstruct.tools.recipe.ArmorDyeingRecipe;
import slimeknights.tconstruct.tools.recipe.ArmorTrimRecipe;
import slimeknights.tconstruct.tools.recipe.BannerModifierRecipe;
import slimeknights.tconstruct.tools.recipe.EnchantmentConvertingRecipeBuilder;
import slimeknights.tconstruct.tools.recipe.ModifierRemovalRecipeBuilder;
import slimeknights.tconstruct.tools.recipe.ModifierSortingRecipeBuilder;
import slimeknights.tconstruct.tools.recipe.ToggleInteractionWorktableRecipeBuilder;
import slimeknights.tconstruct.tools.recipe.severing.MooshroomDemushroomingRecipe;
import slimeknights.tconstruct.tools.recipe.severing.PlayerBeheadingRecipe;
import slimeknights.tconstruct.tools.recipe.severing.SheepShearingRecipe;
import slimeknights.tconstruct.tools.recipe.severing.SnowGolemBeheadingRecipe;
import slimeknights.tconstruct.tools.recipe.severing.SpecialSeveringRecipeBuilder;
import slimeknights.tconstruct.world.TinkerHeadType;
import slimeknights.tconstruct.world.TinkerWorld;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

import static slimeknights.mantle.Mantle.COMMON;
import static slimeknights.tconstruct.library.recipe.melting.IMeltingRecipe.getTemperature;

public class ModifierRecipeProvider extends BaseRecipeProvider {
  public ModifierRecipeProvider(PackOutput packOutput, CompletableFuture<HolderLookup.Provider> registries) {
    super(packOutput, registries);
  }

  @Override
  public String getName() {
    return "Tinkers' Construct Modifier Recipes";
  }

  @Override
  protected void buildRecipes(RecipeOutput output, HolderLookup.Provider registries) {
    addItemRecipes(output);
    addModifierRecipes(output);
    addTextureRecipes(output);
    addHeadRecipes(output);
  }

  private void addItemRecipes(RecipeOutput consumer) {
    String folder = "tools/modifiers/";

    // durability reinforcements, use obsidian
    ItemCastingRecipeBuilder.tableRecipe(TinkerModifiers.emeraldReinforcement)
                            .setFluidAndTime(TinkerFluids.moltenEmerald, FluidValues.GEM_SHARD)
                            .setCast(TinkerCommons.obsidianPane, true)
                            .save(consumer, prefix(TinkerModifiers.emeraldReinforcement, folder));
    ItemCastingRecipeBuilder.tableRecipe(TinkerModifiers.slimesteelReinforcement)
                            .setFluidAndTime(TinkerFluids.moltenSlimesteel, FluidValues.NUGGET * 3)
                            .setCast(TinkerCommons.obsidianPane, true)
                            .save(consumer, prefix(TinkerModifiers.slimesteelReinforcement, folder));
    // protection reinforcements, use patterns
    ItemCastingRecipeBuilder.tableRecipe(TinkerModifiers.ironReinforcement)
                            .setFluidAndTime(TinkerFluids.moltenIron, FluidValues.INGOT)
                            .setCast(TinkerTables.pattern, true)
                            .save(consumer, prefix(TinkerModifiers.ironReinforcement, folder));
    ItemCastingRecipeBuilder.tableRecipe(TinkerModifiers.searedReinforcement)
                            .setFluid(new SizedFluidIngredient(CompoundFluidIngredient.of(TinkerFluids.searedStone.ingredient(), TinkerFluids.scorchedStone.ingredient()), FluidValues.BRICK))
                            .setCoolingTime(getTemperature(TinkerFluids.searedStone), FluidValues.BRICK)
                            .setCast(TinkerTables.pattern, true)
                            .save(consumer, prefix(TinkerModifiers.searedReinforcement, folder));
    ItemCastingRecipeBuilder.tableRecipe(TinkerModifiers.goldReinforcement)
                            .setFluidAndTime(TinkerFluids.moltenGold, FluidValues.INGOT)
                            .setCast(TinkerTables.pattern, true)
                            .save(consumer, prefix(TinkerModifiers.goldReinforcement, folder));
    ItemCastingRecipeBuilder.tableRecipe(TinkerModifiers.obsidianReinforcement)
                            .setFluidAndTime(TinkerFluids.moltenObsidian, FluidValues.GLASS_BLOCK)
                            .setCast(TinkerTables.pattern, true)
                            .save(consumer, prefix(TinkerModifiers.obsidianReinforcement, folder));
    ItemCastingRecipeBuilder.tableRecipe(TinkerModifiers.cobaltReinforcement)
                            .setFluidAndTime(TinkerFluids.moltenCobalt, FluidValues.INGOT)
                            .setCast(TinkerTables.pattern, true)
                            .save(consumer, prefix(TinkerModifiers.cobaltReinforcement, folder));

    // jeweled apple
    ItemCastingRecipeBuilder.tableRecipe(TinkerCommons.jeweledApple)
                            .setFluidAndTime(TinkerFluids.moltenDiamond, FluidValues.GEM * 2)
                            .setCast(Items.APPLE, true)
                            .save(consumer, prefix(TinkerCommons.jeweledApple, folder));

    // silky cloth
    ItemCastingRecipeBuilder.tableRecipe(TinkerModifiers.silkyCloth)
                            .setCast(Items.COBWEB, true)
                            .setFluidAndTime(TinkerFluids.moltenRoseGold, FluidValues.INGOT)
                            .save(consumer, prefix(TinkerModifiers.silkyCloth, folder));

    // modifier repair
    // pig iron - from bacon
    ModifierRepairRecipeBuilder.repair(ModifierIds.tasty, Ingredient.of(TinkerCommons.bacon), 25)
      .buildCraftingTable(consumer, wrap(ModifierIds.tasty, folder, "_crafting_table"))
      .save(consumer, prefix(ModifierIds.tasty, folder));
  }

  private void addModifierRecipes(RecipeOutput output) {
    // modifiers
    String upgradeFolder = "tools/modifiers/upgrade/";
    String abilityFolder = "tools/modifiers/ability/";
    String slotlessFolder = "tools/modifiers/slotless/";
    String defenseFolder = "tools/modifiers/defense/";
    String compatFolder = "tools/modifiers/compat/";
    String worktableFolder = "tools/modifiers/worktable/";
    // salvage
    String salvageFolder = "tools/modifiers/salvage/";
    String upgradeSalvage = salvageFolder + "upgrade/";
    String abilitySalvage = salvageFolder + "ability/";
    String defenseSalvage = salvageFolder + "defense/";
    String compatSalvage = salvageFolder + "compat/";

    /*
     * durability
     */
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.reinforced)
                         .input(TinkerModifiers.emeraldReinforcement, 1, 4)
                         .setMaxLevel(5) // max 75% resistant to damage
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(TinkerTags.Items.DURABILITY)
                         .saveSalvage(output, prefix(ModifierIds.reinforced, upgradeSalvage))
                         .save(output, prefix(ModifierIds.reinforced, upgradeFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.overforced)
                                    .input(TinkerModifiers.slimesteelReinforcement, 1, 4)
                                    .setMaxLevel(5) // +250 capacity
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .setTools(TinkerTags.Items.DURABILITY)
                                    .saveSalvage(output, prefix(ModifierIds.overforced, upgradeSalvage))
                                    .save(output, prefix(ModifierIds.overforced, upgradeFolder));
    // gems are special, I'd like them to be useful on all types of tools
    ModifierRecipeBuilder.modifier(ModifierIds.emerald)
                         .setTools(TinkerTags.Items.DURABILITY)
                         .input(Tags.Items.GEMS_EMERALD)
                         .setMaxLevel(1)
                         .setSlots(SlotType.UPGRADE, 1)
                         .saveSalvage(output, prefix(ModifierIds.emerald, upgradeSalvage))
                         .save(output, prefix(ModifierIds.emerald, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.diamond)
                         .setTools(TinkerTags.Items.DURABILITY)
                         .input(Tags.Items.GEMS_DIAMOND)
                         .setMaxLevel(1)
                         .setSlots(SlotType.UPGRADE, 1)
                         .saveSalvage(output, prefix(ModifierIds.diamond, upgradeSalvage))
                         .save(output, prefix(ModifierIds.diamond, upgradeFolder));
    Ingredient multiuse = DifferenceIngredient.of(Ingredients.of(TinkerTags.Items.MODIFIABLE), Ingredients.of(TinkerTags.Items.SINGLE_USE));
    ModifierRecipeBuilder.modifier(ModifierIds.worldbound)
      .setTools(multiuse)
      .input(TinkerTags.Items.INGOTS_NETHERITE_SCRAP)
      .setMaxLevel(1)
      .save(output, prefix(ModifierIds.worldbound, slotlessFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.soulbound)
      .setTools(multiuse)
      .input(Items.ECHO_SHARD)
      .setSlots(SlotType.UPGRADE, 1)
      .setMaxLevel(1)
      .saveSalvage(output, prefix(ModifierIds.soulbound, upgradeSalvage))
      .save(output, prefix(ModifierIds.soulbound, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.soulbound)
      .setTools(TinkerTags.Items.SINGLE_USE)
      .input(Items.SCULK_VEIN)
      .setMaxLevel(1)
      .save(output, wrap(ModifierIds.soulbound, slotlessFolder, "_ammo"));
    ModifierRecipeBuilder.modifier(ModifierIds.netherite)
                         .setTools(TinkerTags.Items.DURABILITY)
                         .input(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE)
                         .input(Tags.Items.INGOTS_NETHERITE)
                         .setMaxLevel(1)
                         .setSlots(SlotType.UPGRADE, 1)
                         .saveSalvage(output, prefix(ModifierIds.netherite, upgradeSalvage))
                         .save(output, prefix(ModifierIds.netherite, upgradeFolder));

    // overslime
    Ingredient overslimeTools = Ingredients.of(TinkerTags.Items.DURABILITY);
    for (SlimeType type : SlimeType.values()) {
      int amount;
      switch (type) {
        // earth is common and easy to get
        case EARTH -> amount = 20;
        // sky is tinkers specialty
        case SKY -> amount = 50;
        // ichor is hard to farm but easier to find, plus you'd probably rather it for fuel
        case ICHOR -> amount = 60;
        // ender is late game
        case ENDER -> amount = 80;
        // unhandled -> update
        default -> {
          continue;
        }
      }
      String name = type.getSerializedName();
      // ball and bottle - base amount
      OverslimeModifierRecipeBuilder.modifier(TinkerCommons.slimeball.get(type), amount)
        .setTools(overslimeTools)
        .save(output, location(slotlessFolder + "overslime/" + name + "_ball"));
      OverslimeModifierRecipeBuilder.modifier(TinkerFluids.slimeBottle.get(type), amount)
        .saveCrafting(output, location(slotlessFolder + "overslime/" + name + "_bottle_crafting_table"))
        .save(output, location(slotlessFolder + "overslime/" + name + "_bottle"));
      // congealed: 4x
      OverslimeModifierRecipeBuilder.modifier(TinkerWorld.congealedSlime.get(type), amount * 4)
        .setTools(overslimeTools)
        .save(output, location(slotlessFolder + "overslime/" + name + "_congealed"));
      // block: 9x
      OverslimeModifierRecipeBuilder.modifier(TinkerWorld.slime.get(type), amount * 9)
        .setTools(overslimeTools)
        .save(output, location(slotlessFolder + "overslime/" + name + "_block"));
    }

    /*
     * general effects
     */
    ModifierRecipeBuilder.modifier(ModifierIds.experienced)
                         .input(Items.EXPERIENCE_BOTTLE)
                         .input(Items.EXPERIENCE_BOTTLE)
                         .input(Items.EXPERIENCE_BOTTLE)
                         .setMaxLevel(5) // max +250%
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(ingredientFromTags(TinkerTags.Items.MELEE, TinkerTags.Items.HARVEST, TinkerTags.Items.LAUNCHERS, TinkerTags.Items.LEGGINGS))
                         .saveSalvage(output, prefix(ModifierIds.experienced, upgradeSalvage))
                         .save(output, prefix(ModifierIds.experienced, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.magnetic)
                         .input(Items.COMPASS)
                         .setMaxLevel(5)
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(ingredientFromTags(TinkerTags.Items.MELEE_WEAPON, TinkerTags.Items.HARVEST))
                         .save(output, prefix(ModifierIds.magnetic, upgradeFolder));
    // armor has a max level of 1 per piece, so 4 total
    ModifierRecipeBuilder.modifier(ModifierIds.magnetic)
                         .input(Items.COMPASS)
                         .setMaxLevel(1)
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(TinkerTags.Items.WORN_ARMOR) // TODO: reconsider for shields
                         .save(output, wrap(ModifierIds.magnetic, upgradeFolder, "_armor"));
    // salvage supports either
    ModifierRecipeBuilder.modifier(ModifierIds.magnetic)
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(ingredientFromTags(TinkerTags.Items.MELEE_WEAPON, TinkerTags.Items.HARVEST, TinkerTags.Items.WORN_ARMOR))
                         .saveSalvage(output, prefix(ModifierIds.magnetic, upgradeSalvage));
    ModifierRecipeBuilder.modifier(ModifierIds.shiny)
                         .input(Ingredient.of(Items.ENCHANTED_GOLDEN_APPLE, Items.NETHER_STAR))
                         .setMaxLevel(1)
                         .save(output, prefix(ModifierIds.shiny, slotlessFolder));
    Ingredient sighted = ingredientFromTags(TinkerTags.Items.HELD, TinkerTags.Items.ARMOR);
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.farsighted)
                                    .setTools(sighted)
                                    .input(Tags.Items.CROPS_CARROT, 1, 45)
                                    .save(output, prefix(ModifierIds.farsighted, slotlessFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.nearsighted)
                                    .setTools(sighted)
                                    .input(Items.INK_SAC, 1, 45)
                                    .save(output, prefix(ModifierIds.nearsighted, slotlessFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.offhanded)
                         .setTools(TinkerTags.Items.INTERACTABLE_CHARGE_MODIFIER)
                         .input(Items.LEATHER)
                         .input(Items.FIRE_CHARGE)
                         .input(SlimeType.ICHOR.getSlimeballTag())
                         .setMaxLevel(2)
                         .save(output, prefix(ModifierIds.offhanded, slotlessFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.blunted)
      .setTools(TinkerTags.Items.INTERACTABLE_LEFT)
      .input(Items.HONEYCOMB)
      .input(Items.FEATHER)
      .input(Items.HONEYCOMB)
      .setMaxLevel(1).checkTraitLevel()
      .save(output, prefix(ModifierIds.blunted, slotlessFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.smelting)
      .setTools(ingredientFromTags(TinkerTags.Items.INTERACTABLE, TinkerTags.Items.WORN_ARMOR))
      .input(Blocks.CAMPFIRE)
      .setSlots(SlotType.UPGRADE, 1)
      .setMaxLevel(4)
      .saveSalvage(output, prefix(ModifierIds.smelting, upgradeSalvage))
      .save(output, prefix(ModifierIds.smelting, upgradeFolder));

    /*
     * Speed
     */

    // haste can use redstone or blocks
    hasteRecipes(output, ModifierIds.haste, ingredientFromTags(TinkerTags.Items.HARVEST, TinkerTags.Items.CHESTPLATES), 5, upgradeFolder, upgradeSalvage);
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.blasting)
                                    .setTools(TinkerTags.Items.STONE_HARVEST)
                                    .input(Tags.Items.GUNPOWDERS, 1, 20)
                                    .setMaxLevel(5) // +50 mining speed at max, conditionally
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.blasting, upgradeSalvage))
                                    .save(output, prefix(ModifierIds.blasting, upgradeFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.hydraulic)
                                    .setTools(TinkerTags.Items.HARVEST)
                                    .input(Items.PRISMARINE_SHARD, 1, 36)
                                    .setMaxLevel(5)
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.hydraulic, upgradeSalvage))
                                    .save(output, wrap(ModifierIds.hydraulic, upgradeFolder, "_from_shard"));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.hydraulic)
                                    .setTools(TinkerTags.Items.HARVEST)
                                    .input(Blocks.PRISMARINE, 4, 36)
                                    .leftover(Items.PRISMARINE_SHARD)
                                    .setMaxLevel(5)
                                    .disallowCrystal()
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .save(output, wrap(ModifierIds.hydraulic, upgradeFolder, "_from_block"));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.hydraulic)
                                    .setTools(TinkerTags.Items.HARVEST)
                                    .input(Blocks.PRISMARINE_BRICKS, 9, 36)
                                    .leftover(Items.PRISMARINE_SHARD)
                                    .setMaxLevel(5)
                                    .disallowCrystal()
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .save(output, wrap(ModifierIds.hydraulic, upgradeFolder, "_from_bricks"));
    IncrementalModifierRecipeBuilder lightspeed = IncrementalModifierRecipeBuilder.modifier(ModifierIds.lightspeed)
      .input(Tags.Items.DUSTS_GLOWSTONE, 1, 64)
      .setMaxLevel(5) // +45 mining speed at max, conditionally
      .setSlots(SlotType.UPGRADE, 1)
      .setTools(ingredientFromTags(TinkerTags.Items.HARVEST, TinkerTags.Items.BOOTS))
      .saveSalvage(output, prefix(ModifierIds.lightspeed, upgradeSalvage));
    lightspeed
      .setTools(TinkerTags.Items.HARVEST)
      .save(output, wrap(ModifierIds.lightspeed, upgradeFolder, "_harvest_from_dust"));
    lightspeed
      .setMaxLevel(3) // 27% running speed at max, conditionally
      .setTools(TinkerTags.Items.BOOTS)
      .save(output, wrap(ModifierIds.lightspeed, upgradeFolder, "_boots_from_dust"));
    lightspeed = IncrementalModifierRecipeBuilder.modifier(ModifierIds.lightspeed)
      .input(Blocks.GLOWSTONE, 4, 64)
      .leftover(Items.GLOWSTONE_DUST)
      .disallowCrystal()
      .setSlots(SlotType.UPGRADE, 1);
    lightspeed
      .setMaxLevel(5)
      .setTools(TinkerTags.Items.HARVEST)
      .save(output, wrap(ModifierIds.lightspeed, upgradeFolder, "_harvest_from_block"));
    lightspeed
      .setMaxLevel(3)
      .setTools(TinkerTags.Items.BOOTS)
      .save(output, wrap(ModifierIds.lightspeed, upgradeFolder, "_boots_from_block"));

    /*
     * weapon
     */
    ModifierRecipeBuilder.modifier(ModifierIds.knockback)
                         .input(Items.PISTON)
                         .input(TinkerWorld.slime.get(SlimeType.EARTH))
                         .setMaxLevel(3) // max +2.5 knockback points (knockback 5) (whatever that number means in vanilla)
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(ingredientFromTags(TinkerTags.Items.MELEE, TinkerTags.Items.CHESTPLATES))
                         .saveSalvage(output, prefix(ModifierIds.knockback, upgradeSalvage))
                         .save(output, prefix(ModifierIds.knockback, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.padded)
                         .input(Items.LEATHER)
                         .input(ItemTags.WOOL)
                         .input(Items.LEATHER)
                         .setMaxLevel(3) // max 12.5% knockback, or 6.25% on the dagger
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(TinkerTags.Items.MELEE)
                         .saveSalvage(output, prefix(ModifierIds.padded, upgradeSalvage))
                         .save(output, prefix(ModifierIds.padded, upgradeFolder));
    ModifierRecipeBuilder.modifier(TinkerModifiers.severing)
                         .input(TinkerTags.Items.WITHER_BONES)
                         .input(Items.LIGHTNING_ROD.weathering().unaffected())
                         .input(TinkerTags.Items.WITHER_BONES)
                         .input(Items.TNT)
                         .setMaxLevel(3) // max +25% head drop chance, combine with +15% chance from luck
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(ingredientFromTags(TinkerTags.Items.MELEE, TinkerTags.Items.LAUNCHERS))
                         .saveSalvage(output, prefix(TinkerModifiers.severing, upgradeSalvage))
                         .save(output, prefix(TinkerModifiers.severing, upgradeFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.fiery)
                                    .setTools(ingredientFromTags(TinkerTags.Items.MELEE, TinkerTags.Items.BOWS, TinkerTags.Items.FISHING_RODS, TinkerTags.Items.WORN_ARMOR, TinkerTags.Items.SHIELDS))
                                    .input(Items.BLAZE_POWDER, 1, 25)
                                    .setMaxLevel(5) // +25 seconds fire damage
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.fiery, upgradeSalvage))
                                    .save(output, prefix(ModifierIds.fiery, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.necrotic)
                         .input(TinkerTags.Items.WITHER_BONES)
                         .input(TinkerWorld.congealedSlime.get(SlimeType.ICHOR))
                         .input(Items.GHAST_TEAR)
                         .setMaxLevel(5) // +50% chance of heal, combine with +40% from traits for +90% total
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(ingredientFromTags(TinkerTags.Items.MELEE, TinkerTags.Items.BOWS, TinkerTags.Items.FISHING_RODS))
                         .saveSalvage(output, prefix(ModifierIds.necrotic, upgradeSalvage))
                         .save(output, prefix(ModifierIds.necrotic, upgradeFolder));

    /*
     * damage boost
     */
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.pierce)
                                    .setTools(ingredientFromTags(TinkerTags.Items.MELEE, TinkerTags.Items.LAUNCHERS))
                                    .input(TinkerGadgets.punji, 1, 10)
                                    .setMaxLevel(3) // +3 pierce, +1.5 damage
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.pierce, upgradeSalvage))
                                    .save(output, prefix(ModifierIds.pierce, upgradeFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.smite)
                                    .setTools(TinkerTags.Items.MELEE)
                                    .input(Items.GLISTERING_MELON_SLICE, 1, 5)
                                    .setMaxLevel(5) // +12.5 undead damage
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.smite, upgradeSalvage))
                                    .save(output, prefix(ModifierIds.smite, upgradeFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.baneOfSssss)
                                    .setTools(TinkerTags.Items.MELEE)
                                    .input(Items.FERMENTED_SPIDER_EYE, 1, 15)
                                    .setMaxLevel(5) // +12.5 spider damage
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.baneOfSssss, upgradeSalvage))
                                    .save(output, prefix(ModifierIds.baneOfSssss, upgradeFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.antiaquatic)
                                    .setTools(TinkerTags.Items.MELEE)
                                    .input(Items.PUFFERFISH, 1, 5)
                                    .setMaxLevel(5) // +12.5 fish damage
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.antiaquatic, upgradeSalvage))
                                    .save(output, prefix(ModifierIds.antiaquatic, upgradeFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.cooling)
                                    .setTools(TinkerTags.Items.MELEE)
                                    .input(Items.PRISMARINE_CRYSTALS, 1, 25)
                                    .setMaxLevel(5) // +10 fire mob damage
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.cooling, upgradeSalvage))
                                    .save(output, prefix(ModifierIds.cooling, upgradeFolder));
    // killager uses both types of lapis
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.killager)
                                    .setTools(TinkerTags.Items.MELEE)
                                    .input(Tags.Items.GEMS_LAPIS, 1, 45)
                                    .setMaxLevel(5) // +12.5 illager damage
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.killager, upgradeSalvage))
                                    .save(output, wrap(ModifierIds.killager, upgradeFolder, "_from_dust"));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.killager)
                                    .setTools(TinkerTags.Items.MELEE)
                                    .input(Tags.Items.STORAGE_BLOCKS_LAPIS, 9, 45)
                                    .setMaxLevel(5) // +12.5 illager damage
                                    .disallowCrystal()
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .save(output, wrap(ModifierIds.killager, upgradeFolder, "_from_block"));
    // sharpness can use shards or blocks
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.sharpness)
                                    .setTools(TinkerTags.Items.MELEE)
                                    .input(Tags.Items.GEMS_QUARTZ, 1, 36)
                                    .setMaxLevel(5) // +5 damage
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.sharpness, upgradeSalvage))
                                    .save(output, wrap(ModifierIds.sharpness, upgradeFolder, "_from_shard"));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.sharpness)
                                    .setTools(TinkerTags.Items.MELEE)
                                    .input(Blocks.QUARTZ_BLOCK, 4, 36)
                                    .leftover(Items.QUARTZ)
                                    .setMaxLevel(5)
                                    .disallowCrystal()
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .save(output, wrap(ModifierIds.sharpness, upgradeFolder, "_from_block"));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.sweeping)
                                    .setTools(TinkerTags.Items.SWORD)
                                    .input(Blocks.IRON_CHAIN, 1, 5) // 5% per chain, costing 55 nuggets, or just above 6 ingots
                                    .setMaxLevel(3) // goes 25%, 50%, 75%
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.sweeping, upgradeSalvage))
                                    .save(output, prefix(ModifierIds.sweeping, upgradeFolder));
    // swiftstrike works on blocks too, we are nice
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.swiftstrike)
                                    .setTools(TinkerTags.Items.MELEE_WEAPON)
                                    .input(Items.AMETHYST_SHARD, 1, 72)
                                    .setMaxLevel(5)
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.swiftstrike, upgradeSalvage))
                                    .save(output, wrap(ModifierIds.swiftstrike, upgradeFolder, "_from_shard"));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.swiftstrike)
                                    .setTools(TinkerTags.Items.MELEE_WEAPON)
                                    .input(Blocks.AMETHYST_BLOCK, 4, 72)
                                    .leftover(new ItemStack(Items.AMETHYST_SHARD))
                                    .setMaxLevel(5)
                                    .disallowCrystal()
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .save(output, wrap(ModifierIds.swiftstrike, upgradeFolder, "_from_block"));

    /*
     * ranged
     */
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.power)
      .setTools(TinkerTags.Items.RANGED_POWER)
      .input(TinkerWorld.ichorGeode.asItem(), 1, 72)
      .setSlots(SlotType.UPGRADE, 1)
      .setMaxLevel(5)
      .saveSalvage(output, prefix(ModifierIds.power, upgradeSalvage))
      .save(output, prefix(ModifierIds.power, upgradeFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.quickCharge)
      .setTools(TinkerTags.Items.RANGED_QUICK_CHARGE)
      .input(Items.MAGMA_CREAM, 1, 5)
      .setMaxLevel(4)
      .setSlots(SlotType.UPGRADE, 1)
      .saveSalvage(output, prefix(ModifierIds.quickCharge, upgradeSalvage))
      .save(output, prefix(ModifierIds.quickCharge, upgradeFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.trueshot)
                                    .input(Items.TARGET, 1, 10)
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .setMaxLevel(3)
                                    .setTools(TinkerTags.Items.RANGED)
                                    .saveSalvage(output, prefix(ModifierIds.trueshot, upgradeSalvage))
                                    .save(output, prefix(ModifierIds.trueshot, upgradeFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.blindshot)
                                    .input(Items.DIRT, 1, 10)
                                    .setTools(TinkerTags.Items.RANGED)
                                    .save(output, prefix(ModifierIds.blindshot, slotlessFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.punch)
                         .input(Items.PISTON)
                         .input(TinkerWorld.slime.get(SlimeType.SKY))
                         .setMaxLevel(3) // vanilla caps at 2, we want to go a bit beyond that, but it becomes broken too high on fishing rods
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(TinkerTags.Items.LAUNCHERS)
                         .saveSalvage(output, prefix(ModifierIds.punch, upgradeSalvage))
                         .save(output, prefix(ModifierIds.punch, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.arrowPierce)
                         .input(Items.POINTED_DRIPSTONE)
                         .input(Items.POINTED_DRIPSTONE)
                         .input(Items.POINTED_DRIPSTONE)
                         .setMaxLevel(4) // same max as vanilla
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(TinkerTags.Items.BOWS) // salvage for old recipe
                         .saveSalvage(output, prefix(ModifierIds.arrowPierce, upgradeSalvage))
                         .setTools(TinkerTags.Items.CROSSBOWS)
                         .save(output, prefix(ModifierIds.arrowPierce, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.bounce)
      .input(Items.PISTON)
      .input(TinkerWorld.slime.get(SlimeType.ICHOR))
      .setMaxLevel(3) // 7 bounces is more than you will ever need
      .setSlots(SlotType.UPGRADE, 1)
      .setTools(TinkerTags.Items.RANGED_BOUNCE)
      .saveSalvage(output, prefix(ModifierIds.bounce, upgradeSalvage))
      .save(output, prefix(ModifierIds.bounce, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.freezing)
                         .input(Items.POWDER_SNOW_BUCKET)
                         .setMaxLevel(3)
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(ingredientFromTags(TinkerTags.Items.MELEE, TinkerTags.Items.BOWS, TinkerTags.Items.FISHING_RODS, TinkerTags.Items.WORN_ARMOR, TinkerTags.Items.SHIELDS))
                         .saveSalvage(output, prefix(ModifierIds.freezing, upgradeSalvage))
                         .save(output, prefix(ModifierIds.freezing, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.bulkQuiver)
                         .input(Items.LEATHER)
                         .input(TinkerWorld.skySlimeVine)
                         .input(Items.LEATHER)
                         .input(TinkerWorld.skySlimeVine)
                         .input(TinkerWorld.skySlimeVine)
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(TinkerTags.Items.BOWS)
                         .saveSalvage(output, prefix(ModifierIds.bulkQuiver, abilitySalvage))
                         .save(output, prefix(ModifierIds.bulkQuiver, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.trickQuiver)
                         .input(TinkerModifiers.silkyCloth)
                         .input(TinkerWorld.skySlimeVine)
                         .input(TinkerModifiers.silkyCloth)
                         .input(TinkerWorld.skySlimeVine)
                         .input(TinkerWorld.skySlimeVine)
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(TinkerTags.Items.BOWS)
                         .saveSalvage(output, prefix(ModifierIds.trickQuiver, abilitySalvage))
                         .setTools(IntersectionIngredient.of(Ingredients.of(TinkerTags.Items.BOWS), Ingredients.of(TinkerTags.Items.INTERACTABLE)))
                         .save(output, prefix(ModifierIds.trickQuiver, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.sliver)
      .input(TinkerModifiers.silkyCloth)
      .input(TinkerWorld.skySlimeVine)
      .input(TinkerModifiers.silkyCloth)
      .input(TinkerWorld.skySlimeVine)
      .input(TinkerWorld.skySlimeVine)
      .setSlots(SlotType.ABILITY, 1)
      .setTools(Ingredients.of(TinkerTags.Items.STAFFS))
      .saveSalvage(output, prefix(ModifierIds.sliver, abilitySalvage))
      .save(output, prefix(ModifierIds.sliver, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.ballista)
      .input(TinkerMaterials.hepatizon.getIngotTag())
      .input(Items.IRON_CHAIN)
      .input(TinkerMaterials.hepatizon.getIngotTag())
      .setSlots(SlotType.ABILITY, 1)
      .setMaxLevel(1).checkTraitLevel()
      .setTools(TinkerTags.Items.BALLISTAS)
      .saveSalvage(output, prefix(ModifierIds.ballista, abilitySalvage))
      .save(output, prefix(ModifierIds.ballista, abilityFolder));
    BiConsumer<ItemLike,String> crystalshotRecipe = (item, variant) ->
      SwappableModifierRecipeBuilder.modifier(ModifierIds.crystalshot, new SwappableString(variant))
                                    .input(item)
                                    .input(Items.BLAZE_ROD)
                                    .input(item)
                                    .input(TinkerMaterials.manyullyn.getIngotTag())
                                    .input(TinkerMaterials.manyullyn.getIngotTag())
                                    .setTools(TinkerTags.Items.BOWS)
                                    .setSlots(SlotType.ABILITY, 1)
                                    .save(output, wrap(ModifierIds.crystalshot, abilityFolder, "_" + variant));
    crystalshotRecipe.accept(Items.AMETHYST_CLUSTER, "amethyst");
    crystalshotRecipe.accept(TinkerWorld.earthGeode.getBud(BudSize.CLUSTER), "earthslime");
    crystalshotRecipe.accept(TinkerWorld.skyGeode.getBud(BudSize.CLUSTER), "skyslime");
    crystalshotRecipe.accept(TinkerWorld.ichorGeode.getBud(BudSize.CLUSTER), "ichor");
    crystalshotRecipe.accept(TinkerWorld.enderGeode.getBud(BudSize.CLUSTER), "enderslime");
    crystalshotRecipe.accept(Items.NETHER_QUARTZ_ORE, "quartz");
    SwappableModifierRecipeBuilder.modifier(ModifierIds.crystalshot, new SwappableString("random"))
                                  .input(Ingredient.of(TinkerWorld.earthGeode.getBud(BudSize.CLUSTER), TinkerWorld.skyGeode.getBud(BudSize.CLUSTER)))
                                  .input(Ingredient.of(Items.AMETHYST_CLUSTER, Items.NETHER_QUARTZ_ORE))
                                  .input(Ingredient.of(TinkerWorld.ichorGeode.getBud(BudSize.CLUSTER), TinkerWorld.enderGeode.getBud(BudSize.CLUSTER)))
                                  .input(TinkerMaterials.manyullyn.getIngotTag())
                                  .input(TinkerMaterials.manyullyn.getIngotTag())
                                  .setTools(TinkerTags.Items.BOWS)
                                  .setSlots(SlotType.ABILITY, 1)
                                  .allowCrystal() // random is the coolest, and happens to be the easiest to enable
                                  .save(output, wrap(ModifierIds.crystalshot, abilityFolder, "_random"));
    ModifierRecipeBuilder.modifier(ModifierIds.crystalshot)
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(TinkerTags.Items.BOWS)
                         .saveSalvage(output, prefix(ModifierIds.crystalshot, abilitySalvage));
    ModifierRecipeBuilder.modifier(ModifierIds.barebow)
      .setTools(TinkerTags.Items.BOWS)
      .input(Tags.Items.STRINGS)
      .input(Tags.Items.RODS_WOODEN)
      .input(Tags.Items.STRINGS)
      .setMaxLevel(1)
      .save(output, prefix(ModifierIds.barebow, slotlessFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.multishot)
                         .input(Items.PISTON)
                         .input(TinkerMaterials.steel.getIngotTag())
                         .input(Items.PISTON)
                         .input(SlimeType.ICHOR.getSlimeballTag())
                         .input(SlimeType.ICHOR.getSlimeballTag())
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(TinkerTags.Items.BOWS) // allow salvaging multishot from an older bow
                         .saveSalvage(output, prefix(ModifierIds.multishot, abilitySalvage))
                         .setTools(TinkerTags.Items.CROSSBOWS) // crossbow exclusive now
                         .save(output, prefix(ModifierIds.multishot, abilityFolder));
    ModifierRecipeBuilder.modifier(TinkerModifiers.sinistral)
                         .input(TinkerMaterials.slimesteel.getIngotTag())
                         .input(Items.NAUTILUS_SHELL)
                         .input(TinkerMaterials.slimesteel.getIngotTag())
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(IntersectionIngredient.of(Ingredients.of(TinkerTags.Items.CROSSBOWS), Ingredients.of(TinkerTags.Items.INTERACTABLE_LEFT))) // this is the same recipes as dual wielding, but crossbows do not interact on left
                         .saveSalvage(output, prefix(TinkerModifiers.sinistral, upgradeSalvage))
                         .save(output, prefix(TinkerModifiers.sinistral, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.scope)
      .setTools(TinkerTags.Items.INTERACTABLE_CHARGE)
      .input(Items.SUGAR)
      .input(Items.SPYGLASS)
      .input(Items.SUGAR)
      .setSlots(SlotType.UPGRADE, 1)
      .setMaxLevel(1).checkTraitLevel()
      .saveSalvage(output, prefix(ModifierIds.scope, upgradeSalvage))
      .save(output, prefix(ModifierIds.scope, upgradeFolder));

    // fishing
    ModifierRecipeBuilder.modifier(ModifierIds.lure)
      .setTools(TinkerTags.Items.FISHING_RODS)
      .input(TinkerCommons.cheeseIngot)
      .input(TinkerCommons.cheeseIngot)
      .input(TinkerCommons.cheeseIngot)
      .setSlots(SlotType.UPGRADE, 1)
      .setMaxLevel(3)
      .saveSalvage(output, prefix(ModifierIds.lure, upgradeSalvage))
      .save(output, prefix(ModifierIds.lure, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.grapple)
      .setTools(TinkerTags.Items.FISHING_RODS)
      .input(Items.IRON_CHAIN)
      .input(Items.IRON_CHAIN)
      .input(TinkerMaterials.slimesteel.getIngotTag())
      .setSlots(SlotType.ABILITY, 1)
      .setMaxLevel(1).checkTraitLevel()
      .saveSalvage(output, prefix(ModifierIds.grapple, abilitySalvage))
      .save(output, prefix(ModifierIds.grapple, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.drillAttack)
      // allow on anything that might get springing, flinging, or grapple
      .setTools(ingredientFromTags(TinkerTags.Items.INTERACTABLE_CHARGE, TinkerTags.Items.FISHING_RODS))
      .input(TinkerMaterials.blazingBone)
      .input(Items.POINTED_DRIPSTONE)
      .input(TinkerMaterials.blazingBone)
      .setSlots(SlotType.ABILITY, 1)
      .setMaxLevel(1).checkTraitLevel()
      .saveSalvage(output, prefix(ModifierIds.drillAttack, abilitySalvage))
      .save(output, prefix(ModifierIds.drillAttack, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.collecting)
      .setTools(TinkerTags.Items.FISHING_RODS)
      .input(Blocks.HOPPER)
      .setSlots(SlotType.UPGRADE, 1)
      .setMaxLevel(1).checkTraitLevel()
      .saveSalvage(output, prefix(ModifierIds.collecting, upgradeSalvage))
      .save(output, prefix(ModifierIds.collecting, upgradeFolder));

    // throwing
    Ingredient bowLimb = MaterialIngredient.of(TinkerToolParts.bowLimb.get());
    ModifierRecipeBuilder.modifier(ModifierIds.throwing)
      .setTools(IntersectionIngredient.of(
        Ingredients.of(TinkerTags.Items.DURABILITY),
        Ingredients.of(TinkerTags.Items.INTERACTABLE_CHARGE),
        ingredientFromTags(TinkerTags.Items.MELEE_WEAPON, TinkerTags.Items.HARVEST)
      ))
      .input(bowLimb)
      .input(TinkerMaterials.cinderslime.getIngotTag())
      .input(MaterialIngredient.of(TinkerToolParts.bowGrip.get()))
      .setSlots(SlotType.ABILITY, 1)
      .setMaxLevel(1).checkTraitLevel()
      .saveSalvage(output, prefix(ModifierIds.throwing, abilitySalvage))
      .save(output, prefix(ModifierIds.throwing, abilityFolder));
    MultilevelModifierRecipeBuilder.modifier(ModifierIds.returning)
      .setTools(ingredientFromTags(TinkerTags.Items.MELEE_WEAPON, TinkerTags.Items.HARVEST))
      .input(Items.ENDER_PEARL)
      .input(Items.CLOCK)
      .input(Items.ENDER_PEARL)
      .addLevel(SlotType.ABILITY, 1, 1)
      .addLevelRange(SlotType.UPGRADE, 1, 2, 4)
      .checkTraitLevel()
      .saveSalvage(output, prefix(ModifierIds.returning, abilitySalvage))
      .save(output, prefix(ModifierIds.returning, abilityFolder));

    /*
     * armor
     */
    // protection
    // all held tools can receive defense slots, so give them something to use it for
    Ingredient protectableTools = ingredientFromTags(TinkerTags.Items.ARMOR, TinkerTags.Items.HELD);
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.meleeProtection)
                                    .input(TinkerModifiers.cobaltReinforcement, 1, 5)
                                    .setSlots(SlotType.DEFENSE, 1)
                                    .setTools(protectableTools)
                                    .saveSalvage(output, prefix(ModifierIds.meleeProtection, defenseSalvage))
                                    .save(output, prefix(ModifierIds.meleeProtection, defenseFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.projectileProtection)
                                    .input(TinkerModifiers.ironReinforcement, 1, 5)
                                    .setSlots(SlotType.DEFENSE, 1)
                                    .setTools(protectableTools)
                                    .saveSalvage(output, prefix(ModifierIds.projectileProtection, defenseSalvage))
                                    .save(output, prefix(ModifierIds.projectileProtection, defenseFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.blastProtection)
                                    .input(TinkerModifiers.obsidianReinforcement, 1, 5)
                                    .setSlots(SlotType.DEFENSE, 1)
                                    .setTools(protectableTools)
                                    .saveSalvage(output, prefix(ModifierIds.blastProtection, defenseSalvage))
                                    .save(output, prefix(ModifierIds.blastProtection, defenseFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.magicProtection)
                                    .input(TinkerModifiers.goldReinforcement, 1, 5)
                                    .setSlots(SlotType.DEFENSE, 1)
                                    .setTools(protectableTools)
                                    .saveSalvage(output, prefix(ModifierIds.magicProtection, defenseSalvage))
                                    .save(output, prefix(ModifierIds.magicProtection, defenseFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.fireProtection)
                                    .input(TinkerModifiers.searedReinforcement, 1, 5)
                                    .setSlots(SlotType.DEFENSE, 1)
                                    .setTools(protectableTools)
                                    .saveSalvage(output, prefix(ModifierIds.fireProtection, defenseSalvage))
                                    .save(output, prefix(ModifierIds.fireProtection, defenseFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.protection)
                         .input(TinkerModifiers.goldReinforcement)
                         .input(TinkerModifiers.searedReinforcement)
                         .input(TinkerModifiers.obsidianReinforcement)
                         .input(TinkerModifiers.ironReinforcement)
                         .input(TinkerModifiers.cobaltReinforcement)
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(TinkerTags.Items.ARMOR)
                         .setMaxLevel(1)
                         .saveSalvage(output, prefix(ModifierIds.protection, abilitySalvage))
                         .save(output, prefix(ModifierIds.protection, abilityFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.blockade)
      .input(TinkerCommons.obsidianPane, 1, 10)
      .setSlots(SlotType.UPGRADE, 1)
      .setTools(IntersectionIngredient.of(Ingredients.of(TinkerTags.Items.INTERACTABLE_CHARGE), Ingredients.of(TinkerTags.Items.DURABILITY)))
      .setMaxLevel(3)
      .saveSalvage(output, prefix(ModifierIds.blockade, upgradeSalvage))
      .save(output, prefix(ModifierIds.blockade, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.boundless)
      .input(TinkerCommons.obsidianPane, 4)
      .input(Items.WRITABLE_BOOK)
      .input(TinkerCommons.obsidianPane, 4)
      .input(TinkerWorld.ichorGeode, 2)
      .input(TinkerWorld.ichorGeode, 2)
      .setSlots(SlotType.ABILITY, 1)
      .setTools(TinkerTags.Items.SHIELDS)
      .setMaxLevel(1)
      .saveSalvage(output, prefix(ModifierIds.boundless, abilitySalvage))
      .save(output, prefix(ModifierIds.boundless, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.knockbackResistance)
                         .setTools(TinkerTags.Items.ARMOR)
                         .input(Ingredient.of(Blocks.ANVIL, Blocks.CHIPPED_ANVIL, Blocks.DAMAGED_ANVIL))
                         .setSlots(SlotType.DEFENSE, 1)
                         .setMaxLevel(1)
                         .saveSalvage(output, prefix(ModifierIds.knockbackResistance, defenseSalvage))
                         .save(output, prefix(ModifierIds.knockbackResistance, defenseFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.turtleShell)
                                    .input(Items.TURTLE_SCUTE, 1, 5)
                                    .setSlots(SlotType.DEFENSE, 1)
                                    .setTools(TinkerTags.Items.ARMOR)
                                    .saveSalvage(output, prefix(ModifierIds.turtleShell, defenseSalvage))
                                    .save(output, prefix(ModifierIds.turtleShell, defenseFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.shulking)
                                    .input(Items.SHULKER_SHELL, 1, 3)
                                    .setSlots(SlotType.DEFENSE, 1)
                                    .setTools(TinkerTags.Items.ARMOR)
                                    .saveSalvage(output, prefix(ModifierIds.shulking, defenseSalvage))
                                    .save(output, prefix(ModifierIds.shulking, defenseFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.dragonborn)
                                    .input(TinkerModifiers.dragonScale, 1, 5)
                                    .setSlots(SlotType.DEFENSE, 1)
                                    .setTools(TinkerTags.Items.ARMOR)
                                    .saveSalvage(output, prefix(ModifierIds.dragonborn, defenseSalvage))
                                    .save(output, prefix(ModifierIds.dragonborn, defenseFolder));
    // 3 each for chest and legs, 2 each for boots and helmet, leads to 10 total
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.revitalizing)
                                    .setTools(ingredientFromTags(TinkerTags.Items.WORN_ARMOR)) // revitalizing would suck on an item you constantly change
                                    .input(TinkerCommons.jeweledApple, 1, 2)
                                    .setSlots(SlotType.DEFENSE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.revitalizing, defenseSalvage))
                                    .save(output, prefix(ModifierIds.revitalizing, defenseFolder));

    // upgrade - counterattack
    Ingredient wornOrShield = ingredientFromTags(TinkerTags.Items.WORN_ARMOR, TinkerTags.Items.SHIELDS); // held armor may include things that cannot block
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.thorns)
                                    .setTools(wornOrShield)
                                    .input(Blocks.CACTUS, 1, 25)
                                    .setMaxLevel(3)
                                    .setSlots(SlotType.UPGRADE, 1)
                                    .saveSalvage(output, prefix(ModifierIds.thorns, upgradeSalvage))
                                    .save(output, prefix(ModifierIds.thorns, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.springy)
                         .setTools(wornOrShield)
                         .input(Items.PISTON)
                         .input(TinkerWorld.slime.get(SlimeType.ICHOR))
                         .setSlots(SlotType.UPGRADE, 1)
                         .setMaxLevel(3)
                         .saveSalvage(output, prefix(ModifierIds.springy, upgradeSalvage))
                         .save(output, prefix(ModifierIds.springy, upgradeFolder));
    // upgrade - helmet
    ModifierRecipeBuilder.modifier(ModifierIds.respiration)
                         .setTools(TinkerTags.Items.HELMETS)
                         .input(ItemTags.FISHES)
                         .input(Tags.Items.GLASS_BLOCKS_COLORLESS)
                         .input(ItemTags.FISHES)
                         .input(Items.KELP)
                         .input(Items.KELP)
                         .setMaxLevel(3)
                         .setSlots(SlotType.UPGRADE, 1)
                         .saveSalvage(output, prefix(ModifierIds.respiration, upgradeSalvage))
                         .save(output, prefix(ModifierIds.respiration, upgradeFolder));
    ModifierRecipeBuilder.modifier(TinkerModifiers.itemFrame)
                         .setTools(TinkerTags.Items.HELMETS)
                         .input(Ingredient.of(Arrays.stream(FrameType.values())
                                                               .filter(type -> type != FrameType.CLEAR)
                                                               .map(type -> TinkerGadgets.itemFrame.get(type))))
                         .setSlots(SlotType.UPGRADE, 1)
                         .saveSalvage(output, prefix(TinkerModifiers.itemFrame, upgradeSalvage))
                         .save(output, prefix(TinkerModifiers.itemFrame, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.minimap)
      .setTools(TinkerTags.Items.HELMETS)
      .input(Items.COMPASS)
      .input(Tags.Items.SLIME_BALLS)
      .input(Items.PAPER)
      .setSlots(SlotType.UPGRADE, 1)
      .saveSalvage(output, prefix(ModifierIds.minimap, upgradeSalvage))
      .save(output, prefix(ModifierIds.minimap, upgradeFolder));
    // upgrade - leggings
    hasteRecipes(output, ModifierIds.speedy, Ingredients.of(TinkerTags.Items.LEGGINGS), 3, upgradeFolder, upgradeSalvage);
    // leaping changes slot type on level 2
    MultilevelIncrementalModifierRecipeBuilder.modifier(ModifierIds.leaping)
      .setTools(TinkerTags.Items.LEGGINGS)
      .input(TinkerWorld.skyGeode, 1, 36)
      .addLevelRange(SlotType.UPGRADE, 1, 1, 1)
      .addLevelRange(SlotType.ABILITY, 1, 2, 2)
      .saveSalvage(output, prefix(ModifierIds.leaping, salvageFolder))
      .save(output, wrap(ModifierIds.leaping, upgradeFolder, "_from_crystal"));
    MultilevelIncrementalModifierRecipeBuilder.modifier(ModifierIds.leaping)
      .setTools(TinkerTags.Items.LEGGINGS)
      .input(TinkerWorld.skyGeode.getBlock(), 4, 36)
      .leftover(TinkerWorld.skyGeode)
      .addLevelRange(SlotType.UPGRADE, 1, 1, 1)
      .addLevelRange(SlotType.ABILITY, 1, 2, 2)
      .disallowCrystal()
      .save(output, wrap(ModifierIds.leaping, upgradeFolder, "_from_block"));
    ModifierRecipeBuilder.modifier(ModifierIds.stepUp)
                         .setTools(TinkerTags.Items.LEGGINGS)
                         .input(Items.LEATHER)
                         .input(Items.GOLDEN_CARROT)
                         .input(Items.LEATHER)
                         .input(Items.SCAFFOLDING)
                         .input(Items.SCAFFOLDING)
                         .setSlots(SlotType.UPGRADE, 1)
                         .setMaxLevel(2)
                         .saveSalvage(output, prefix(ModifierIds.stepUp, upgradeSalvage))
                         .save(output, prefix(ModifierIds.stepUp, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.swiftSneak)
                         .setTools(TinkerTags.Items.LEGGINGS)
                         .input(Blocks.SCULK_SENSOR)
                         .setMaxLevel(5)
                         .setSlots(SlotType.UPGRADE, 1)
                         .saveSalvage(output, prefix(ModifierIds.swiftSneak, upgradeSalvage))
                         .save(output, prefix(ModifierIds.swiftSneak, upgradeFolder));

    // upgrade - boots
    ModifierRecipeBuilder.modifier(ModifierIds.featherFalling)
      .setTools(TinkerTags.Items.BOOTS)
      .setSlots(SlotType.UPGRADE, 1)
      .saveSalvage(output, prefix(ModifierIds.featherFalling, upgradeSalvage));
    MultilevelIncrementalModifierRecipeBuilder.modifier(ModifierIds.featherFalling)
      .setTools(TinkerTags.Items.BOOTS)
      .input(Items.FEATHER, 1, 12) // 1% per feather
      .addLevel(SlotType.UPGRADE, 1, 1)
      .addLevel(2)
      .addLevel(SlotType.UPGRADE, 1, 3)
      .addLevel(4)
      .checkTraitLevel()
      .saveSalvage(output, prefix(ModifierIds.featherFalling, upgradeSalvage))
      .save(output, prefix(ModifierIds.featherFalling, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.longFall)
      .setTools(TinkerTags.Items.BOOTS)
      .input(Items.PISTON)
      .input(Items.PHANTOM_MEMBRANE)
      .input(Items.PISTON)
      .input(TinkerWorld.slime.get(SlimeType.ICHOR))
      .input(TinkerWorld.slime.get(SlimeType.ICHOR))
      .setSlots(SlotType.UPGRADE, 1)
      .setMaxLevel(1).checkTraitLevel()
      .saveSalvage(output, prefix(ModifierIds.longFall, upgradeSalvage))
      .save(output, prefix(ModifierIds.longFall, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.soulspeed)
                         .setTools(TinkerTags.Items.BOOTS)
                         .input(Items.MAGMA_BLOCK)
                         .input(Items.CRYING_OBSIDIAN)
                         .input(Items.MAGMA_BLOCK)
                         .setSlots(SlotType.UPGRADE, 1)
                         .setMaxLevel(3)
                         .saveSalvage(output, prefix(ModifierIds.soulspeed, upgradeSalvage))
                         .save(output, prefix(ModifierIds.soulspeed, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.depthStrider)
                         .setTools(TinkerTags.Items.BOOTS)
                         .input(ItemTags.FISHES)
                         .input(Blocks.PRISMARINE_BRICKS)
                         .input(ItemTags.FISHES)
                         .setSlots(SlotType.UPGRADE, 1)
                         .setMaxLevel(3)
                         .saveSalvage(output, prefix(ModifierIds.depthStrider, upgradeSalvage))
                         .save(output, prefix(ModifierIds.depthStrider, upgradeFolder));

    // upgrade - all
    ModifierRecipeBuilder.modifier(ModifierIds.ricochet)
                         .setTools(wornOrShield)
                         .input(Items.PISTON)
                         .input(TinkerWorld.slime.get(SlimeType.SKY))
                         .setSlots(SlotType.UPGRADE, 1)
                         .setMaxLevel(2) // 2 per piece gives +160% total
                         .saveSalvage(output, prefix(ModifierIds.ricochet, upgradeSalvage))
                         .save(output, prefix(ModifierIds.ricochet, upgradeFolder));

    // armor ability
    // helmet
    ModifierRecipeBuilder.modifier(ModifierIds.zoom)
                         .setTools(ingredientFromTags(TinkerTags.Items.HELMETS, TinkerTags.Items.INTERACTABLE_CHARGE))
                         .input(Tags.Items.STRINGS)
                         .input(Items.SPYGLASS)
                         .input(Tags.Items.STRINGS)
                         .setSlots(SlotType.UPGRADE, 1)
                         .setMaxLevel(1).checkTraitLevel()
                         .saveSalvage(output, prefix(ModifierIds.zoom, upgradeSalvage))
                         .save(output, prefix(ModifierIds.zoom, upgradeFolder));
    Ingredient tanks = NoContainerIngredient.of(TinkerTags.Items.TANKS);
    ModifierRecipeBuilder.modifier(ModifierIds.slurping)
                         .input(Items.GLASS_BOTTLE)
                         .input(tanks)
                         .input(Items.GLASS_BOTTLE)
                         .input(Tags.Items.INGOTS_COPPER)
                         .input(Tags.Items.INGOTS_COPPER)
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(ingredientFromTags(TinkerTags.Items.HELMETS, TinkerTags.Items.INTERACTABLE_CHARGE))
                         .saveSalvage(output, prefix(ModifierIds.slurping, abilitySalvage))
                         .save(output, prefix(ModifierIds.slurping, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.aquaAffinity)
                         .input(Blocks.PRISMARINE_BRICKS)
                         .input(Items.HEART_OF_THE_SEA)
                         .input(Blocks.PRISMARINE_BRICKS)
                         .input(Blocks.DARK_PRISMARINE)
                         .input(Blocks.DARK_PRISMARINE)
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(TinkerTags.Items.HELMETS)
                         .setMaxLevel(1).checkTraitLevel()
                         .saveSalvage(output, prefix(ModifierIds.aquaAffinity, abilitySalvage))
                         .save(output, prefix(ModifierIds.aquaAffinity, abilityFolder));
    // chestplate
    ModifierRecipeBuilder.modifier(TinkerModifiers.ambidextrous)
                         .setTools(TinkerTags.Items.UNARMED)
                         .input(Items.LEATHER)
                         .input(Tags.Items.GEMS_DIAMOND)
                         .input(Items.LEATHER)
                         .input(Tags.Items.STRINGS)
                         .input(Tags.Items.STRINGS)
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(TinkerModifiers.ambidextrous, abilitySalvage))
                         .save(output, prefix(TinkerModifiers.ambidextrous, abilityFolder));
    IncrementalModifierRecipeBuilder.modifier(ModifierIds.strength)
                                    .setTools(TinkerTags.Items.CHESTPLATES)
                                    .input(TinkerWorld.ichorGeode.asItem(), 1, 72)
                                    .setSlots(SlotType.ABILITY, 1)
                                    .setMaxLevel(2)
                                    .saveSalvage(output, prefix(ModifierIds.strength, abilitySalvage))
                                    .save(output, prefix(ModifierIds.strength, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.wings)
                         .setTools(TinkerTags.Items.CHESTPLATES)
                         .setMaxLevel(1).checkTraitLevel()
                         .input(Items.ELYTRA)
                         .setSlots(SlotType.ABILITY, 2)
                         .saveSalvage(output, prefix(ModifierIds.wings, abilitySalvage))
                         .save(output, prefix(ModifierIds.wings, abilityFolder));
    ModifierRecipeBuilder.modifier(TinkerModifiers.sleeves)
      .setTools(TinkerTags.Items.CHESTPLATES)
      .input(TinkerModifiers.silkyCloth)
      .input(TinkerMaterials.cinderslime.getIngotTag())
      .input(TinkerModifiers.silkyCloth)
      .setSlots(SlotType.UPGRADE, 1)
      .setMaxLevel(3)
      .saveSalvage(output, prefix(TinkerModifiers.sleeves, upgradeSalvage))
      .save(output, prefix(TinkerModifiers.sleeves, upgradeFolder));

    // leggings
    ModifierRecipeBuilder.modifier(ModifierIds.pockets)
                         .setTools(TinkerTags.Items.LEGGINGS)
                         .input(Items.SHULKER_SHELL)
                         .input(Tags.Items.INGOTS_IRON)
                         .input(Items.SHULKER_SHELL)
                         .input(Items.LEATHER)
                         .input(Items.LEATHER)
                         .setSlots(SlotType.ABILITY, 1)
                         .setMaxLevel(2)
                         .saveSalvage(output, prefix(ModifierIds.pockets, abilitySalvage))
                         .save(output, prefix(ModifierIds.pockets, abilityFolder));
    ModifierRecipeBuilder.modifier(TinkerModifiers.shieldStrap)
                         .input(TinkerWorld.skySlimeVine)
                         .input(TinkerMaterials.slimesteel.getIngotTag())
                         .input(TinkerWorld.skySlimeVine)
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(TinkerTags.Items.LEGGINGS)
                         .saveSalvage(output, prefix(TinkerModifiers.shieldStrap, upgradeSalvage))
                         .save(output, prefix(TinkerModifiers.shieldStrap, upgradeFolder));
    BiConsumer<Integer,TagKey<Item>> toolBeltRecipe = (level, ingot) -> {
      ModifierRecipeBuilder builder = ModifierRecipeBuilder
        .modifier(ModifierIds.toolBelt)
        .input(Items.LEATHER)
        .input(ingot)
        .input(Items.LEATHER)
        .setTools(TinkerTags.Items.LEGGINGS)
        .exactLevel(level)
        .useSalvageMax();
      if (level == 1) {
        builder.setSlots(SlotType.ABILITY, 1);
        builder.saveSalvage(output, prefix(ModifierIds.toolBelt, abilitySalvage));
      } else {
        builder.disallowCrystal(); // prevent cheesing cost by extracting level 1
      }
      builder.save(output, wrap(ModifierIds.toolBelt, abilityFolder, "_" + level));
    };
    toolBeltRecipe.accept(1, Tags.Items.INGOTS_IRON);
    toolBeltRecipe.accept(2, Tags.Items.INGOTS_GOLD);
    toolBeltRecipe.accept(3, TinkerMaterials.roseGold.getIngotTag());
    toolBeltRecipe.accept(4, TinkerMaterials.cobalt.getIngotTag());
    toolBeltRecipe.accept(5, TinkerMaterials.hepatizon.getIngotTag());
    toolBeltRecipe.accept(6, TinkerMaterials.manyullyn.getIngotTag());
    ModifierRecipeBuilder.modifier(ModifierIds.soulBelt)
                         .input(Items.LEATHER)
                         .input(Ingredient.of(Items.RECOVERY_COMPASS))
                         .input(Items.LEATHER)
                         .setSlots(SlotType.ABILITY, 1)
                         .setMaxLevel(1)
                         .setTools(TinkerTags.Items.LEGGINGS)
                         .saveSalvage(output, prefix(ModifierIds.soulBelt, abilitySalvage))
                         .save(output, prefix(ModifierIds.soulBelt, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.workbench)
                         .input(Items.LEATHER)
                         .input(Blocks.CRAFTING_TABLE)
                         .input(Items.LEATHER)
                         .setMaxLevel(1).checkTraitLevel()
                         .setTools(TinkerTags.Items.LEGGINGS)
                         .save(output, prefix(ModifierIds.workbench, upgradeFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.craftingTable)
                         .input(Items.LEATHER)
                         .input(TinkerTables.craftingStation)
                         .input(Items.LEATHER)
                         .setSlots(SlotType.ABILITY, 1)
                         .setMaxLevel(1).checkTraitLevel()
                         .setTools(TinkerTags.Items.LEGGINGS)
                         .saveSalvage(output, prefix(ModifierIds.craftingTable, abilitySalvage))
                         .save(output, prefix(ModifierIds.craftingTable, abilityFolder));
    ModifierRecipeBuilder.modifier(TinkerModifiers.wetting)
                         .input(Tags.Items.DUSTS_REDSTONE)
                         .input(tanks)
                         .input(Tags.Items.DUSTS_REDSTONE)
                         .input(Tags.Items.INGOTS_COPPER)
                         .input(Tags.Items.INGOTS_COPPER)
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(ingredientFromTags(TinkerTags.Items.LEGGINGS, TinkerTags.Items.SHIELDS))
                         .saveSalvage(output, prefix(TinkerModifiers.wetting, abilitySalvage))
                         .save(output, prefix(TinkerModifiers.wetting, abilityFolder));
    // boots
    ModifierRecipeBuilder.modifier(ModifierIds.doubleJump)
                         .setTools(TinkerTags.Items.BOOTS)
                         .input(Items.PISTON)
                         .input(TinkerWorld.slime.get(SlimeType.SKY))
                         .input(Items.PISTON)
                         .input(Items.PHANTOM_MEMBRANE)
                         .input(Items.PHANTOM_MEMBRANE)
                         .setSlots(SlotType.ABILITY, 1)
                         .setMaxLevel(2)
                         .saveSalvage(output, prefix(ModifierIds.doubleJump, abilitySalvage))
                         .save(output, prefix(ModifierIds.doubleJump, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.bouncy)
                         .setTools(TinkerTags.Items.BOOTS)
                         .input(TinkerWorld.congealedSlime.get(SlimeType.SKY),   4)
                         .input(TinkerWorld.congealedSlime.get(SlimeType.ICHOR), 4)
                         .input(TinkerWorld.congealedSlime.get(SlimeType.SKY),   4)
                         .input(TinkerWorld.congealedSlime.get(SlimeType.EARTH), 4)
                         .input(TinkerWorld.congealedSlime.get(SlimeType.EARTH), 4)
                         .setSlots(SlotType.ABILITY, 1)
                         .setMaxLevel(1).checkTraitLevel()
                         .saveSalvage(output, prefix(ModifierIds.bouncy, abilitySalvage))
                         .save(output, prefix(ModifierIds.bouncy, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.frostWalker)
                         .setTools(TinkerTags.Items.BOOTS)
                         .input(Items.BLUE_ICE)
                         .input(TinkerWorld.heads.get(TinkerHeadType.STRAY))
                         .input(Items.BLUE_ICE)
                         .input(Items.BLUE_ICE)
                         .input(Items.BLUE_ICE)
                         .setSlots(SlotType.ABILITY, 1)
                         .setMaxLevel(1)
                         .saveSalvage(output, prefix(ModifierIds.frostWalker, abilitySalvage))
                         .save(output, prefix(ModifierIds.frostWalker, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.snowdrift)
                         .setTools(TinkerTags.Items.BOOTS)
                         .input(Items.SNOW_BLOCK)
                         .input(Items.CARVED_PUMPKIN)
                         .input(Items.SNOW_BLOCK)
                         .input(Items.SNOW_BLOCK)
                         .input(Items.SNOW_BLOCK)
                         .setSlots(SlotType.ABILITY, 1)
                         .setMaxLevel(1)
                         .saveSalvage(output, prefix(ModifierIds.snowdrift, abilitySalvage))
                         .save(output, prefix(ModifierIds.snowdrift, abilityFolder));

    // transform ingredients
    Ingredient bootsWithDuraibility = IntersectionIngredient.of(Ingredients.of(TinkerTags.Items.BOOTS), Ingredients.of(TinkerTags.Items.DURABILITY));
    ModifierRecipeBuilder.modifier(ModifierIds.flamewake)
                         .setTools(bootsWithDuraibility)
                         .input(Items.FLINT)
                         .input(TinkerTags.Items.INGOTS_NETHERITE_SCRAP)
                         .input(Items.FLINT)
                         .input(Items.FLINT)
                         .input(Items.FLINT)
                         .setMaxLevel(1)
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.flamewake, abilitySalvage))
                         .save(output, prefix(ModifierIds.flamewake, abilityFolder));

    /*
     * ability
     */
    ModifierRecipeBuilder.modifier(ModifierIds.gilded)
                         .setTools(TinkerTags.Items.BONUS_SLOTS)
                         .input(Blocks.GILDED_BLACKSTONE)
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.gilded, abilitySalvage))
                         .save(output, prefix(ModifierIds.gilded, abilityFolder));
    // luck is 3 recipes
    // level 1 always requires a slot
    Ingredient luckSupporting = ingredientFromTags(TinkerTags.Items.MELEE_WEAPON, TinkerTags.Items.HARVEST, TinkerTags.Items.LAUNCHERS);
    ModifierRecipeBuilder.modifier(ModifierIds.luck)
                         .setTools(luckSupporting)
                         .input(Tags.Items.INGOTS_COPPER)
                         .input(Ingredient.of(Items.CORNFLOWER, Items.BLUE_ORCHID))
                         .input(Tags.Items.INGOTS_COPPER)
                         .input(Tags.Items.STORAGE_BLOCKS_LAPIS)
                         .input(Tags.Items.STORAGE_BLOCKS_LAPIS)
                         .setMaxLevel(1)
                         .setSlots(SlotType.ABILITY, 1)
                         .allowCrystal()
                         .save(output, wrap(ModifierIds.luck, abilityFolder, "_level_1"));
    ModifierRecipeBuilder.modifier(ModifierIds.luck)
                         .setTools(luckSupporting)
                         .input(Tags.Items.INGOTS_GOLD)
                         .input(Items.GOLDEN_CARROT)
                         .input(Tags.Items.INGOTS_GOLD)
                         .input(Tags.Items.ENDER_PEARLS)
                         .input(Tags.Items.ENDER_PEARLS)
                         .disallowCrystal() // would allow a cost cheese
                         .exactLevel(2)
                         .save(output, wrap(ModifierIds.luck, abilityFolder, "_level_2"));
    ModifierRecipeBuilder.modifier(ModifierIds.luck)
                         .setTools(luckSupporting)
                         .input(TinkerMaterials.roseGold.getIngotTag())
                         .input(Items.RABBIT_FOOT)
                         .input(TinkerMaterials.roseGold.getIngotTag())
                         .input(Tags.Items.GEMS_DIAMOND)
                         .input(Items.NAME_TAG)
                         .disallowCrystal() // would allow a cost cheese
                         .exactLevel(3)
                         .save(output, wrap(ModifierIds.luck, abilityFolder, "_level_3"));
    // add recipe to salvage luck from pants
    // TODO 1.21: remove this salvage recipe
    ModifierRecipeBuilder.modifier(ModifierIds.luck)
                         .setTools(TinkerTags.Items.LEGGINGS)
                         .setMaxLevel(1)
                         .setSlots(SlotType.ABILITY, 1)
                         .disallowCrystal() // prevents cheesing cost using luck 1
                         .saveSalvage(output, wrap(ModifierIds.luck, abilitySalvage, "_pants"));
    ModifierRecipeBuilder.modifier(ModifierIds.luck)
                         .setTools(ingredientFromTags(TinkerTags.Items.MELEE, TinkerTags.Items.HARVEST, TinkerTags.Items.LAUNCHERS))
                         .exactLevel(1)
                         .useSalvageMax()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.luck, abilitySalvage));

    // silky: all the cloth
    ModifierRecipeBuilder.modifier(ModifierIds.silky)
                         .input(TinkerModifiers.silkyCloth)
                         .input(TinkerModifiers.silkyCloth)
                         .input(TinkerModifiers.silkyCloth)
                         .input(TinkerModifiers.silkyCloth)
                         .input(TinkerModifiers.silkyCloth)
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(TinkerTags.Items.HARVEST)
                         .saveSalvage(output, prefix(ModifierIds.silky, abilitySalvage))
                         .save(output, prefix(ModifierIds.silky, abilityFolder));
    ModifierRecipeBuilder.modifier(TinkerModifiers.exchanging)
                         .input(Items.STICKY_PISTON)
                         .input(TinkerMaterials.hepatizon.getIngotTag())
                         .input(Items.STICKY_PISTON)
                         .input(Tags.Items.ENDER_PEARLS)
                         .input(Tags.Items.ENDER_PEARLS)
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(TinkerTags.Items.HARVEST)
                         .saveSalvage(output, prefix(TinkerModifiers.exchanging, abilitySalvage))
                         .save(output, prefix(TinkerModifiers.exchanging, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.autosmelt)
                         .input(Tags.Items.RAW_MATERIALS)
                         .input(Blocks.BLAST_FURNACE)
                         .input(Tags.Items.INGOTS)
                         .input(Tags.Items.STORAGE_BLOCKS_COAL)
                         .input(Tags.Items.STORAGE_BLOCKS_COAL)
                         .setMaxLevel(1)
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(ingredientFromTags(TinkerTags.Items.HARVEST, TinkerTags.Items.FISHING_RODS))
                         .saveSalvage(output, prefix(ModifierIds.autosmelt, abilitySalvage))
                         .save(output, prefix(ModifierIds.autosmelt, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.channeling)
      .input(Blocks.LIGHTNING_ROD.weathering().unaffected())
      .input(Blocks.CREEPER_HEAD)
      .input(Blocks.LIGHTNING_ROD.weathering().unaffected())
      .input(Blocks.LIGHTNING_ROD.weathering().unaffected())
      .input(Blocks.LIGHTNING_ROD.weathering().unaffected())
      .setMaxLevel(1).checkTraitLevel()
      .setSlots(SlotType.ABILITY, 1)
      .setTools(ingredientFromTags(TinkerTags.Items.MELEE_WEAPON, TinkerTags.Items.FISHING_RODS))
      .saveSalvage(output, prefix(ModifierIds.channeling, abilitySalvage))
      .save(output, prefix(ModifierIds.channeling, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.fins)
      .input(ItemTags.FISHES)
      .input(Blocks.PRISMARINE_BRICKS)
      .input(ItemTags.FISHES)
      .setMaxLevel(1).checkTraitLevel()
      .setSlots(SlotType.UPGRADE, 1)
      .setTools(TinkerTags.Items.MELEE_WEAPON)
      .saveSalvage(output, prefix(ModifierIds.fins, upgradeSalvage))
      .save(output, prefix(ModifierIds.fins, upgradeFolder));

    // fluid stuff
    ModifierRecipeBuilder.modifier(TinkerModifiers.melting)
                         .input(Items.BLAZE_ROD)
                         .input(Ingredient.of(TinkerSmeltery.searedMelter, TinkerSmeltery.smelteryController, TinkerSmeltery.foundryController))
                         .input(Items.BLAZE_ROD)
                         .input(Items.LAVA_BUCKET)
                         .input(Items.LAVA_BUCKET)
                         .setMaxLevel(1)
                         .checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(ingredientFromTags(TinkerTags.Items.MELEE, TinkerTags.Items.HARVEST))
                         .saveSalvage(output, prefix(TinkerModifiers.melting, abilitySalvage))
                         .save(output, prefix(TinkerModifiers.melting, abilityFolder));
    SizedIngredient faucets = new SizedIngredient(Ingredient.of(TinkerSmeltery.searedFaucet, TinkerSmeltery.scorchedFaucet), 1);
    ModifierRecipeBuilder.modifier(ModifierIds.bucketing)
                         .input(faucets)
                         .input(Items.BUCKET)
                         .input(faucets)
                         .input(TinkerMaterials.steel.getIngotTag())
                         .input(TinkerMaterials.steel.getIngotTag())
                         .setMaxLevel(1)
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(TinkerTags.Items.INTERACTABLE)
                         .saveSalvage(output, prefix(ModifierIds.bucketing, abilitySalvage))
                         .save(output, prefix(ModifierIds.bucketing, abilityFolder));
    SizedIngredient channels = new SizedIngredient(Ingredient.of(TinkerSmeltery.searedChannel, TinkerSmeltery.scorchedChannel), 1);
    ModifierRecipeBuilder.modifier(ModifierIds.spilling)
                         .input(channels)
                         .input(tanks)
                         .input(channels)
                         .input(Tags.Items.INGOTS_COPPER)
                         .input(Tags.Items.INGOTS_COPPER)
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(TinkerTags.Items.MELEE)
                         .saveSalvage(output, prefix(ModifierIds.spilling, abilitySalvage))
                         .save(output, prefix(ModifierIds.spilling, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.splashing)
                         .input(MantleTags.Items.SPLASH_BOTTLE)
                         .input(tanks)
                         .input(MantleTags.Items.SPLASH_BOTTLE)
                         .input(Tags.Items.INGOTS_COPPER)
                         .input(Tags.Items.INGOTS_COPPER)
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(IntersectionIngredient.of(Ingredients.of(TinkerTags.Items.DURABILITY), Ingredients.of(TinkerTags.Items.INTERACTABLE)))
                         .saveSalvage(output, prefix(ModifierIds.splashing, abilitySalvage))
                         .save(output, prefix(ModifierIds.splashing, abilityFolder));
    ModifierRecipeBuilder.modifier(TinkerModifiers.bursting)
                         .input(Blocks.CACTUS)
                         .input(tanks)
                         .input(Blocks.CACTUS)
                         .input(Tags.Items.INGOTS_COPPER)
                         .input(Tags.Items.INGOTS_COPPER)
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(ingredientFromTags(TinkerTags.Items.CHESTPLATES, TinkerTags.Items.SHIELDS))
                         .saveSalvage(output, prefix(TinkerModifiers.bursting, abilitySalvage))
                         .save(output, prefix(TinkerModifiers.bursting, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.spitting)
      .input(bowLimb)
      .input(TinkerSmeltery.searedFluidCannon)
      .input(bowLimb)
      .setSlots(SlotType.ABILITY, 1)
      .setMaxLevel(3).checkTraitLevel()
      // swasher gets spitting to get multishot, rest get to spit with their non-spit. No spitting with arrows
      .setTools(IntersectionIngredient.of(
        Ingredients.of(TinkerTags.Items.DURABILITY),
        Ingredients.of(TinkerTags.Items.INTERACTABLE_CHARGE_MODIFIER)
      ))
      .saveSalvage(output, prefix(ModifierIds.spitting, abilitySalvage))
      .save(output, prefix(ModifierIds.spitting, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.slimeball)
      .input(TinkerWorld.skySlimeVine)
      .input(TinkerMaterials.slimesteel.getIngotTag())
      .input(TinkerWorld.skySlimeVine)
      .input(TinkerTags.BlockItems.SLIMY_LOGS)
      .input(TinkerTags.BlockItems.SLIMY_LOGS)
      .setSlots(SlotType.ABILITY, 1)
      .setMaxLevel(1).checkTraitLevel()
      // staff exclusive ranged option, though notably melting pan is a staff
      .setTools(TinkerTags.Items.STAFFS)
      .saveSalvage(output, prefix(ModifierIds.slimeball, abilitySalvage))
      .save(output, prefix(ModifierIds.slimeball, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.tank)
                         .input(tanks)
                         .setSlots(SlotType.UPGRADE, 1)
                         .setTools(ingredientFromTags(TinkerTags.Items.HELD, TinkerTags.Items.ARMOR))
                         .saveSalvage(output, prefix(ModifierIds.tank, upgradeSalvage))
                         .save(output, prefix(ModifierIds.tank, upgradeFolder));
    // expanders
    ModifierRecipeBuilder.modifier(ModifierIds.expanded)
                         .input(Items.PISTON)
                         .input(TinkerMaterials.amethystBronze.getIngotTag())
                         .input(Items.PISTON)
                         .input(SlimeType.ICHOR.getSlimeballTag())
                         .input(SlimeType.ICHOR.getSlimeballTag())
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(TinkerTags.Items.AOE)
                         .saveSalvage(output, prefix(ModifierIds.expanded, abilitySalvage))
                         .save(output, prefix(ModifierIds.expanded, abilityFolder));
    // reach expander
    ModifierRecipeBuilder.modifier(ModifierIds.reach)
                         .setTools(TinkerTags.Items.CHESTPLATES)
                         .input(Items.PISTON)
                         .input(TinkerMaterials.queensSlime.getIngotTag())
                         .input(Items.PISTON)
                         .input(SlimeType.ENDER.getSlimeballTag())
                         .input(SlimeType.ENDER.getSlimeballTag())
                         .setSlots(SlotType.ABILITY, 1)
                         .setMaxLevel(2)
                         .saveSalvage(output, prefix(ModifierIds.reach, abilitySalvage))
                         .save(output, prefix(ModifierIds.reach, abilityFolder));
    // block transformers
    Ingredient interactableWithDurability = IntersectionIngredient.of(Ingredients.of(TinkerTags.Items.DURABILITY), Ingredients.of(TinkerTags.Items.INTERACTABLE));
    Ingredient interactableBootsWithDurability = IntersectionIngredient.of(Ingredients.of(TinkerTags.Items.DURABILITY), ingredientFromTags(TinkerTags.Items.INTERACTABLE, TinkerTags.Items.BOOTS));
    SizedIngredient roundPlate = new SizedIngredient(MaterialIngredient.of(TinkerToolParts.adzeHead.get()), 1);
    SizedIngredient smallBlade = new SizedIngredient(MaterialIngredient.of(TinkerToolParts.smallBlade.get()), 1);
    SizedIngredient toolBinding = new SizedIngredient(MaterialIngredient.of(TinkerToolParts.toolBinding.get()), 1);
    ModifierRecipeBuilder.modifier(ModifierIds.pathing)
                         .setTools(interactableBootsWithDurability)
                         .input(roundPlate)
                         .input(TinkerMaterials.steel.getIngotTag())
                         .input(toolBinding)
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.pathing, abilitySalvage))
                         .save(output, prefix(ModifierIds.pathing, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.stripping)
                         .setTools(interactableWithDurability)
                         .input(MaterialIngredient.of(TinkerToolParts.smallAxeHead.get()))
                         .input(TinkerMaterials.steel.getIngotTag())
                         .input(toolBinding)
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.stripping, abilitySalvage))
                         .save(output, prefix(ModifierIds.stripping, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.tilling)
                         .setTools(interactableBootsWithDurability)
                         .input(smallBlade)
                         .input(TinkerMaterials.steel.getIngotTag())
                         .input(toolBinding)
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.tilling, abilitySalvage))
                         .save(output, prefix(ModifierIds.tilling, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.brushing)
      .setTools(IntersectionIngredient.of(Ingredients.of(TinkerTags.Items.DURABILITY), Ingredients.of(TinkerTags.Items.INTERACTABLE_RIGHT)))
      .input(Tags.Items.FEATHERS)
      .input(Tags.Items.INGOTS_COPPER)
      .setMaxLevel(1).checkTraitLevel()
      .setSlots(SlotType.ABILITY, 1)
      .saveSalvage(output, prefix(ModifierIds.brushing, abilitySalvage))
      .save(output, prefix(ModifierIds.brushing, abilityFolder));

    // glowing
    ModifierRecipeBuilder.modifier(ModifierIds.glowing)
                         .setTools(interactableBootsWithDurability)
                         .input(Items.GLOWSTONE)
                         .input(Items.DAYLIGHT_DETECTOR)
                         .input(Items.SHROOMLIGHT)
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.glowing, abilitySalvage))
                         .save(output, prefix(ModifierIds.glowing, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.firestarter)
                         .setTools(interactableWithDurability)
                         .input(TinkerMaterials.steel.getIngotTag())
                         .input(Items.FLINT)
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.firestarter, abilitySalvage))
                         .save(output, prefix(ModifierIds.firestarter, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.fireprimer)
                         .setTools(Ingredient.of(TinkerTools.flintAndBrick))
                         .input(TinkerMaterials.amethystBronze.getIngotTag())
                         .input(Items.FLINT)
                         .setMaxLevel(1)
                         .setSlots(SlotType.UPGRADE, 1)
                         .saveSalvage(output, prefix(ModifierIds.fireprimer, upgradeSalvage))
                         .save(output, prefix(ModifierIds.fireprimer, upgradeFolder));
    // slings
    Ingredient blockWhileCharging = IntersectionIngredient.of(Ingredients.of(TinkerTags.Items.DURABILITY), Ingredients.of(TinkerTags.Items.INTERACTABLE_CHARGE));
    ModifierRecipeBuilder.modifier(ModifierIds.flinging)
                         .setTools(blockWhileCharging)
                         .input(Blocks.VINE)
                         .input(TinkerWorld.earthGeode.asItem())
                         .input(Blocks.VINE)
                         .input(TinkerWorld.congealedSlime.get(SlimeType.EARTH))
                         .input(TinkerWorld.congealedSlime.get(SlimeType.EARTH))
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.flinging, abilitySalvage))
                         .save(output, prefix(ModifierIds.flinging, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.springing)
                         .setTools(blockWhileCharging)
                         .input(TinkerWorld.skySlimeVine)
                         .input(TinkerWorld.skyGeode.asItem())
                         .input(TinkerWorld.skySlimeVine)
                         .input(TinkerWorld.congealedSlime.get(SlimeType.SKY))
                         .input(TinkerWorld.congealedSlime.get(SlimeType.SKY))
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.springing, abilitySalvage))
                         .save(output, prefix(ModifierIds.springing, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.bonking)
                         .setTools(blockWhileCharging)
                         .input(Blocks.WEEPING_VINES)
                         .input(TinkerWorld.ichorGeode.asItem())
                         .input(Blocks.WEEPING_VINES)
                         .input(TinkerWorld.congealedSlime.get(SlimeType.ICHOR))
                         .input(TinkerWorld.congealedSlime.get(SlimeType.ICHOR))
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.bonking, abilitySalvage))
                         .save(output, prefix(ModifierIds.bonking, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.warping)
                         .setTools(blockWhileCharging)
                         .input(TinkerWorld.enderSlimeVine)
                         .input(TinkerWorld.enderGeode.asItem())
                         .input(TinkerWorld.enderSlimeVine)
                         .input(TinkerWorld.congealedSlime.get(SlimeType.ENDER))
                         .input(TinkerWorld.congealedSlime.get(SlimeType.ENDER))
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.warping, abilitySalvage))
                         .save(output, prefix(ModifierIds.warping, abilityFolder));

    // unbreakable
    ModifierRecipeBuilder.modifier(ModifierIds.unbreakable)
                         .setTools(TinkerTags.Items.DURABILITY)
                         .input(Items.SHULKER_SHELL)
                         .input(Items.DRAGON_BREATH)
                         .input(Items.SHULKER_SHELL)
                         .input(Tags.Items.INGOTS_NETHERITE)
                         .input(Tags.Items.INGOTS_NETHERITE)
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.unbreakable, abilitySalvage))
                         .save(output, prefix(ModifierIds.unbreakable, abilityFolder));
    // weapon
    ModifierRecipeBuilder.modifier(TinkerModifiers.dualWielding)
                         .input(TinkerMaterials.slimesteel.getIngotTag())
                         .input(Items.NAUTILUS_SHELL)
                         .input(TinkerMaterials.slimesteel.getIngotTag())
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .setTools(DifferenceIngredient.of(IntersectionIngredient.of(Ingredients.of(TinkerTags.Items.MELEE_WEAPON), Ingredients.of(TinkerTags.Items.INTERACTABLE_RIGHT)), Ingredients.of(TinkerTools.dagger)))
                         .saveSalvage(output, prefix(TinkerModifiers.dualWielding, abilitySalvage))
                         .save(output, prefix(TinkerModifiers.dualWielding, abilityFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.blocking)
                         .setTools(DifferenceIngredient.of(
                           IntersectionIngredient.of(Ingredients.of(TinkerTags.Items.INTERACTABLE_CHARGE), Ingredients.of(TinkerTags.Items.DURABILITY)),
                           ingredientFromTags(TinkerTags.Items.PARRY, TinkerTags.Items.SHIELDS)))
                         .input(ItemTags.PLANKS)
                         .input(TinkerMaterials.steel.getIngotTag())
                         .input(ItemTags.PLANKS)
                         .input(ItemTags.PLANKS)
                         .input(ItemTags.PLANKS)
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(ModifierIds.blocking, abilitySalvage))
                         .save(output, prefix(ModifierIds.blocking, abilityFolder));
    ModifierRecipeBuilder.modifier(TinkerModifiers.parrying)
                         .setTools(TinkerTags.Items.PARRY)
                         .input(ItemTags.PLANKS)
                         .input(TinkerMaterials.steel.getIngotTag())
                         .input(ItemTags.PLANKS)
                         .setMaxLevel(1).checkTraitLevel()
                         .setSlots(SlotType.ABILITY, 1)
                         .saveSalvage(output, prefix(TinkerModifiers.parrying, abilitySalvage))
                         .save(output, prefix(TinkerModifiers.parrying, abilityFolder));
    MultilevelModifierRecipeBuilder.modifier(ModifierIds.reflecting)
      .setTools(TinkerTags.Items.SHIELDS)
      .input(TinkerWorld.congealedSlime.get(SlimeType.SKY),   4)
      .input(TinkerWorld.congealedSlime.get(SlimeType.ICHOR), 4)
      .input(TinkerWorld.congealedSlime.get(SlimeType.SKY),   4)
      .input(TinkerWorld.congealedSlime.get(SlimeType.EARTH), 4)
      .input(TinkerWorld.congealedSlime.get(SlimeType.EARTH), 4)
      .addLevel(SlotType.ABILITY, 1, 1)
      .addLevelRange(SlotType.UPGRADE, 1, 2, 3)
      .saveSalvage(output, prefix(ModifierIds.reflecting, abilitySalvage))
      .save(output, prefix(ModifierIds.reflecting, abilityFolder));

    /*
     * extra modifiers
     */
    ModifierRecipeBuilder.modifier(ModifierIds.writable)
                         .setTools(TinkerTags.Items.BONUS_SLOTS)
                         .input(Items.WRITABLE_BOOK)
                         .setMaxLevel(1)
                         .save(output, prefix(ModifierIds.writable, slotlessFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.harmonious)
                         .setTools(TinkerTags.Items.BONUS_SLOTS)
                         .input(Tags.Items.MUSIC_DISCS)
                         .setMaxLevel(1)
                         .save(output, prefix(ModifierIds.harmonious, slotlessFolder));
    Ingredient bonusNoSkull = DifferenceIngredient.of(Ingredients.of(TinkerTags.Items.BONUS_SLOTS), Ingredients.of(TinkerTags.Items.SKULLS));
    Ingredient standardSkulls = DifferenceIngredient.of(Ingredients.of(ItemTags.SKULLS), Ingredients.of(Items.DRAGON_HEAD));
    ModifierRecipeBuilder.modifier(ModifierIds.recapitated)
      .setTools(bonusNoSkull)
      .input(standardSkulls)
      .setMaxLevel(1)
      .save(output, prefix(ModifierIds.recapitated, slotlessFolder));
    Ingredient bonusSkulls = IntersectionIngredient.of(Ingredients.of(TinkerTags.Items.BONUS_SLOTS), Ingredients.of(TinkerTags.Items.SKULLS));
    ModifierRecipeBuilder.modifier(ModifierIds.recapitated)
      .setTools(bonusSkulls)
      .input(standardSkulls).input(Tags.Items.SLIME_BALLS)
      .setMaxLevel(1)
      .save(output, wrap(ModifierIds.recapitated, slotlessFolder, "_for_skull"));
    ModifierRecipeBuilder.modifier(ModifierIds.forecast)
                         .setTools(TinkerTags.Items.BONUS_SLOTS)
                         .input(ingredientFromTags(Tags.Items.ORES_DIAMOND, Tags.Items.ORES_EMERALD, TinkerTags.BlockItems.ORES_COBALT.item()))
                         .setMaxLevel(1)
                         .save(output, prefix(ModifierIds.forecast, slotlessFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.embossed)
      .setTools(TinkerTags.Items.BONUS_SLOTS)
      .input(TinkerTags.Items.BOSS_TROPHIES)
      .setMaxLevel(1)
      .save(output.withConditions(new TagFilledCondition<>(TinkerTags.Items.BOSS_TROPHIES)), prefix(ModifierIds.embossed, slotlessFolder));
    ModifierRecipeBuilder.modifier(ModifierIds.draconic)
      .setTools(bonusNoSkull)
      .input(Items.DRAGON_HEAD)
      .setMaxLevel(1)
      .save(output, wrap(ModifierIds.draconic, slotlessFolder, "_from_head"));
    ModifierRecipeBuilder.modifier(ModifierIds.draconic)
      .setTools(bonusSkulls)
      .input(Items.DRAGON_HEAD).input(Tags.Items.SLIME_BALLS)
      .setMaxLevel(1)
      .save(output, wrap(ModifierIds.draconic, slotlessFolder, "_for_skull"));
    ModifierRecipeBuilder.modifier(ModifierIds.draconic)
                         .setTools(TinkerTags.Items.BONUS_SLOTS)
                         .input(Items.DRAGON_BREATH)
                         .input(TinkerModifiers.dragonScale)
                         .input(Items.DRAGON_BREATH)
                         .input(TinkerModifiers.dragonScale)
                         .input(TinkerModifiers.dragonScale)
                         .setMaxLevel(1)
                         .disallowCrystal()
                         .save(output, wrap(ModifierIds.draconic, slotlessFolder, "_from_scales"));
    // rebalanced
    SwappableModifierRecipeBuilder.modifier(ModifierIds.rebalanced, new SwappableSlotType(SlotType.UPGRADE))
      .setTools(TinkerTags.Items.BONUS_SLOTS)
      .input(TinkerMaterials.roseGold.getNuggetTag())
      .input(Items.END_CRYSTAL)
      .input(TinkerMaterials.roseGold.getNuggetTag())
      .input(TinkerWorld.skyGeode.getBlock())
      .input(TinkerWorld.skyGeode.getBlock())
      .disallowCrystal()
      .save(output, wrap(ModifierIds.rebalanced, slotlessFolder, "_" + SlotType.UPGRADE.getName()));
    SwappableModifierRecipeBuilder.modifier(ModifierIds.rebalanced, new SwappableSlotType(SlotType.DEFENSE))
      .setTools(IntersectionIngredient.of(ingredientFromTags(TinkerTags.Items.ARMOR, TinkerTags.Items.HELD), Ingredients.of(TinkerTags.Items.BONUS_SLOTS)))
      .input(TinkerMaterials.cobalt.getNuggetTag())
      .input(Items.END_CRYSTAL)
      .input(TinkerMaterials.cobalt.getNuggetTag())
      .input(TinkerWorld.earthGeode.getBlock())
      .input(TinkerWorld.earthGeode.getBlock())
      .disallowCrystal()
      .save(output, wrap(ModifierIds.rebalanced, slotlessFolder, "_" + SlotType.DEFENSE.getName()));
    SwappableModifierRecipeBuilder.modifier(ModifierIds.rebalanced, new SwappableSlotType(SlotType.ABILITY))
      .setTools(TinkerTags.Items.BONUS_SLOTS)
      .input(TinkerMaterials.queensSlime.getNuggetTag())
      .input(Items.END_CRYSTAL)
      .input(TinkerMaterials.queensSlime.getNuggetTag())
      .input(TinkerWorld.ichorGeode.getBlock())
      .input(TinkerWorld.ichorGeode.getBlock())
      .disallowCrystal()
      .save(output, wrap(ModifierIds.rebalanced, slotlessFolder, "_" + SlotType.ABILITY.getName()));
    // use a dummy slot type for traits, it's only going to show in the data map
    // technically it will exist for slot iteration but thats fine as long as a tool never returns nonzero for its count
    SwappableModifierRecipeBuilder.modifier(ModifierIds.rebalanced, new SwappableSlotType(SlotType.getOrCreate("traits")))
      .setTools(ToolHookIngredient.of(TinkerTags.Items.BONUS_SLOTS, ToolHooks.REBALANCED_TRAIT))
      .input(TinkerMaterials.manyullyn.getNuggetTag())
      .input(Items.END_CRYSTAL)
      .input(TinkerMaterials.manyullyn.getNuggetTag())
      .input(TinkerWorld.enderGeode.getBlock())
      .input(TinkerWorld.enderGeode.getBlock())
      .disallowCrystal()
      .save(output, wrap(ModifierIds.rebalanced, slotlessFolder, "_traits"));
    ModifierRecipeBuilder.modifier(ModifierIds.redirected)
      .setTools(ToolHookIngredient.of(TinkerTags.Items.AMMO, ToolHooks.REBALANCED_TRAIT))
      .input(Items.DRAGON_BREATH)
      .save(output, prefix(ModifierIds.redirected, slotlessFolder));

    // tipping arrows and shurikens
    PotionCastingRecipeBuilder.tableTipping(ModifierIds.tipped)
      .setBottle(TinkerTags.Items.AMMO)
      .setCoolingTime(20)
      .setFluid(MantleFluids.potion.ingredient(FluidValues.BOTTLE / 5))
      .save(output, location(slotlessFolder + "ammo_tipping"));
    PotionCastingRecipeBuilder.tableClearing(ModifierIds.tipped)
      .setBottle(TinkerTags.Items.AMMO)
      .setCoolingTime(20)
      .setFluid(Tags.Fluids.WATER, FluidValues.BOTTLE / 5)
      .save(output, location(slotlessFolder + "ammo_tip_clearing"));
    PotionCastingRecipeBuilder.tableTipping(ModifierIds.tipped)
      .setBottle(TinkerTags.Items.FISHING_RODS)
      .setCoolingTime(20)
      .setFluid(MantleFluids.potion.ingredient(FluidValues.BOTTLE))
      .save(output, location(slotlessFolder + "fishing_rod_tipping"));
    PotionCastingRecipeBuilder.tableClearing(ModifierIds.tipped)
      .setBottle(TinkerTags.Items.FISHING_RODS)
      .setCoolingTime(20)
      .setFluid(Tags.Fluids.WATER, FluidValues.BOTTLE)
      .save(output, location(slotlessFolder + "fishing_rod_tip_clearing"));

    // removal
    IJsonPredicate<ModifierId> removable = ModifierPredicate.tag(TinkerTags.Modifiers.REMOVE_MODIFIER_BLACKLIST).inverted();
    ModifierRemovalRecipeBuilder.removal()
      .input(Blocks.WET_SPONGE)
      .addLeftover(Blocks.SPONGE)
      .modifierPredicate(removable)
      .save(output, location(worktableFolder + "remove_modifier_sponge"));
    ModifierRemovalRecipeBuilder.removal()
      .input(CompoundIngredient.of(
        FluidContainerIngredient.fromFluid(TinkerFluids.venom),
        FluidContainerIngredient.withDisplay(TinkerFluids.venom.ingredient(), FluidValues.BOTTLE, TinkerFluids.venomBottle))
      )
      .modifierPredicate(removable)
      .save(output, location(worktableFolder + "remove_modifier_venom"));
    // modifier extracting: sponge + crystal
    IJsonPredicate<ModifierId> extractBlacklist = ModifierPredicate.tag(TinkerTags.Modifiers.EXTRACT_MODIFIER_BLACKLIST).inverted();
    for (boolean dagger : new boolean[]{false, true}) {
      String suffix = dagger ? "_dagger" : "";
      SizedIngredient tools = dagger ? SizedIngredient.of(TinkerTools.dagger, 2) : new SizedIngredient(DifferenceIngredient.of(Ingredients.of(TinkerTags.Items.MODIFIABLE), Ingredients.of(TinkerTags.Items.UNSALVAGABLE)), 1);
      ModifierRemovalRecipeBuilder.extract()
                                  .setTools(tools)
                                  .setName("slotless")
                                  .input(Items.AMETHYST_SHARD)
                                  .input(Items.WET_SPONGE)
                                  .addLeftover(Items.SPONGE)
                                  .modifierPredicate(ModifierPredicate.and(extractBlacklist, new SlotTypeModifierPredicate(null), ModifierPredicate.tag(TinkerTags.Modifiers.EXTRACT_SLOTLESS_BLACKLIST).inverted()))
                                  .save(output, location(worktableFolder + "extract/slotless" + suffix));
      ModifierRemovalRecipeBuilder.extract()
                                  .setTools(tools)
                                  .slotName(SlotType.UPGRADE)
                                  .input(TinkerWorld.skyGeode)
                                  .input(Items.WET_SPONGE)
                                  .addLeftover(Items.SPONGE)
                                  .modifierPredicate(ModifierPredicate.and(extractBlacklist, new SlotTypeModifierPredicate(SlotType.UPGRADE)))
                                  .save(output, location(worktableFolder + "extract/upgrade" + suffix));
      ModifierRemovalRecipeBuilder.extract()
                                  .setTools(tools)
                                  .slotName(SlotType.DEFENSE)
                                  .input(TinkerWorld.earthGeode)
                                  .input(Items.WET_SPONGE)
                                  .addLeftover(Items.SPONGE)
                                  .modifierPredicate(ModifierPredicate.and(extractBlacklist, new SlotTypeModifierPredicate(SlotType.DEFENSE)))
                                  .save(output, location(worktableFolder + "extract/defense" + suffix));
      ModifierRemovalRecipeBuilder.extract()
                                  .setTools(tools)
                                  .slotName(SlotType.ABILITY)
                                  .input(TinkerWorld.ichorGeode)
                                  .input(Items.WET_SPONGE)
                                  .addLeftover(Items.SPONGE)
                                  .modifierPredicate(ModifierPredicate.and(extractBlacklist, new SlotTypeModifierPredicate(SlotType.ABILITY)))
                                  .save(output, location(worktableFolder + "extract/ability" + suffix));
      ModifierRemovalRecipeBuilder.extract()
                                  .setTools(tools)
                                  .input(TinkerWorld.enderGeode)
                                  .input(Items.WET_SPONGE)
                                  .addLeftover(Items.SPONGE)
                                  .modifierPredicate(extractBlacklist)
                                  .save(output, location(worktableFolder + "extract/modifier" + suffix));

    }
    ModifierSortingRecipeBuilder.sorting()
      .input(Items.COMPASS)
      .save(output, location(worktableFolder + "modifier_sorting"));

    // invisible ink
    IJsonPredicate<ModifierId> blacklist = ModifierPredicate.tag(TinkerTags.Modifiers.INVISIBLE_INK_BLACKLIST).inverted();
    ModifierSetWorktableRecipeBuilder.setAdding(TinkerData.INVISIBLE_MODIFIERS)
                                     .modifierPredicate(blacklist)
                                     .input(FluidContainerIngredient.withDisplay(TinkerFluids.skySlime.ingredient(), FluidValues.BOTTLE, TinkerFluids.slimeBottle.get(SlimeType.SKY)))
                                     .save(output, location(worktableFolder + "invisible_ink_adding"));
    ModifierSetWorktableRecipeBuilder.setRemoving(TinkerData.INVISIBLE_MODIFIERS)
                                     .modifierPredicate(blacklist)
                                     .input(FluidContainerIngredient.withDisplay(FluidIngredient.tag(Fluids.MILK), FluidType.BUCKET_VOLUME, Items.MILK_BUCKET))
                                     .save(output, location(worktableFolder + "invisible_ink_removing"));

    // swapping hands
    ToggleInteractionWorktableRecipeBuilder.builder()
      .tools(Ingredients.of(TinkerTags.Items.INTERACTABLE_DUAL))
      .input(Items.LEVER)
      .save(output, location(worktableFolder + "toggle_interaction_modifier"));

    // conversion
    for (boolean matchBook : new boolean[]{false, true}) {
      String suffix = matchBook ? "_book" : "_tool";
      EnchantmentConvertingRecipeBuilder.converting("slotless", matchBook)
                                        .input(Items.AMETHYST_SHARD)
                                        .modifierPredicate(ModifierPredicate.and(new SlotTypeModifierPredicate(null),
                                                                                  ModifierPredicate.tag(TinkerTags.Modifiers.EXTRACT_SLOTLESS_BLACKLIST).inverted()))
                                        .save(output, location(worktableFolder + "enchantment_converting/slotless" + suffix));
      EnchantmentConvertingRecipeBuilder.converting("upgrades", matchBook)
                                        .input(TinkerWorld.skyGeode.asItem())
                                        .input(Tags.Items.GEMS_LAPIS, 3)
                                        .modifierPredicate(ModifierPredicate.and(new SlotTypeModifierPredicate(SlotType.UPGRADE),
                                          ModifierPredicate.tag(TinkerTags.Modifiers.EXTRACT_UPGRADE_BLACKLIST).inverted()))
                                        .save(output, location(worktableFolder + "enchantment_converting/upgrade" + suffix));
      EnchantmentConvertingRecipeBuilder.converting("defense", matchBook)
                                        .input(TinkerWorld.earthGeode.asItem())
                                        .input(Tags.Items.INGOTS_GOLD, 1)
                                        .modifierPredicate(new SlotTypeModifierPredicate(SlotType.DEFENSE))
                                        .save(output, location(worktableFolder + "enchantment_converting/defense" + suffix));
      EnchantmentConvertingRecipeBuilder.converting("abilities", matchBook)
                                        .input(TinkerWorld.ichorGeode.asItem())
                                        .input(Tags.Items.GEMS_DIAMOND)
                                        .modifierPredicate(new SlotTypeModifierPredicate(SlotType.ABILITY))
                                        .save(output, location(worktableFolder + "enchantment_converting/ability" + suffix));
      EnchantmentConvertingRecipeBuilder.converting("modifiers", matchBook)
                                        .input(TinkerWorld.enderGeode)
                                        .input(Items.DRAGON_BREATH, 5)
                                        .returnInput()
                                        .save(output, location(worktableFolder + "enchantment_converting/unenchant" + suffix));
    }

    // compatability
    Identifier probe = Identifier.fromNamespaceAndPath(ModIds.THE_ONE_PROBE, "probe");
    RecipeOutput topConsumer = output.withConditions(modLoaded(ModIds.THE_ONE_PROBE));
    ModifierRecipeBuilder.modifier(ModifierIds.theOneProbe)
                         .setTools(ingredientFromTags(TinkerTags.Items.HELMETS, TinkerTags.Items.HELD))
                         .input(Ingredient.of(FakeRegistryEntry.item(probe)))
                         .setSlots(SlotType.UPGRADE, 1)
                         .setMaxLevel(1).checkTraitLevel()
                         .saveSalvage(topConsumer, prefix(ModifierIds.theOneProbe, compatSalvage))
                         .save(topConsumer, prefix(ModifierIds.theOneProbe, compatFolder));
    RecipeOutput headlightConsumer = output.withConditions(modLoaded(ModIds.HEADLIGHT));
    DataComponentType<Integer> headlightComponent = FakeRegistryEntry.component(ModIds.HEADLIGHT_COMPONENT, Codec.INT);
    BiConsumer<Ingredient,Integer> headlight = (ingredient, light) -> {
      SwappableModifierRecipeBuilder builder = SwappableModifierRecipeBuilder.modifier(ModifierIds.headlight, new SwappableDataComponent<>(headlightComponent, light));
      builder.setTools(TinkerTags.Items.HELMETS)
        .input(Items.LEATHER)
        .input(ingredient)
        .input(Items.LEATHER)
        .setSlots(SlotType.UPGRADE, 1)
        .disallowCrystal();
      if (light == 10) {
        builder.saveSalvage(headlightConsumer, prefix(ModifierIds.headlight, compatSalvage));
      } else {
        builder.disallowCrystal();
      }
      builder.save(headlightConsumer, wrap(ModifierIds.headlight, compatFolder, "_" + light));
    };
    headlight.accept(Ingredient.of(Blocks.LANTERN), 15);
    headlight.accept(Ingredient.of(Blocks.SOUL_LANTERN), 10);
    headlight.accept(Ingredients.of(ItemTags.CANDLES), 5);
  }

  private void addTextureRecipes(RecipeOutput output) {
    String folder = "tools/modifiers/slotless/";

    // slime staff
    woodTexture(output, MaterialIds.wood, Items.STICK, folder);
    // nether
    woodTexture(output, MaterialIds.crimson, Blocks.CRIMSON_PLANKS, folder);
    woodTexture(output, MaterialIds.warped, Blocks.WARPED_PLANKS, folder);
    // slimewood
    woodTexture(output, MaterialIds.greenheart, TinkerWorld.greenheart, folder);
    woodTexture(output, MaterialIds.skyroot, TinkerWorld.skyroot, folder);
    woodTexture(output, MaterialIds.bloodshroom, TinkerWorld.bloodshroom, folder);
    woodTexture(output, MaterialIds.enderbark, TinkerWorld.enderbark, folder);
    // special
    woodTexture(output, MaterialIds.blazewood, TinkerMaterials.blazewood, folder);
    woodTexture(output, MaterialIds.nahuatl, TinkerMaterials.nahuatl, folder);
    woodTexture(output, MaterialIds.bamboo, Blocks.BAMBOO, folder);
    woodTexture(output, MaterialIds.cactus, Blocks.CACTUS, folder);
    // compat
    TagKey<Item> treatedWood = getItemTag(COMMON, "treated_wood");
    SwappableModifierRecipeBuilder.modifier(TinkerModifiers.embellishment, new SwappableMaterial(MaterialIds.treatedWood))
      .setTools(TinkerTags.Items.EMBELLISHMENT_WOOD)
      .input(treatedWood).input(TinkerTables.pattern).input(treatedWood)
      .save(output.withConditions(new TagFilledCondition<>(treatedWood)), wrap(TinkerModifiers.embellishment, folder, "/wood/treated"));
    TagKey<Item> ironwood = getItemTag(COMMON, "ingots/ironwood");
    SwappableModifierRecipeBuilder.modifier(TinkerModifiers.embellishment, new SwappableMaterial(MaterialIds.ironwood))
      .setTools(TinkerTags.Items.EMBELLISHMENT_WOOD)
      .input(ironwood).input(TinkerTables.pattern).input(ironwood)
      .save(output.withConditions(new TagFilledCondition<>(ironwood)), wrap(TinkerModifiers.embellishment, folder, "/wood/ironwood"));

    // cosmetics //
    output.accept(location(folder + "dyeing"), new ArmorDyeingRecipe(), null);
    output.accept(location(folder + "trim"), new ArmorTrimRecipe(), null);
    output.accept(location(folder + "banner"), new BannerModifierRecipe(Ingredient.of(TinkerFluids.slimeBottle.get(SlimeType.SKY))), null);
  }

  private void addHeadRecipes(RecipeOutput output) {
    String folder = "tools/severing/";
    // first, beheading
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.ZOMBIE), Items.ZOMBIE_HEAD)
												 .save(output, location(folder + "zombie_head"));
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.SKELETON), Items.SKELETON_SKULL)
												 .save(output, location(folder + "skeleton_skull"));
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.WITHER_SKELETON), Items.WITHER_SKELETON_SKULL)
      .save(output, location(folder + "wither_skeleton_skull"));
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.WITHER), Items.WITHER_SKELETON_SKULL).rareMob()
      .save(output, location(folder + "wither_salvage"));
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.CREEPER), Items.CREEPER_HEAD)
												 .save(output, location(folder + "creeper_head"));
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.PIGLIN), Items.PIGLIN_HEAD)
                         .save(output, location(folder + "piglin_head"));
    SpecialSeveringRecipeBuilder.serializer(PlayerBeheadingRecipe::new).rareMob().save(output, location(folder + "player_head"));
    SpecialSeveringRecipeBuilder.serializer(SnowGolemBeheadingRecipe::new).save(output, location(folder + "snow_golem_head"));
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.IRON_GOLEM), Blocks.CARVED_PUMPKIN)
                         .save(output, location(folder + "iron_golem_head"));
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.ENDER_DRAGON), Items.DRAGON_HEAD).rareMob()
                         .save(output, location(folder + "ender_dragon_head"));
    TinkerWorld.headItems.forEach((type, head) ->
      SeveringRecipeBuilder.severing(EntityIngredient.of(type.getType()), head)
        .save(output, location(folder + type.getSerializedName() + "_head")));

    // other body parts
    // hostile
    // beeyeing
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.SPIDER, EntityTypes.CAVE_SPIDER), Items.SPIDER_EYE)
                         .save(output, location(folder + "spider_eye"));
    // besilking
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.SPIDER, EntityTypes.CAVE_SPIDER), Items.COBWEB)
                         .save(output, location(folder + "cobweb"));
    // be-internal-combustion-device
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.CREEPER), Blocks.TNT)
                         .save(output, location(folder + "creeper_tnt"));
    // bemembraning?
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.PHANTOM), Items.PHANTOM_MEMBRANE)
                         .save(output, location(folder + "phantom_membrane"));
    // beshelling
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.SHULKER), Items.SHULKER_SHELL)
                         .save(output, location(folder + "shulker_shell"));
    // deboning
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.SKELETON, EntityTypes.SKELETON_HORSE, EntityTypes.STRAY), ItemOutput.fromItem(Items.BONE, 2))
                         .save(output, location(folder + "skeleton_bone"));
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.WITHER_SKELETON), ItemOutput.fromItem(TinkerMaterials.necroticBone, 2))
                         .save(output, location(folder + "wither_skeleton_bone"));
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.BLAZE), ItemOutput.fromItem(Items.BLAZE_ROD, 2))
                         .save(output, location(folder + "blaze_rod"));
    // desliming (you cut off a chunk of slime)
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.SLIME), Items.SLIME_BALL)
                         .save(output, location(folder + "earthslime_ball"));
    SeveringRecipeBuilder.severing(EntityIngredient.of(TinkerWorld.skySlimeEntity.get()), TinkerCommons.slimeball.get(SlimeType.SKY))
                         .save(output, location(folder + "skyslime_ball"));
    SeveringRecipeBuilder.severing(EntityIngredient.of(TinkerWorld.enderSlimeEntity.get()), TinkerCommons.slimeball.get(SlimeType.ENDER))
                         .save(output, location(folder + "enderslime_ball"));
    SeveringRecipeBuilder.severing(EntityIngredient.of(TinkerWorld.terracubeEntity.get()), Items.CLAY_BALL)
                         .save(output, location(folder + "terracube_clay"));
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.MAGMA_CUBE), Items.MAGMA_CREAM)
                         .save(output, location(folder + "magma_cream"));
    // descaling? I don't know what to call those
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.GUARDIAN, EntityTypes.ELDER_GUARDIAN), ItemOutput.fromItem(Items.PRISMARINE_SHARD, 2))
                         .save(output, location(folder + "guardian_shard"));

    // passive
    // befeating
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.RABBIT), Items.RABBIT_FOOT)
                         .noChildOutput()
												 .save(output, location(folder + "rabbit_foot"));
    // befeathering
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.CHICKEN), ItemOutput.fromItem(Items.FEATHER, 2))
                         .noChildOutput()
                         .save(output, location(folder + "chicken_feather"));
    // beshrooming
    SpecialSeveringRecipeBuilder.serializer(MooshroomDemushroomingRecipe::new).save(output, location(folder + "mooshroom_shroom"));
    // beshelling
    SeveringRecipeBuilder.severing(EntityIngredient.of(EntityTypes.TURTLE), Items.TURTLE_HELMET)
                         .setChildOutput(ItemOutput.fromItem(Items.TURTLE_SCUTE))
                         .save(output, location(folder + "turtle_shell"));
    // befleecing
    SpecialSeveringRecipeBuilder.serializer(SheepShearingRecipe::new).save(output, location(folder + "sheep_wool"));
  }

  /** Adds recipes for a plate armor texture with a custom tag */
  private void woodTexture(RecipeOutput output, MaterialVariantId material, ItemLike planks, String folder) {
    SwappableModifierRecipeBuilder.modifier(TinkerModifiers.embellishment, new SwappableMaterial(material))
                                  .setTools(TinkerTags.Items.EMBELLISHMENT_WOOD)
                                  .input(planks).input(TinkerTables.pattern).input(planks)
                                  .save(output, wrap(TinkerModifiers.embellishment, folder, "/wood/" + material.getLocation('_').getPath()));
  }

  /** Adds haste like recipes using redstone */
  public void hasteRecipes(RecipeOutput output, ModifierId modifier, Ingredient tools, int maxLevel, @Nullable String recipeFolder, @Nullable String salvageFolder) {
    IncrementalModifierRecipeBuilder builder = IncrementalModifierRecipeBuilder
      .modifier(modifier)
      .setTools(tools)
      .input(Tags.Items.DUSTS_REDSTONE, 1, 45)
      .setMaxLevel(maxLevel)
      .setSlots(SlotType.UPGRADE, 1);
    if (salvageFolder != null) {
      builder.saveSalvage(output, prefix(modifier, salvageFolder));
    }
    if (recipeFolder != null) {
      builder.save(output, wrap(modifier, recipeFolder, "_from_dust"));
      IncrementalModifierRecipeBuilder.modifier(modifier)
                                      .setTools(tools)
                                      .input(Tags.Items.STORAGE_BLOCKS_REDSTONE, 9, 45)
                                      .leftover(new ItemStack(Items.REDSTONE))
                                      .setMaxLevel(maxLevel)
                                      .setSlots(SlotType.UPGRADE, 1)
                                      .disallowCrystal() // avoid redundancy, though in this case the end result is the same
                                      .save(output, wrap(modifier, recipeFolder, "_from_block"));
    }
  }

  /** Prefixes the modifier ID with the given prefix */
  public Identifier prefix(ModifierHolder modifier, String prefix) {
    return prefix(modifier.id(), prefix);
  }

  /** Prefixes the modifier ID with the given prefix and suffix */
  public Identifier wrap(ModifierHolder modifier, String prefix, String suffix) {
    return wrap(modifier.id(), prefix, suffix);
  }

  /**
   * Creates a compound ingredient from multiple tags
   * @param tags  Tags to use
   * @return  Compound ingredient
   */
  @SafeVarargs
  private static Ingredient ingredientFromTags(TagKey<Item>... tags) {
    Ingredient[] tagIngredients = new Ingredient[tags.length];
    for (int i = 0; i < tags.length; i++) {
      tagIngredients[i] = Ingredients.of(tags[i]);
    }
    return CompoundIngredient.of(tagIngredients);
  }
}
