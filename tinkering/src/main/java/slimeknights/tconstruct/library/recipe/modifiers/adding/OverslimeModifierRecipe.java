package slimeknights.tconstruct.library.recipe.modifiers.adding;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import net.minecraft.world.item.crafting.Recipe;
import lombok.Getter;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.modifiers.modules.capacity.OverslimeModule;
import slimeknights.tconstruct.library.recipe.RecipeResult;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.modifiers.ModifierRecipeLookup;
import slimeknights.tconstruct.library.recipe.tinkerstation.ITinkerStationRecipe;
import slimeknights.tconstruct.library.recipe.tinkerstation.TinkerStationRecipeInput;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.component.ResourceMap;
import slimeknights.tconstruct.library.tools.stack.LazyToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.tools.TinkerModifiers;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;

import static slimeknights.tconstruct.library.recipe.modifiers.adding.IDisplayModifierRecipe.withModifiers;

/**
 * Recipe to add overslime to a tool.
 * @see OverslimeCraftingTableRecipe
 * @see OverslimeModifierRecipeBuilder
 */
public class OverslimeModifierRecipe implements ITinkerStationRecipe, IDisplayModifierRecipe {
  private static final RecipeResult<LazyToolStack> AT_CAPACITY = RecipeResult.failure(TConstruct.makeTranslationKey("recipe", "overslime.at_capacity"));
  private static final String KEY_AMOUNT = TConstruct.makeTranslationKey("recipe", "modifier.amount");
  public static final RecordLoadable<OverslimeModifierRecipe> LOADER = RecordLoadable.create(
    Loadables.ITEM_INGREDIENT_NONEMPTY.defaultField("tools", Ingredients.of(TinkerTags.Items.DURABILITY), true, r -> r.tools),
    Loadables.ITEM_INGREDIENT_NONEMPTY.requiredField("ingredient", r -> r.ingredient),
    IntLoadable.FROM_ONE.requiredField("restore_amount", r -> r.restoreAmount),
    OverslimeModifierRecipe::new);

  private final Ingredient tools;
  private final Ingredient ingredient;
  private final int restoreAmount;
  @Getter
  private final Component variant;

  @Internal
  protected OverslimeModifierRecipe(Ingredient tools, Ingredient ingredient, int restoreAmount) {
    this.tools = tools;
    this.ingredient = ingredient;
    this.restoreAmount = restoreAmount;
    this.variant = Component.translatable(KEY_AMOUNT, restoreAmount);
    ModifierRecipeLookup.addRecipeModifier(null, TinkerModifiers.overslime);
  }

  @Override
  public boolean matches(TinkerStationRecipeInput inv, Level world) {
    if (!tools.test(inv.getTinkerableStack())) {
      return false;
    }
    // must find at least one slime, but multiple is fine, as is empty slots
    return IncrementalModifierRecipe.containsOnlyIngredient(inv, ingredient);
  }

  @Override
  public RecipeResult<LazyToolStack> getValidatedResult(TinkerStationRecipeInput inv, HolderLookup.Provider registries) {
    ToolStack tool = inv.getTinkerable();
    ModifierId overslime = TinkerModifiers.overslime.id();
    // if the tool lacks true overslime, add overslime
    if (tool.getCraftedModifiers().getLevel(overslime) == 0) {
      // however, if we have overslime though a trait and reached our cap, also do nothing
      if (tool.getModifierLevel(overslime) > 0 && OverslimeModule.INSTANCE.getAmount(tool) >= OverslimeModule.getCapacity(tool)) {
        return AT_CAPACITY;
      }
      // truely add overslime, this will cost a slime crystal if full durability
      tool = tool.copyMaxCount(shrinkToolSlotBy());
      tool.addModifier(overslime, 1);
    } else {
      // ensure we are not at the cap already
      if (OverslimeModule.INSTANCE.getAmount(tool) >= OverslimeModule.getCapacity(tool)) {
        return AT_CAPACITY;
      }
      // copy the tool as we will change it later
      tool = tool.copyMaxCount(shrinkToolSlotBy());
    }

    // see how much value is available, update overslime to the max possible
    int available = IncrementalModifierRecipe.getAvailableAmount(inv, ingredient, restoreAmount);
    OverslimeModule.INSTANCE.addAmount(tool, available);
    return LazyToolStack.success(tool);
  }

  @Override
  public void updateInputs(LazyToolStack result, TinkerStationRecipeInput.Mutable inv, boolean isServer) {
    ToolStack tool = inv.getTinkerable();
    // how much did we actually consume?
    // if the original tool did not have overslime, its treated as having no slime
    int maxNeeded = OverslimeModule.INSTANCE.getAmount(result.getTool()) - OverslimeModule.INSTANCE.getAmount(tool);
    IncrementalModifierRecipe.updateInputs(inv, ingredient, maxNeeded, restoreAmount * OverslimeModule.getOverworkedBonus(tool), ItemStack.EMPTY);
  }

  @Override
  public RecipeSerializer<? extends Recipe<TinkerStationRecipeInput>> getSerializer() {
    return TinkerRecipes.overslimeModifier.get();
  }


  /* JEI display */
  /** Cache of modifier result, same for all overslime */
  public static final ModifierEntry RESULT = new ModifierEntry(TinkerModifiers.overslime, 1);
  /** Cache of input and output tools for display */
  private List<ItemStack> toolWithoutModifier, toolWithModifier = null;

  @Override
  public int getInputCount() {
    return 1;
  }

  @Override
  public List<ItemStack> getDisplayItems(int slot) {
    if (slot == 0) {
      return List.of(Ingredients.getItems(ingredient));
    }
    return List.of();
  }

  @Override
  public boolean isTool(ItemStack check) {
    return tools.test(check);
  }

  @Override
  public List<ItemStack> getToolWithoutModifier() {
    if (toolWithoutModifier == null) {
      // ensure tools are the proper stack size for without
      int maxSize = shrinkToolSlotBy();
      toolWithoutModifier = Arrays.stream(Ingredients.getItems(this.tools)).map(MAP_TOOL_STACK_FOR_RENDERING).map(stack -> {
        // only copy if something changes
        int stackMax = stack.getMaxStackSize();
        if (stackMax > 1) {
          return stack.copyWithCount(Math.min(maxSize, stackMax));
        }
        return stack;
      }).toList();
    }
    return toolWithoutModifier;
  }

  @Override
  public List<ItemStack> getToolWithModifier() {
    if (toolWithModifier == null) {
      ModifierEntries result = ModifierEntries.create(RESULT);
      int maxSize = shrinkToolSlotBy();
      Identifier overslime = TinkerModifiers.overslime.id().id();
      toolWithModifier = getToolWithoutModifier().stream()
        .map(stack -> withModifiers(stack, maxSize, result, data -> ResourceMap.put(data, TinkerData.MODIFIER_CAPACITY, overslime, restoreAmount)))
        .toList();
    }
    return toolWithModifier;
  }

  @Override
  public ModifierEntry getDisplayResult() {
    return RESULT;
  }

  @Nullable
  @Override
  public Component canApply(ToolStackView tool) {
    // any tool can get overslime; not bothering to check overslime amount
    return null;
  }

  @Override
  public void applyModifier(ToolStack tool) {
    ModifierId overslime = TinkerModifiers.overslime.id();
    if (tool.getCraftedModifiers().getLevel(overslime) == 0) {
      tool.addModifier(overslime, 1);
    }
    OverslimeModule.INSTANCE.addAmount(tool, restoreAmount);
  }

  @Override
  public boolean shouldDisplayValidate() {
    return false;
  }
}
