package slimeknights.tconstruct.plugin.jei;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotRichTooltipCallback;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.ApiStatus.Internal;
import slimeknights.mantle.client.SafeClientAccess;
import slimeknights.mantle.plugin.jei.NamedRecipeCategory;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.molding.MoldingRecipe;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;

/** Recipe category for {@link MoldingRecipe} */
@Internal
public class MoldingRecipeCategory extends NamedRecipeCategory<MoldingRecipe> {
  private static final Identifier BACKGROUND_LOC = TConstruct.getResource("textures/gui/jei/casting.png");
  private static final Component TITLE = TConstruct.makeTranslation("jei", "molding.title");
  private static final Component TOOLTIP_PATTERN_CONSUMED = Component.translatable(TConstruct.makeTranslationKey("jei", "molding.pattern_consumed"));
  private static final IRecipeSlotRichTooltipCallback PATTERN_CONSUMED_TOOLTIP = (slot, tooltip) -> tooltip.add(TOOLTIP_PATTERN_CONSUMED);

  private final IDrawable table, basin, downArrow, upArrow;
  public MoldingRecipeCategory(IGuiHelper helper) {
    super(TConstructJEIConstants.MOLDING, TITLE, helper.createDrawableItemLike(TinkerSmeltery.blankSandCast), 70, 57);
    this.table = helper.createDrawable(BACKGROUND_LOC, 117, 0, 16, 16);
    this.basin = helper.createDrawable(BACKGROUND_LOC, 117, 16, 16, 16);
    this.downArrow = helper.createDrawable(BACKGROUND_LOC, 70, 55, 6, 6);
    this.upArrow = helper.createDrawable(BACKGROUND_LOC, 76, 55, 6, 6);
  }

  @Override
  public void createRecipeExtras(IRecipeExtrasBuilder builder, NamedRecipe<MoldingRecipe> holder, IFocusGroup focuses) {
    MoldingRecipe recipe = holder.recipe();
    builder.addRecipeArrowWidget().setPosition(24, 23);
    builder.addDrawableWidget(recipe.getPattern().isEmpty() ? upArrow : downArrow).setPosition(8, 17);
    IDrawable block = recipe.getType() == TinkerRecipes.moldingBasinType.get() ? basin : table;
    builder.addDrawableWidget(block).setPosition(3, 40);

    // if no mold, we "pickup" the item, so draw no table
    if (!recipe.getPattern().isEmpty()) {
      builder.addDrawableWidget(block).setPosition(51, 40);
    }
  }

  @Override
  public void setRecipe(IRecipeLayoutBuilder builder, NamedRecipe<MoldingRecipe> holder, IFocusGroup focuses) {
    MoldingRecipe recipe = holder.recipe();
    // basic input output
    builder.addInputSlot(3, 24).addIngredients(recipe.getMaterial());
    builder.addOutputSlot(51, 24).addItemStack(recipe.getResultItem(SafeClientAccess.getRegistryAccess()));

    // if we have a mold, we are pressing into the table, so draw pressed item on input and output
    Ingredient pattern = recipe.getPattern();
    if (!pattern.isEmpty()) {
      boolean patternConsumed = recipe.isPatternConsumed();
      IRecipeSlotBuilder inputSlot = builder.addSlot(patternConsumed ? RecipeIngredientRole.INPUT : RecipeIngredientRole.CRAFTING_STATION, 3, 1)
        .addIngredients(pattern);
      if (patternConsumed) {
        inputSlot.addRichTooltipCallback(PATTERN_CONSUMED_TOOLTIP);
      } else {
        IRecipeSlotBuilder preservedSlot = builder.addSlot(RecipeIngredientRole.RENDER_ONLY, 51, 8).addIngredients(pattern);
        builder.createFocusLink(inputSlot, preservedSlot);
      }
    }
  }
}
