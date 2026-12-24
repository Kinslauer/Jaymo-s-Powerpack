package slimeknights.tconstruct.plugin.jei;

import com.jaymostinkering.neo.common.crafting.IngredientStacks;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.ApiStatus.Internal;
import org.joml.Matrix3x2fStack;
import slimeknights.mantle.plugin.jei.NamedRecipeCategory;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.modifiers.hook.build.CraftCountModifierHook;
import slimeknights.tconstruct.library.recipe.tinkerstation.building.ToolBuildingRecipe;
import slimeknights.tconstruct.library.tools.item.IModifiableDisplay;
import slimeknights.tconstruct.library.tools.layout.LayoutSlot;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;
import slimeknights.tconstruct.library.tools.part.IToolPart;
import slimeknights.tconstruct.plugin.jei.util.CategoryUtil;
import slimeknights.tconstruct.tools.TinkerTools;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static slimeknights.tconstruct.library.recipe.tinkerstation.building.ToolBuildingRecipe.SLOT_SIZE;
import static slimeknights.tconstruct.library.recipe.tinkerstation.building.ToolBuildingRecipe.X_OFFSET;
import static slimeknights.tconstruct.library.recipe.tinkerstation.building.ToolBuildingRecipe.Y_OFFSET;

/** Category to display {@link ToolBuildingRecipe} in JEI. */
@Internal
public class ToolBuildingCategory extends NamedRecipeCategory<ToolBuildingRecipe> {
  private static final Identifier BACKGROUND_LOC = TConstruct.getResource("textures/gui/jei/tinker_station.png");
  private static final Component TITLE = TConstruct.makeTranslation("jei", "tinkering.tool_building");
  private static final Component ANVIL = TConstruct.makeTranslation("jei", "tinkering.tool_building.anvil");
  private final IDrawable anvil, slotBorder;
  private static final int WIDTH = 134;
  private static final int HEIGHT = 66;
  private static final int ITEM_SIZE = 16;
  /** Name for the slot containing the tool to help us find it in {@link #onDisplayedIngredientsUpdate(NamedRecipe, List, IFocusGroup)} */
  private static final String RESULT_SLOT = "result";
  /** Prefix for the slots containing the tool parts to help us find it in {@link #onDisplayedIngredientsUpdate(NamedRecipe, List, IFocusGroup)} */
  private static final String PART_SLOT_PREFIX = "tool_part_";

  public ToolBuildingCategory(IGuiHelper guiHelper) {
    super(TConstructJEIConstants.TOOL_BUILDING, TITLE, guiHelper.createDrawableItemStack(TinkerTools.pickaxe.get().getRenderTool()), WIDTH, HEIGHT);
    this.slotBorder = guiHelper.createDrawable(BACKGROUND_LOC, 162, 59, SLOT_SIZE, SLOT_SIZE);
    this.anvil = guiHelper.createDrawable(BACKGROUND_LOC, 128, 61, ITEM_SIZE, ITEM_SIZE);
  }

  @Override
  public void createRecipeExtras(IRecipeExtrasBuilder builder, NamedRecipe<ToolBuildingRecipe> recipe, IFocusGroup focuses) {
    builder.addRecipeArrowWidget().setPosition(74, 22);
    if (recipe.recipe().requiresAnvil()) {
      builder.addDrawableWidget(anvil).setPosition(76, 44).setTooltip(ANVIL);
    }
  }

  @Override
  public void setRecipe(IRecipeLayoutBuilder builder, NamedRecipe<ToolBuildingRecipe> holder, IFocusGroup focuses) {
    ToolBuildingRecipe recipe = holder.recipe();
    List<List<ItemStack>> toolParts = recipe.getAllToolParts();
    List<List<ItemStack>> partsAndExtras = Stream.concat(
      toolParts.stream(),
      recipe.getExtraRequirements().stream().map(IngredientStacks::of)
    ).collect(Collectors.toList()); // using collectors.toList to ensure we can mutate the list

    // if we have parts, and there is a focus, use that to override the materials on the parts
    int partCount = toolParts.size();
    if (partCount > 0) {
      ItemStack focus = CategoryUtil.getResultItemFocus(focuses);
      // if we have an output focus, set the input slots to match
      if (!focus.isEmpty()) {
        List<IToolPart> parts = recipe.getToolParts();
        ToolMaterials materials = ToolMaterials.get(focus);
        for (int i = 0; i < partCount; i++) {
          IMaterialItem part = parts.get(i);
          MaterialVariant material = materials.get(i);
          if (part.canUseMaterial(material.holder())) {
            partsAndExtras.set(i, List.of(part.withMaterialForDisplay(material)));
          }
        }
      }
    }

    // start building the layout
    List<LayoutSlot> layoutSlots = recipe.getLayoutSlots();
    int missingSlots = partsAndExtras.size() - layoutSlots.size();

    if (missingSlots < 0) {
      partsAndExtras = new ArrayList<>(partsAndExtras);
      for (int additionalItem = 0; additionalItem > missingSlots; additionalItem--){
        // just add nothing to fill the empty slots
        partsAndExtras.add(List.of(ItemStack.EMPTY));
      }
    }

    IRecipeSlotBuilder firstSlot = null;
    for (int i = 0; i < layoutSlots.size(); i++) {
      IRecipeSlotBuilder slot = builder.addInputSlot(layoutSlots.get(i).getX() + X_OFFSET, layoutSlots.get(i).getY() + Y_OFFSET)
        .addItemStacks(partsAndExtras.get(i));
      if (i < partCount) {
        slot.setSlotName(PART_SLOT_PREFIX + i);
      }
      if (i == 0) {
        firstSlot = slot;
      }
    }

    // create a focus link between result and first slot if same size
    List<ItemStack> result = recipe.getDisplayOutput();
    IRecipeSlotBuilder resultSlot = builder.addOutputSlot(WIDTH - 26, 23)
      .addItemStacks(result).setSlotName(RESULT_SLOT).setOutputSlotBackground();
    if (partCount == 0 && result.size() > 1 && partsAndExtras.get(0).size() == result.size()) {
      builder.createFocusLink(resultSlot, firstSlot);
    }

    // add hidden materials as a hidden input for recipe lookup
    List<ItemStack> hiddenInputs = recipe.getHiddenInputs();
    if (!hiddenInputs.isEmpty()) {
      builder.addInvisibleIngredients(RecipeIngredientRole.INPUT).addItemStacks(hiddenInputs);
    }
  }

  @Override
  public void onDisplayedIngredientsUpdate(NamedRecipe<ToolBuildingRecipe> holder, List<IRecipeSlotDrawable> recipeSlots, IFocusGroup focuses) {
    ToolBuildingRecipe recipe = holder.recipe();
    // no input slots means we may be using a focus link instead, either way no work to do
    IRecipeSlotDrawable resultSlot = CategoryUtil.findSlot(recipeSlots, RESULT_SLOT);
    List<IRecipeSlotDrawable> inputSlots = CategoryUtil.filterSlots(recipeSlots, PART_SLOT_PREFIX);
    if (resultSlot != null && !inputSlots.isEmpty()) {
      List<IToolPart> parts = recipe.getToolParts();
      ToolMaterials.Builder builder = ToolMaterials.builder();
      for (int i = 0; i < parts.size(); i++) {
        builder.add(parts.get(i).getMaterial(inputSlots.get(i).getDisplayedItemStack().orElse(ItemStack.EMPTY)));
      }
      builder.add(recipe.getExtraMaterials());
      resultSlot.createDisplayOverrides().addItemStack(CraftCountModifierHook.copyMaterials(builder.build(), recipe.getOutput(), recipe.getOutputCount()));
    }
  }

  @Override
  public void draw(NamedRecipe<ToolBuildingRecipe> holder, IRecipeSlotsView recipeSlotsView, GuiGraphicsExtractor graphics, double mouseX, double mouseY) {
    ToolBuildingRecipe recipe = holder.recipe();
    // first, draw the item background
    ItemStack outputStack = recipe.getOutput() instanceof IModifiableDisplay modifiable ? modifiable.getRenderTool() : recipe.getOutput().asItem().getDefaultInstance();
    Matrix3x2fStack renderPose = graphics.pose();
    renderPose.pushMatrix();
    renderPose.translate(5, 6.5f);
    renderPose.scale(3.7f, 3.7f);
    graphics.item(outputStack, 0, 0);
    renderPose.popMatrix();

    // next, overlay the item with transparent grey, makes it appear transparent
    drawFaded(graphics, 5, 6, 122, 77, 70, 60, 0.82f);

    // next, draw slot backgrounds very transparent
    // need to offset by 1 because the inventory slot icons are 18x18
    for (LayoutSlot layoutSlot : recipe.getLayoutSlots()) {
      drawFaded(graphics, layoutSlot.getX() + X_OFFSET - 1, layoutSlot.getY() + Y_OFFSET - 1, 144, 59, SLOT_SIZE, SLOT_SIZE, 0.28f);
    }
    // finally, draw slot borders opaque
    for (LayoutSlot layoutSlot : recipe.getLayoutSlots()) {
      this.slotBorder.draw(graphics, layoutSlot.getX() + X_OFFSET - 1, layoutSlot.getY() + Y_OFFSET - 1);
    }
  }

  /** Draws part of the station's picture see-through */
  private static void drawFaded(GuiGraphicsExtractor graphics, int x, int y, int u, int v, int width, int height, float alpha) {
    graphics.blit(RenderPipelines.GUI_TEXTURED, BACKGROUND_LOC, x, y, u, v, width, height, 256, 256, ARGB.white(alpha));
  }
}
