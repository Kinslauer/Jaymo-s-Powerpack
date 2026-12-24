package slimeknights.tconstruct.library.recipe.partbuilder;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import net.minecraft.world.item.crafting.Recipe;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.primitive.BooleanLoadable;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.mantle.recipe.helper.LoadableRecipeSerializer;
import slimeknights.tconstruct.library.json.TinkerLoadables;
import slimeknights.tconstruct.library.json.field.MergingField;
import slimeknights.tconstruct.library.json.field.MergingField.MissingMode;
import slimeknights.tconstruct.library.materials.MaterialHolder;
import slimeknights.tconstruct.library.materials.MaterialRegistry;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.material.IMaterialValue;
import slimeknights.tconstruct.library.recipe.material.MaterialRecipe;
import slimeknights.tconstruct.library.recipe.material.MaterialRecipeCache;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Dynamic to make a tool part from material items in the part builder.
 * @see ItemPartRecipe
 * @see slimeknights.tconstruct.library.recipe.casting.material.MaterialCastingRecipe
 * @see MaterialPartRecipeBuilder
 */
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public class MaterialPartRecipe implements IPartBuilderRecipe, MultiNamedRecipe<IDisplayPartBuilderRecipe> {
  public static final RecordLoadable<MaterialPartRecipe> LOADER = RecordLoadable.create(
    LoadableRecipeSerializer.RECIPE_GROUP,
    Pattern.LOADABLE.requiredField("pattern", MaterialPartRecipe::getPattern),
    Loadables.ITEM_INGREDIENT_NONEMPTY.defaultField("pattern_item", DEFAULT_PATTERNS, r -> r.patternItem),
    IntLoadable.FROM_ONE.requiredField("cost", MaterialPartRecipe::getCost),
    BooleanLoadable.INSTANCE.defaultField("allow_uncraftable", false, false, r -> r.allowUncraftable),
    new MergingField<>(TinkerLoadables.MATERIAL_ITEM.requiredField("item", r -> r.output), "result", MissingMode.DISALLOWED),
    new MergingField<>(IntLoadable.FROM_ONE.defaultField("count", 1, r -> r.outputCount), "result", MissingMode.CREATE),
    MaterialPartRecipe::new);

  @Getter
  protected final String group;
  @Getter
  protected final Pattern pattern;
  protected final Ingredient patternItem;
  /** Recipe material cost */
  @Getter
  protected final int cost;
  /** If true, this recipe can craft items normally not craftable in the part builder */
  @Getter
  @Accessors(fluent = true)
  protected final boolean allowUncraftable;
  /** Recipe result, used to fetch a material */
  protected final IMaterialItem output;
  /** Count for the recipe output */
  protected final int outputCount;

  @Override
  public RecipeSerializer<? extends Recipe<PartBuilderInput>> getSerializer() {
    return TinkerRecipes.materialPartBuilder.get();
  }

  @Override
  public boolean partialMatch(PartBuilderInput inv) {
    // first, must have a pattern
    if (!patternItem.test(inv.getPatternStack())) {
      return false;
    }
    // if there is a material item, it must have a valid material and be craftable
    ItemStack stack = inv.getItem();
    if (!stack.isEmpty()) {
      // no sense allowing if there is no change
      if (stack.getItem() == output) {
        return false;
      }
      IMaterialValue materialRecipe = inv.getMaterial();
      if (materialRecipe == null) {
        return false;
      }
      MaterialVariant material = materialRecipe.getMaterial();
      return (allowUncraftable || material.get().isCraftable()) && output.canUseMaterial(material.holder());
    }
    // no material item? return match in case we get one later
    return true;
  }

  /**
   * Checks if the recipe is valid for the given input. Assumes {@link #partialMatch(PartBuilderInput)} is true
   * @param inv    Inventory instance
   * @param world  World instance
   * @return  True if this recipe matches
   */
  @Override
  public boolean matches(PartBuilderInput inv, Level world) {
    // must have a material
    IMaterialValue materialRecipe = inv.getMaterial();
    if (materialRecipe != null) {
      // material must be craftable, usable in the item, and have a cost we can afford
      MaterialVariant material = materialRecipe.getMaterial();
      return (allowUncraftable || material.get().isCraftable()) && output.canUseMaterial(material.holder())
             && inv.getItem().getCount() >= materialRecipe.getItemsUsed(cost);
    }
    return false;
  }

  /** @deprecated use {@link #getRecipeOutput(MaterialVariant, int)} */
  @Deprecated
  @Override
  public ItemStack getResultItem(HolderLookup.Provider registries) {
    return new ItemStack(output);
  }

  /**
   * Gets the output of the recipe for display
   * @param material  Material to use
   * @return  Output of the recipe
   */
  @SuppressWarnings("WeakerAccess")
  public ItemStack getRecipeOutput(MaterialVariant material, int count) {
    ItemStack stack = output.withMaterial(material);
    stack.setCount(count);
    return stack;
  }

  @Override
  public ItemStack assemble(PartBuilderInput inv) {
    MaterialVariant material = MaterialHolder.UNKNOWN;
    int count = outputCount;
    IMaterialValue materialRecipe = inv.getMaterial();
    if (materialRecipe != null) {
      material = materialRecipe.getMaterial();
      // if no leftover, give them more parts provided we have the patterns for it
      int value = materialRecipe.getValue();
      if (!materialRecipe.hasLeftover() && value > cost) {
        count = outputCount * value / cost;
      }
    }
    return this.getRecipeOutput(material, count);
  }

  /** Cache of recipes for display in JEI */
  @Nullable
  private List<NamedRecipe<IDisplayPartBuilderRecipe>> multiRecipes;

  @Override
  public List<NamedRecipe<IDisplayPartBuilderRecipe>> getRecipes(Identifier id, HolderLookup.Provider registries) {
    if (multiRecipes == null) {
      // start building the recipe
      List<MaterialVariant> materials = new ArrayList<>();
      List<ItemStack> materialItems = new ArrayList<>();
      List<ItemStack> hiddenInputs = new ArrayList<>();
      List<ItemStack> resultItems = new ArrayList<>();

      // iterate materials to generate recipes
      for (MaterialHolder material : MaterialRegistry.getVisibleMaterials()) {
        // require the material to be craftable and valid for this part
        if ((allowUncraftable || material.get().isCraftable()) && output.canUseMaterial(material)) {
          List<MaterialVariant> variants = MaterialRecipeCache.getVariants(material.id())
            .stream().filter(variant -> !MaterialRecipeCache.getRecipes(variant.id()).isEmpty()).toList();
          if (variants.isEmpty()) continue;

          // if the size is 1, add the variant itself as display variant
          MaterialVariant displayVariant;
          List<ItemStack> newItems = new ArrayList<>();
          if (variants.size() == 1) {
            displayVariant = variants.get(0);

            // process items
            MaterialRecipeCache.addItems(displayVariant.id(), cost, newItems);
          } else {
            // if we have multiple variants, use the base as display variant
            displayVariant = material;

            // process items
            for (MaterialVariant variant : variants) {
              MaterialRecipeCache.addItems(variant.id(), cost, newItems);
            }
          }

          // if no items, skip this material - shouldn't happen
          if (newItems.isEmpty()) continue;

          // first item becomes our display item
          materialItems.add(newItems.get(0));
          // all other items become focusable
          hiddenInputs.addAll(newItems.subList(1, newItems.size()));

          // add the material info
          materials.add(displayVariant);
          resultItems.add(output.withMaterialForDisplay(displayVariant));
        }
      }

      // safety: make sure we got results
      if (materials.isEmpty()) {
        multiRecipes = List.of();
      } else {
        multiRecipes = List.of(NamedRecipe.of(id, new DisplayRecipe(
          List.copyOf(materialItems), List.copyOf(materials), List.copyOf(resultItems),
          List.of(Ingredients.getItems(patternItem)), List.copyOf(hiddenInputs))
        ));
      }
    }
    return multiRecipes;
  }

  /** Gets the display items for the given material */
  public static List<ItemStack> getItems(MaterialVariantId id, int cost) {
    List<ItemStack> stacks = new ArrayList<>();
    if (id.hasVariant()) {
      MaterialRecipeCache.addItems(id, cost, stacks);
    } else {
      for (MaterialVariant variant : MaterialRecipeCache.getVariants(id.material())) {
        MaterialRecipeCache.addItems(variant.id(), cost, stacks);
      }
    }
    return stacks;
  }

  /** Display recipe handling dynamic focus */
  @Getter
  @RequiredArgsConstructor
  private class DisplayRecipe implements IDisplayPartBuilderRecipe {
    private final List<ItemStack> materialItems;
    private final List<MaterialVariant> materials;
    private final List<ItemStack> resultItems;
    private final List<ItemStack> patternItems;
    private final List<ItemStack> hiddenInputs;

    @Override
    public int getCost() {
      return cost;
    }

    @Override
    public List<Pattern> getPatterns() {
      return List.of(pattern);
    }

    @Override
    public List<MaterialVariant> getMaterials(MaterialVariant focusMaterial, ItemStack focusStack, boolean focusOutput) {
      // if focusing on a material, just display that
      if (focusMaterial.isPresent()) {
        // if it's a base ID, animate its variant recipes
        return List.of(focusMaterial);
      }
      // if focusing on an item, use it to determine our material
      if (!focusStack.isEmpty()) {
        if (focusOutput) {
          // outputs are tool parts, so ask the material item
          MaterialVariant variant = output.getMaterial(focusStack);
          if (variant.isPresent()) {
            // if it's a base ID, animate its variant recipes
            return List.of(variant);
          }
        } else {
          // if the item has a material, return that directly, no need to animate
          MaterialRecipe recipe = MaterialRecipeCache.findRecipe(focusStack);
          if (recipe != MaterialRecipe.EMPTY) {
            return List.of(recipe.getMaterial());
          }
        }
      }
      return getMaterials();
    }

    @Override
    public List<ItemStack> getMaterialItems(MaterialVariant focusMaterial, ItemStack focusStack, boolean focusOutput) {
      if (focusMaterial.isPresent()) {
        return MaterialPartRecipe.getItems(focusMaterial.material(), cost);
      }
      if (!focusStack.isEmpty()) {
        if (focusOutput) {
          // outputs are tool parts, so ask the material item
          MaterialVariant variant = output.getMaterial(focusStack);
          if (variant.isPresent()) {
            return MaterialPartRecipe.getItems(variant.id(), cost);
          }
        } else {
          // if the item has a material, return it directly, no need to animate
          MaterialRecipe recipe = MaterialRecipeCache.findRecipe(focusStack);
          if (recipe != MaterialRecipe.EMPTY) {
            return List.of(focusStack.copyWithCount(recipe.getItemsUsed(cost)));
          }
        }
      }
      return materialItems;
    }

    @Override
    public List<ItemStack> getResultItems(MaterialVariant focusMaterial, ItemStack focusStack, boolean focusOutput) {
      if (focusMaterial.isPresent()) {
        return List.of(output.withMaterial(focusMaterial));
      }
      if (!focusStack.isEmpty()) {
        if (focusOutput) {
          MaterialVariant variant = output.getMaterial(focusStack);
          if (variant.isPresent()) {
            return List.of(output.withMaterial(variant));
          }
        } else {
          MaterialRecipe recipe = MaterialRecipeCache.findRecipe(focusStack);
          if (recipe != MaterialRecipe.EMPTY) {
            return List.of(output.withMaterial(recipe.getMaterial()));
          }
        }
      }
      return resultItems;
    }
  }
}
