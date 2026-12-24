package slimeknights.tconstruct.plugin.jei.material;

import com.jaymostinkering.neo.common.crafting.IngredientStacks;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.ingredient.ICraftingGridHelper;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.ICraftingCategoryExtension;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.modifiers.modules.capacity.OverslimeModule;
import slimeknights.tconstruct.library.recipe.modifiers.adding.IDisplayModifierRecipe;
import slimeknights.tconstruct.library.recipe.modifiers.adding.OverslimeCraftingTableRecipe;
import slimeknights.tconstruct.library.recipe.modifiers.adding.OverslimeModifierRecipe;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.component.ResourceMap;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.tools.TinkerModifiers;

import java.awt.Color;
import java.util.List;

import static slimeknights.tconstruct.library.recipe.modifiers.adding.IDisplayModifierRecipe.withModifiers;

/** Logic for showing the overslime recipe in the crafting table tab */
public class OverslimeRecipeExtension implements ICraftingCategoryExtension<OverslimeCraftingTableRecipe> {
  private static final String KEY_AMOUNT = TConstruct.makeTranslationKey("recipe", "modifier.amount");
  private static final String KEY_TOOLTIP = TConstruct.makeTranslationKey("recipe", "overslime.tooltip");

  @Override
  public List<SlotDisplay> getIngredients(RecipeHolder<OverslimeCraftingTableRecipe> holder) {
    return List.of(holder.value().getTools().display(), holder.value().getIngredient().display());
  }

  @Override
  public void setRecipe(RecipeHolder<OverslimeCraftingTableRecipe> holder, IRecipeLayoutBuilder builder, ICraftingGridHelper craftingGridHelper, IFocusGroup focuses) {
    builder.setShapeless();
    OverslimeCraftingTableRecipe recipe = holder.value();
    List<List<ItemStack>> inputStacks;
    List<ItemStack> resultStacks;
    List<ItemStack> ingredient = IngredientStacks.of(recipe.getIngredient());

    // if focusing on a tool, make that tool the
    findFocus: {
      IFocus<ItemStack> focus = focuses.getItemStackFocuses().findFirst().orElse(null);
      if (focus != null && focus.getRole() != RecipeIngredientRole.OUTPUT) {
        ItemStack focusStack = focus.getTypedValue().getIngredient();
        if (focusStack.is(TinkerTags.Items.DURABILITY) && ModifierEntries.getLevel(focusStack, TinkerModifiers.overslime.id()) > 0) {
          inputStacks = List.of(List.of(focusStack.copyWithCount(1)), ingredient);
          ItemStack result = focusStack.copyWithCount(1);
          ToolStack tool = ToolStack.from(result);
          OverslimeModule.INSTANCE.addAmount(tool, recipe.getRestoreAmount());
          resultStacks = List.of(result);
          break findFocus;
        }
      }
      // non-focused inputs
      ModifierEntries result = ModifierEntries.create(OverslimeModifierRecipe.RESULT);
      // inputs includes tools without the restored overslime, but this recipe requires inputs to have overslime
      inputStacks = List.of(ingredient.stream().map(IDisplayModifierRecipe.MAP_TOOL_STACK_FOR_RENDERING)
        .map(stack -> withModifiers(stack, 1, result))
        .toList(), ingredient);
      // tools with overslime
      Identifier overslime = TinkerModifiers.overslime.id().id();
      int restoreAmount = recipe.getRestoreAmount();
      resultStacks = ingredient.stream().map(IDisplayModifierRecipe.MAP_TOOL_STACK_FOR_RENDERING)
        .map(stack -> withModifiers(stack, 1, result, data -> ResourceMap.put(data, TinkerData.MODIFIER_CAPACITY, overslime, restoreAmount)))
        .toList();
    }

    // build the grid
    // need to recreate a lot of this to change the slot types
    // TODO: worth considering making the first input slot a catalyst, just requires reimplementing the slot creation
    List<IRecipeSlotBuilder> inputs = craftingGridHelper.createAndSetInputs(builder, inputStacks, 2, 2);
    IRecipeSlotBuilder output = builder.addSlot(RecipeIngredientRole.RENDER_ONLY, 95, 19).setOutputSlotBackground().addItemStacks(resultStacks);
    if (inputs.size() < 9) {
      TConstruct.LOG.error("Failed to create focus link for {} as the layout {} is not 3x3", holder.id(), builder.getClass().getName());
    } else {
      builder.createFocusLink(inputs.get(craftingGridHelper.getCraftingIndex(0, 2, 2)), output);
    }
  }

  @Override
  public void createRecipeExtras(RecipeHolder<OverslimeCraftingTableRecipe> recipe, IRecipeExtrasBuilder builder, ICraftingGridHelper craftingGridHelper, IFocusGroup focuses) {
    int restoreAmount = recipe.value().getRestoreAmount();
    builder.addText(Component.translatable(KEY_AMOUNT, restoreAmount), 57, 9)
      .setPosition(60, 44).setColor(Color.GRAY.getRGB())
      .setTooltip(Component.translatable(KEY_TOOLTIP, restoreAmount));
  }
}
