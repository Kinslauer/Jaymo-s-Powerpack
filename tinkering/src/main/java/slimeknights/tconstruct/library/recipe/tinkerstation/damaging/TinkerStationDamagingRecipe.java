package slimeknights.tconstruct.library.recipe.tinkerstation.damaging;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.util.RegistryHelper;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.recipe.RecipeResult;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.modifiers.adding.IncrementalModifierRecipe;
import slimeknights.tconstruct.library.recipe.tinkerstation.IDisplayToolTinkering;
import slimeknights.tconstruct.library.recipe.tinkerstation.ITinkerStationRecipe;
import slimeknights.tconstruct.library.recipe.tinkerstation.TinkerStationRecipeInput;
import slimeknights.tconstruct.library.tools.component.StatValues;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.item.IModifiableDisplay;
import slimeknights.tconstruct.library.tools.stack.LazyToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stat.ToolStats;

import java.util.List;

/** Recipe for damaging a tool in the tinker station. */
public class TinkerStationDamagingRecipe implements ITinkerStationRecipe, IDisplayToolTinkering {
  public static final RecordLoadable<TinkerStationDamagingRecipe> LOADER = RecordLoadable.create(
    Loadables.ITEM_INGREDIENT_NONEMPTY.requiredField("ingredient", r -> r.ingredient),
    IntLoadable.FROM_ONE.requiredField("damage_amount", r -> r.damageAmount),
    TinkerStationDamagingRecipe::new);
  private static final RecipeResult<LazyToolStack> BROKEN = RecipeResult.failure(TConstruct.makeTranslationKey("recipe", "damaging.broken"));
  private static final Component TITLE = TConstruct.makeTranslation("recipe", "tool_damaging");
  private static final Component TOOLTIP = TConstruct.makeTranslation("recipe", "tool_damaging.tooltip");
  private static final String KEY_AMOUNT = TConstruct.makeTranslationKey("recipe", "modifier.amount");

  private final Ingredient ingredient;
  private final int damageAmount;
  private final Component amountText;

  public TinkerStationDamagingRecipe(Ingredient ingredient, int damageAmount) {
    this.ingredient = ingredient;
    this.damageAmount = damageAmount;
    this.amountText = Component.translatable(KEY_AMOUNT, damageAmount);
  }

  @Override
  public boolean matches(TinkerStationRecipeInput inv, Level world) {
    if (!inv.getTinkerableStack().is(TinkerTags.Items.DURABILITY)) {
      return false;
    }
    // must find at least one input, but multiple is fine, as is empty slots
    return IncrementalModifierRecipe.containsOnlyIngredient(inv, ingredient);
  }

  @Override
  public RecipeResult<LazyToolStack> getValidatedResult(TinkerStationRecipeInput inv, HolderLookup.Provider registries) {
    ToolStack tool = inv.getTinkerable();
    if (tool.isBroken()) {
      return BROKEN;
    }
    // simply damage the tool directly
    tool = tool.copyWithCount(1);
    int maxDamage = IncrementalModifierRecipe.getAvailableAmount(inv, ingredient, damageAmount);
    ItemStack tinkerable = inv.getTinkerableStack();
    ToolDamageUtil.directDamage(tool, maxDamage, null, tinkerable);
    return LazyToolStack.success(tool);
  }

  @Override
  public int shrinkToolSlotBy() {
    return 1;
  }

  @Override
  public void updateInputs(LazyToolStack result, TinkerStationRecipeInput.Mutable inv, boolean isServer) {
    // how much did we actually consume?
    int damageTaken = result.getTool().getDamage() - inv.getTinkerable().getDamage();
    IncrementalModifierRecipe.updateInputs(inv, ingredient, damageTaken, damageAmount, ItemStack.EMPTY);
  }

  @Override
  public RecipeSerializer<? extends Recipe<TinkerStationRecipeInput>> getSerializer() {
    return TinkerRecipes.tinkerStationDamaging.get();
  }


  /* JEI */

  /** Tools for display in JEI */
  private List<ItemStack> toolWithoutModifier, toolWithModifier;

  @Override
  public Component getTitle() {
    return TITLE;
  }

  @Override
  public Component getTooltip() {
    return TOOLTIP;
  }

  @Override
  public boolean isToolCatalyst() {
    return true;
  }

  @Override
  public Component getVariant() {
    return amountText;
  }

  @Override
  public int getMaxToolSize() {
    return 1;
  }

  @Override
  public int getInputCount() {
    return 1;
  }

  @Override
  public List<ItemStack> getDisplayItems(int slot) {
    return slot == 0 ? List.of(Ingredients.getItems(ingredient)) : List.of();
  }

  @Override
  public List<ItemStack> getToolWithoutModifier() {
    if (toolWithoutModifier == null) {
      // set durability on each tool to 1000, covers most instances
      StatValues stats = StatValues.builder().set(ToolStats.DURABILITY, 1000).build();
      toolWithoutModifier = RegistryHelper.getTagValueStream(BuiltInRegistries.ITEM, TinkerTags.Items.DURABILITY)
        .map(item -> {
          if (item instanceof IModifiableDisplay modifiable) {
            ItemStack stack = modifiable.getRenderTool().copy();
            stack.set(TinkerData.TOOL_STATS, stats);
            return stack;
          }
          return ItemStack.EMPTY;
        })
        .filter(stack -> !stack.isEmpty())
        .toList();
    }
    return toolWithoutModifier;
  }

  @Override
  public List<ItemStack> getToolWithModifier() {
    if (toolWithModifier == null) {
      toolWithModifier = getToolWithoutModifier().stream()
        .map(stack -> {
          stack = stack.copy();
          stack.set(DataComponents.DAMAGE, damageAmount);
          return stack;
        }).toList();
    }
    return toolWithModifier;
  }

  @Override
  public boolean isTool(ItemStack check) {
    return check.is(TinkerTags.Items.DURABILITY);
  }

  @Override
  public RecipeResult<ItemStack> onFocused(ItemStack focus) {
    ToolStack tool = ToolStack.copyFrom(focus);
    ToolDamageUtil.directDamage(tool, damageAmount, null, focus);
    return RecipeResult.success(tool.getStack());
  }
}
