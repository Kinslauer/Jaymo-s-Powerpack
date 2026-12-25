package slimeknights.tconstruct.plugin.jei;

import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.IIngredientTypeWithSubtypes;
import mezz.jei.api.recipe.types.IRecipeType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.RecipeHolder;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.materials.MaterialHolder;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.modifiers.Modifier;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.recipe.alloying.AlloyRecipe;
import slimeknights.tconstruct.library.recipe.casting.IDisplayableCastingRecipe;
import slimeknights.tconstruct.library.recipe.entitymelting.EntityMeltingRecipe;
import slimeknights.tconstruct.library.recipe.fuel.MeltingFuel;
import slimeknights.tconstruct.library.recipe.material.IDisplayMaterialRecipe;
import slimeknights.tconstruct.library.recipe.melting.IDisplayableMeltingRecipe;
import slimeknights.tconstruct.library.recipe.modifiers.adding.IDisplayModifierRecipe;
import slimeknights.tconstruct.library.recipe.modifiers.severing.SeveringRecipe;
import slimeknights.tconstruct.library.recipe.molding.MoldingRecipe;
import slimeknights.tconstruct.library.recipe.partbuilder.IDisplayPartBuilderRecipe;
import slimeknights.tconstruct.library.recipe.partbuilder.Pattern;
import slimeknights.tconstruct.library.recipe.tinkerstation.IDisplayToolTinkering;
import slimeknights.tconstruct.library.recipe.tinkerstation.building.ToolBuildingRecipe;
import slimeknights.tconstruct.library.recipe.worktable.IModifierWorktableRecipe;
import slimeknights.tconstruct.library.tools.SlotType;
import slimeknights.tconstruct.library.tools.SlotType.SlotCount;

public class TConstructJEIConstants {
  public static final Identifier PLUGIN = TConstruct.getResource("jei_plugin");

  // ingredient types
  public static final IIngredientTypeWithSubtypes<Modifier,ModifierEntry> MODIFIER_TYPE = new IIngredientTypeWithSubtypes<>() {
    @Override
    public Class<? extends ModifierEntry> getIngredientClass() {
      return ModifierEntry.class;
    }

    @Override
    public Class<? extends Modifier> getIngredientBaseClass() {
      return Modifier.class;
    }

    @Override
    public Modifier getBase(ModifierEntry ingredient) {
      return ingredient.getModifier();
    }
  };
  public static final IIngredientType<Pattern> PATTERN_TYPE = () -> Pattern.class;
  public static final IIngredientTypeWithSubtypes<SlotType, SlotCount> SLOT_TYPE = new IIngredientTypeWithSubtypes<>() {
    @Override
    public Class<? extends SlotCount> getIngredientClass() {
      return SlotCount.class;
    }

    @Override
    public Class<? extends SlotType> getIngredientBaseClass() {
      return SlotType.class;
    }

    @Override
    public SlotType getBase(SlotCount slots) {
      return slots.type();
    }
  };
  public static final IIngredientTypeWithSubtypes<MaterialHolder, MaterialVariant> MATERIAL_TYPE = new IIngredientTypeWithSubtypes<>() {
    @Override
    public Class<? extends MaterialVariant> getIngredientClass() {
      return MaterialVariant.class;
    }

    @Override
    public Class<? extends MaterialHolder> getIngredientBaseClass() {
      return MaterialHolder.class;
    }

    @Override
    public MaterialHolder getBase(MaterialVariant variant) {
      return variant.holder();
    }
  };

  // casting
  public static final IRecipeType<NamedRecipe<IDisplayableCastingRecipe>> CASTING_BASIN = type("casting_basin");
  public static final IRecipeType<NamedRecipe<IDisplayableCastingRecipe>> CASTING_TABLE = type("casting_table");
  public static final IRecipeType<NamedRecipe<MoldingRecipe>> MOLDING = type("molding");

  // melting
  public static final IRecipeType<NamedRecipe<IDisplayableMeltingRecipe>> MELTING = type("melting");
  public static final IRecipeType<NamedRecipe<EntityMeltingRecipe>> ENTITY_MELTING = type("entity_melting");
  public static final IRecipeType<NamedRecipe<AlloyRecipe>> ALLOY = type("alloy");
  public static final IRecipeType<NamedRecipe<IDisplayableMeltingRecipe>> FOUNDRY = type("foundry");
  @SuppressWarnings("unchecked")
  public static final IRecipeType<RecipeHolder<MeltingFuel>> FUEL = IRecipeType.create(TConstruct.MOD_ID, "fuel", (Class<RecipeHolder<MeltingFuel>>)(Class<?>)RecipeHolder.class);

  // tinker station
  public static final IRecipeType<NamedRecipe<IDisplayModifierRecipe>> MODIFIERS = type("modifiers");
  public static final IRecipeType<NamedRecipe<SeveringRecipe>> SEVERING = type("severing");
  public static final IRecipeType<NamedRecipe<ToolBuildingRecipe>> TOOL_BUILDING = type("tool_recipes");
  public static final IRecipeType<NamedRecipe<IDisplayToolTinkering>> TOOL_MODIFICATION = type("tool_modification");

  // part builder
  // TODO: migrate to named recipe with new material item/material fluid manager
  public static final IRecipeType<IDisplayMaterialRecipe> MATERIALS = IRecipeType.create(TConstruct.MOD_ID, "materials", IDisplayMaterialRecipe.class);
  public static final IRecipeType<NamedRecipe<IDisplayPartBuilderRecipe>> PART_BUILDER = type("part_builder");

  // modifier workstation
  public static final IRecipeType<NamedRecipe<IModifierWorktableRecipe>> MODIFIER_WORKTABLE = type("worktable");

  private static <T> IRecipeType<NamedRecipe<T>> type(String name) {
    return IRecipeType.create(TConstruct.MOD_ID, name, NamedRecipe.<T>recipeClass());
  }
}
