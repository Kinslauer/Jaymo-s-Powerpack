package slimeknights.tconstruct.library.recipe.modifiers.adding;

import net.minecraft.world.item.crafting.Recipe;
import com.google.common.collect.Streams;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.mantle.recipe.helper.ItemOutput;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.recipe.RecipeResult;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.modifiers.adding.MultilevelModifierRecipe.LevelEntry;
import slimeknights.tconstruct.library.recipe.tinkerstation.TinkerStationRecipeInput;
import slimeknights.tconstruct.library.tools.SlotType.SlotCount;
import slimeknights.tconstruct.library.tools.stack.LazyToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStack;

import java.util.List;
import java.util.stream.Stream;

/**
 * Combination of {@link MultilevelModifierRecipe} into {@link IncrementalModifierRecipe}.
 */
public class MultilevelIncrementalModifierRecipe extends IncrementalModifierRecipe implements MultiNamedRecipe<IDisplayModifierRecipe> {
  public static final RecordLoadable<MultilevelIncrementalModifierRecipe> LOADER = RecordLoadable.create(
    INPUT_FIELD, AMOUNT_FIELD, NEEDED_FIELD,
    TOOLS_FIELD, MAX_TOOL_SIZE_FIELD, RESULT_FIELD, LEFTOVER_FIELD, ALLOW_CRYSTAL_FIELD,
    LevelEntry.LOADABLE.list(1).requiredField("levels", r -> r.levels),
    CHECK_TRAIT_LEVEL_FIELD,
    MultilevelIncrementalModifierRecipe::new);

  private final List<LevelEntry> levels;
  protected MultilevelIncrementalModifierRecipe(Ingredient input, int amountPerInput, int neededPerLevel, Ingredient toolRequirement, int maxToolSize, ModifierId result, ItemOutput leftover, boolean allowCrystal, List<LevelEntry> levels, boolean checkTraitLevel) {
    super(input, amountPerInput, neededPerLevel, toolRequirement, maxToolSize, result, levels.get(0).level(), levels.get(0).slots(), leftover, allowCrystal, checkTraitLevel);
    this.levels = levels;
  }

  @Override
  public RecipeResult<LazyToolStack> getValidatedResult(TinkerStationRecipeInput inv, HolderLookup.Provider registries) {
    ToolStack tool = inv.getTinkerable();

    // fetch the amount from the modifier, will be 0 if we have a full level
    ModifierId modifier = result.id();
    boolean crystal = matchesCrystal(inv);
    ModifierEntry entry = (checkTraitLevel ? tool.getModifiers() : tool.getCraftedModifiers()).getEntry(modifier);
    boolean isNewLevel = crystal || entry.getAmount(0) <= 0;

    // if we are working on a partial level, validate against the current level rather than the level + 1
    int checkLevel = isNewLevel ? getNewLevel(tool) : entry.getLevel();
    LevelEntry levelEntry = LevelEntry.find(levels, checkLevel);

    // no entry means our level is outside the range, so done now
    if (levelEntry == null) {
      return MultilevelModifierRecipe.missingLevelError(levels, checkLevel, result, checkTraitLevel);
    }

    // can skip slots if not adding a new level
    SlotCount slots = null;
    if (isNewLevel) {
      // found our level entry, time to validate slots
      slots = levelEntry.slots();
      Component requirements = checkSlots(tool, slots);
      if (requirements != null) {
        return RecipeResult.failure(requirements);
      }
    }

    // validations pass, time to modify the tool
    tool = tool.copyMaxCount(shrinkToolSlotBy());

    // if a new level, consume slots now that we copied
    if (slots != null) {
      tool.removeSlots(slots);
    }

    // crystal adds 1 level, does not care about amount
    if (crystal) {
      tool.addModifier(modifier, 1);
    } else {
      // for adding amount, we just use the convenient helper method, which will automatically stop at max
      tool.addModifierAmount(modifier, getAvailableAmount(inv, input, amountPerInput), neededPerLevel);
    }

    // ensure no modifier problems
    Component toolValidation = tool.tryValidate();
    if (toolValidation != null) {
      return RecipeResult.failure(toolValidation);
    }

    // successfully added the modifier
    return LazyToolStack.success(tool);
  }

  @Override
  public RecipeSerializer<? extends Recipe<TinkerStationRecipeInput>> getSerializer() {
    return TinkerRecipes.multilevelIncrementalModifier.get();
  }


  /* JEI display */

  private List<NamedRecipe<IDisplayModifierRecipe>> displayRecipes = null;

  @Override
  public List<NamedRecipe<IDisplayModifierRecipe>> getRecipes(Identifier id, HolderLookup.Provider registries) {
    if (displayRecipes == null) {
      // this instance is a proper display recipe for the first level entry, for the rest build display instances with unique requirements keys
      List<Identifier> parent = List.of(id);
      DisplayModifierRecipe.Builder builder = DisplayModifierRecipe.id(id, parent)
        .inputs(getInputs()).resultSlots(getResultSlots()).incremental().checkTraitLevel(checkTraitLevel)
        .isTool(toolRequirement).toolWithoutModifier(getToolWithoutModifier()).toolWithModifier(getToolWithModifier()).maxToolSize(shrinkToolSlotBy());
      displayRecipes = Streams.concat(
        Stream.of(NamedRecipe.<IDisplayModifierRecipe>of(id, parent, this)),
        levels.stream().skip(1).map(levelEntry -> builder.copy(id.withSuffix("/level_" + levelEntry.level().idSuffix()))
          .result(new ModifierEntry(result, levelEntry.level().min()))
          .level(levelEntry.level()).slots(levelEntry.slots()).build())
      ).toList();
    }
    return displayRecipes;
  }
}
