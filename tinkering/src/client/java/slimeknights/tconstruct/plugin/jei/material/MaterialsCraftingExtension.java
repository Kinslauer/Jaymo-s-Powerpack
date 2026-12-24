package slimeknights.tconstruct.plugin.jei.material;

import com.google.common.collect.Streams;
import com.jaymostinkering.neo.common.crafting.IngredientStacks;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.ingredient.ICraftingGridHelper;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.ICraftingCategoryExtension;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.recipe.material.MaterialRecipeCache;
import slimeknights.tconstruct.library.recipe.tinkerstation.building.MaterialsCraftingTableRecipe;
import slimeknights.tconstruct.library.recipe.tinkerstation.building.ShapelessMaterialsRecipe;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.library.tools.item.IModifiableDisplay;
import slimeknights.tconstruct.plugin.jei.util.CategoryUtil;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Common logic for {@link ShapedMaterialsExtension} and {@link ShapelessMaterialsRecipe} */
public abstract class MaterialsCraftingExtension<T extends CraftingRecipe & MaterialsCraftingTableRecipe> implements ICraftingCategoryExtension<T> {
  private static final String RESULT_SLOT = "result";

  private final ICraftingGridHelper craftingGridHelper;
  public MaterialsCraftingExtension(IGuiHelper helper) {
    craftingGridHelper = helper.createCraftingGridHelper();
  }

  @Override
  public boolean isHandled(RecipeHolder<T> holder) {
    T recipe = holder.value();
    List<Ingredient> parts = recipe.getParts();
    for (int i = 0; i < recipe.getPartCount(); i++) {
      if (IngredientStacks.of(parts.get(i)).isEmpty()) {
        return false;
      }
    }
    return true;
  }

  /** Gets the material slots for the given recipe from {@link MaterialsCraftingTableRecipe#getGrid()} */
  protected abstract int[] getMaterialSlots(T recipe, Ingredient firstPart);

  @Override
  public List<SlotDisplay> getIngredients(RecipeHolder<T> holder) {
    return holder.value().getGrid().stream().map(Ingredient::optionalIngredientToDisplay).toList();
  }

  @Override
  public void setRecipe(RecipeHolder<T> holder, IRecipeLayoutBuilder builder, ICraftingGridHelper craftingGridHelper, IFocusGroup focuses) {
    T recipe = holder.value();
    ItemStack plainResult = recipe.getPlainResult();

    // if we have just the one part, set the output to match its material
    // TODO: cache any of this in the recipe?
    List<ItemStack> result;
    int[] outputLink;
    List<int[]> partSlots;
    if (recipe.getPartCount() == 1) {
      Ingredient firstPart = recipe.getParts().get(0);
      result = IngredientStacks.of(firstPart).stream().map(variant -> {
        ItemStack stack = plainResult.copy();
        recipe.setMaterial(stack, MaterialRecipeCache.getMaterial(variant));
        return stack;
      }).toList();
      outputLink = getMaterialSlots(recipe, firstPart);
      partSlots = List.of();
      // otherwise, use a display material. allow display tool part if it has just 1 material
    } else {
      // just set a display tool, it should never be seen
      result = List.of(IModifiableDisplay.getDisplayStack(plainResult));
      outputLink = null;
      partSlots = recipe.getParts().stream().map(part -> getMaterialSlots(recipe, part)).toList();
    }

    // using Collectors.toList to ensure we can mutate the list
    List<List<ItemStack>> inputs = recipe.getGrid().stream().map(ingredient -> ingredient.map(IngredientStacks::of).orElse(List.of())).collect(Collectors.toList());

    // if we have a focused tool, use it to filter the inputs to match
    // we just assume the first 9 slots are inputs to avoid needing to make a new list
    ItemStack focus = CategoryUtil.getResultItemFocus(focuses);
    // if we have an output focus, set the input slots to match
    if (!focus.isEmpty()) {
      ToolMaterials materials = ToolMaterials.get(focus);
      // loop through finding all overrides to display, but skip any that are not present on the too
      int partCount = partSlots.size();
      for (int i = 0; i < partCount; i++) {
        // find all inputs matching the material
        MaterialVariant material = materials.get(i);
        List<ItemStack> matchingStacks = IngredientStacks.of(recipe.getParts().get(i)).stream()
          .filter(stack -> material.matchesVariant(MaterialRecipeCache.getMaterial(stack)))
          .toList();
        // if filtered to empty, just display the original stacks
        // this happens if the focus has materials that are not in this recipe
        if (!matchingStacks.isEmpty()) {
          for (int slot : partSlots.get(i)) {
            inputs.set(slot, matchingStacks);
          }
        }
      }
    }
    builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT).addItemStack(plainResult);

    // shapeless needs its width and height set, but we also want to recover those sizes, so calculate it locally
    int width = getWidth(holder);
    int height = getHeight(holder);
    if (width <= 0 || height <= 0) {
      width = height = CategoryUtil.getShapelessSize(inputs.size());
      builder.setShapeless();
    }
    List<IRecipeSlotBuilder> inputSlots = craftingGridHelper.createAndSetInputs(builder, inputs, width, height);
    IRecipeSlotBuilder outputSlot = craftingGridHelper.createAndSetOutputs(builder, result).setSlotName(RESULT_SLOT);

    // create focus links
    if (inputSlots.size() != 9) {
      TConstruct.LOG.error("Failed to create focus link for {} as the layout {} is not 3x3", holder.id(), builder.getClass().getName());
    } else if (outputLink != null) {
      int fWidth = width;
      int fHeight = height;
      builder.createFocusLink(Streams.concat(
        Stream.of(outputSlot),
        Arrays.stream(outputLink).mapToObj(i -> inputSlots.get(craftingGridHelper.getCraftingIndex(i, fWidth, fHeight)))
      ).toArray(IRecipeSlotBuilder[]::new));
    }
  }

  @Override
  public void onDisplayedIngredientsUpdate(RecipeHolder<T> holder, List<IRecipeSlotDrawable> recipeSlots, IFocusGroup focuses) {
    // don't care if only 1 part
    T recipe = holder.value();
    if (recipe.getPartCount() > 1) {
      IRecipeSlotDrawable resultSlot = CategoryUtil.findSlot(recipeSlots, RESULT_SLOT);
      if (resultSlot != null) {
        // TODO: cache this in the recipe instance?
        List<int[]> partSlots = recipe.getParts().stream().map(part -> getMaterialSlots(recipe, part)).toList();
        if (partSlots.size() > 1) {
          int width = getWidth(holder);
          int height = getHeight(holder);
          if (width <= 0 || height <= 0) {
            width = height = CategoryUtil.getShapelessSize(recipe.getGrid().size());
          }
          // find input materials and use to set the output
          ToolMaterials.Builder builder = ToolMaterials.builder();
          for (int[] partSlot : partSlots) {
            ItemStack stack = recipeSlots.get(craftingGridHelper.getCraftingIndex(partSlot[0], width, height)).getDisplayedItemStack().orElse(ItemStack.EMPTY);
            builder.add(MaterialRecipeCache.getMaterial(stack));
          }
          builder.add(recipe.getExtraMaterials());
          ItemStack plainResult = recipe.getPlainResult();
          resultSlot.createDisplayOverrides().addItemStack(builder.build().updateStack(plainResult.copy()));
        }
      }
    }
  }
}
