package slimeknights.tconstruct.tables.recipe;

import net.minecraft.world.item.crafting.Recipe;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.modifiers.hook.behavior.RepairFactorModifierHook;
import slimeknights.tconstruct.library.recipe.RecipeResult;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.display.RecipeSlot;
import slimeknights.tconstruct.library.recipe.display.RecipeSlots;
import slimeknights.tconstruct.library.recipe.material.MaterialRecipe;
import slimeknights.tconstruct.library.recipe.tinkerstation.IDisplayCraftingTinkering;
import slimeknights.tconstruct.library.recipe.tinkerstation.ITinkerStationRecipe;
import slimeknights.tconstruct.library.recipe.tinkerstation.TinkerStationRecipeInput;
import slimeknights.tconstruct.library.tools.component.StatValues;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.library.tools.definition.ToolDefinition;
import slimeknights.tconstruct.library.tools.definition.module.material.MaterialRepairToolHook;
import slimeknights.tconstruct.library.tools.helper.ToolBuildHandler;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.part.IRepairKitItem;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.tools.stack.LazyToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stat.ToolStats;
import slimeknights.tconstruct.tools.TinkerToolParts;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;

/**
 * Recipe for repairing tools in the tinker station or anvil.
 * Handles calls to {@link slimeknights.tconstruct.library.modifiers.hook.behavior.MaterialRepairModifierHook} and {@link MaterialRepairToolHook}.
 * @see CraftingTableRepairKitRecipe
 */
@RequiredArgsConstructor
public class TinkerStationRepairRecipe implements ITinkerStationRecipe, MultiNamedRecipe<IDisplayCraftingTinkering> {
  public static final Component TITLE = TConstruct.makeTranslation("recipe", "tool_repair");
  private static final Component TOOLTIP = TConstruct.makeTranslation("recipe", "tool_repair.tooltip");
  private static final List<Component> INFORMATION = List.of(TITLE, TConstruct.makeTranslation("recipe", "tool_repair.crafting_table").withStyle(ChatFormatting.GRAY));
  public static final Component REPAIRED = TConstruct.makeTranslation("recipe", "tool_repair.fully_repaired");
  protected static final RecipeResult<LazyToolStack> FULLY_REPAIRED = RecipeResult.failure(REPAIRED);
  /** No action int consumer for recipe result */
  private static final IntConsumer NO_ACTION = i -> {};

  /**
   * Gets the material for the given slot
   * @param inv   Inventory instance
   * @param slot  Slot
   * @return  Material amount
   */
  protected static MaterialId getMaterialFrom(TinkerStationRecipeInput inv, int slot) {
    // try repair kit first
    ItemStack item = inv.getInput(slot);
    if (item.getItem() instanceof IRepairKitItem kit) {
      return kit.getMaterial(item).material();
    }
    // material recipe fallback
    MaterialRecipe recipe = inv.getInputMaterial(slot);
    if (recipe != null) {
      return recipe.getMaterial().material();
    }
    return MaterialId.UNKNOWN;
  }

  /** Gets the amount to repair given the passed tool */
  protected float getRepairAmount(ToolStackView tool, MaterialId repairMaterial) {
    return MaterialRepairToolHook.repairAmount(tool, repairMaterial);
  }

  /** Gets the amount to repair per item */
  protected float getRepairPerItem(ToolStack tool, TinkerStationRecipeInput inv, int slot, MaterialId repairMaterial) {
    // repair stat may be null in the modifier repair recipe
    float amount = getRepairAmount(tool, repairMaterial);
    if (amount > 0) {
      ItemStack stack = inv.getInput(slot);
      // repair kit first
      if (stack.getItem() instanceof IRepairKitItem kit) {
        // multiply by repair kit value, divide again by the repair factor to get the final percent
        return amount * kit.getRepairAmount() / MaterialRecipe.INGOTS_PER_REPAIR;
      } else {
        // material recipe fallback
        MaterialRecipe recipe = inv.getInputMaterial(slot);
        if (recipe != null) {
          return recipe.scaleRepair(amount);
        }
      }
    }
    return 0;
  }

  @Override
  public boolean matches(TinkerStationRecipeInput inv, Level world) {
    // must be repairable
    ItemStack tinkerable = inv.getTinkerableStack();
    // must be repairable and multipart to use this recipe
    // if its not multipart, different recipe will be used to repair it (as it has a dedicated repair item)
    if (tinkerable.isEmpty() || !tinkerable.is(TinkerTags.Items.DURABILITY)) {
      return false;
    }
    // cannot repair if not damaged, this allows it to defer to other recipes such as part swapping
    ToolStack tool = inv.getTinkerable();
    if (!tool.isBroken() && tool.getDamage() == 0) {
      return false;
    }

    // validate materials
    MaterialId material = null;
    for (int i = 0; i < inv.getInputCount(); i++) {
      // skip empty slots
      ItemStack stack = inv.getInput(i);
      if (stack.isEmpty()) {
        continue;
      }

      // ensure we have a material
      MaterialId inputMaterial = getMaterialFrom(inv, i);
      if (inputMaterial.equals(MaterialId.UNKNOWN)) {
        return false;
      }

      // on first match, store and validate the material. For later matches, just ensure material matches
      if (material == null) {
        material = inputMaterial;
        if (!MaterialRepairToolHook.canRepairWith(tool, material)) {
          return false;
        }
      } else if (!material.equals(inputMaterial)) {
        return false;
      }
    }

    // must have a material (will only be null if all slots were empty at this point)
    return material != null;
  }

  @Override
  public int shrinkToolSlotBy() {
    return 1;
  }

  @Override
  public RecipeResult<LazyToolStack> getValidatedResult(TinkerStationRecipeInput inv, HolderLookup.Provider registries) {
    ToolStack tool = inv.getTinkerable();
    if (tool.getDefinition() == ToolDefinition.EMPTY) {
      return RecipeResult.pass();
    }
    // ensure input needs repair
    if (!tool.isBroken() && tool.getDamage() == 0) {
      return FULLY_REPAIRED;
    }

    // first, determine how much we can repair
    int repairNeeded = tool.getDamage();
    int repairRemaining = repairNeeded;

    // iterate stacks, adding up amount we can repair, assumes the material is correct per #matches()
    for (int i = 0; i < inv.getInputCount() && repairRemaining > 0; i++) {
      repairRemaining -= repairFromSlot(tool, inv, repairRemaining, i, NO_ACTION);
    }

    // did we actually repair something?
    if (repairRemaining < repairNeeded) {
      tool = tool.copyWithCount(1);
      ToolDamageUtil.repair(tool, repairNeeded - repairRemaining);

      // repair remaining can be negative
      return LazyToolStack.success(tool);
    }

    // for some odd reason, did not repair anything
    return RecipeResult.pass();
  }

  @Override
  public void updateInputs(LazyToolStack result, TinkerStationRecipeInput.Mutable inv, boolean isServer) {
    ToolStack inputTool = ToolStack.from(inv.getTinkerableStack());

    // iterate stacks, removing items as we repair
    int repairRemaining = inputTool.getDamage() - result.getTool().getDamage();
    for (int i = 0; i < inv.getInputCount() && repairRemaining > 0; i++) {
      final int slot = i;
      repairRemaining -= repairFromSlot(inputTool, inv, repairRemaining, i, count -> inv.shrinkInput(slot, count));
    }

    if (repairRemaining > 0) {
      TConstruct.LOG.error("Recipe repair on {} consumed too few items. {} durability unaccounted for", result, repairRemaining);
    }
  }

  /**
   * Gets the amount to repair from the given slot
   * @param tool            Tool instance
   * @param inv             Inventory instance
   * @param repairNeeded    Amount of remaining repair needed
   * @param slot            Input slot
   * @param amountConsumer  Action to perform on repair, input is the amount consumed
   * @return  Repair from this slot
   */
  protected int repairFromSlot(ToolStack tool, TinkerStationRecipeInput inv, int repairNeeded, int slot, IntConsumer amountConsumer) {
    ItemStack stack = inv.getInput(slot);
    if (!stack.isEmpty()) {
      // we have a recipe with matching stack, find out how much we can repair
      MaterialId repairMaterial = getMaterialFrom(inv, slot);
      if (!repairMaterial.equals(MaterialId.UNKNOWN)) {
        float durabilityPerItem = getRepairPerItem(tool, inv, slot, repairMaterial);
        if (durabilityPerItem > 0) {
          // adjust the factor based on modifiers
          // main example is wood, +25% per level
          durabilityPerItem = RepairFactorModifierHook.getRepairFactor(tool, durabilityPerItem);
          if (durabilityPerItem <= 0) return 0;

          // apply this recipe as many times as we need (if stack has more than enough to repair) or can (if stack will not fully repair)
          int applied = Math.min(stack.getCount(), (int)Math.ceil(repairNeeded / durabilityPerItem));
          amountConsumer.accept(applied);
          return (int)(applied * durabilityPerItem);
        }
      }
    }

    return 0;
  }

  @Override
  public RecipeSerializer<? extends Recipe<TinkerStationRecipeInput>> getSerializer() {
    return TinkerRecipes.tinkerStationRepair.get();
  }


  /* JEI */

  private List<NamedRecipe<IDisplayCraftingTinkering>> displayRecipes;

  @Override
  public List<NamedRecipe<IDisplayCraftingTinkering>> getRecipes(Identifier id, HolderLookup.Provider registries) {
    if (displayRecipes == null) {
      StatValues stats = StatValues.builder().set(ToolStats.DURABILITY, 1000).build();
      ToolMaterials displayMaterials = ToolMaterials.of(IntStream.range(0, 5).mapToObj(ToolBuildHandler::getRenderMaterial).toList());
      IRepairKitItem repairKit = TinkerToolParts.repairKit.get();

      // list of materials to try for repair
      List<NamedRecipe<IDisplayCraftingTinkering>> recipes = new ArrayList<>();
      List<Identifier> parent = List.of(id);
      Set<Item> dynamicTools = new HashSet<>();
      List<ItemStack> dynamicToolStacks = new ArrayList<>();
      for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(TinkerTags.Items.DURABILITY)) {
        if (holder.isBound() && holder.value() instanceof IModifiable modifiable) {
          ToolStack tool = ToolStack.create(modifiable);
          ItemStack stack = tool.getStack();
          // assign display materials if needed
          if (tool.hasTag(TinkerTags.Items.MULTIPART_TOOL)) {
            tool.setMaterials(displayMaterials);
            // if using render materials, ensure it has durability
            stack.set(TinkerData.TOOL_STATS, stats);
          } else {
            // if no materials, just build its normal durability
            tool.rebuildStats();
          }
          // break the tool - tool stack will figure out how to do the durability later
          stack.set(TinkerData.BROKEN, Unit.INSTANCE);

          Set<MaterialId> repairMaterials = MaterialRepairToolHook.getRepairMaterials(tool);
          if (!repairMaterials.isEmpty()) {
            // if we have repair materials, find repair items
            List<ItemStack> inputs = new ArrayList<>();
            for (MaterialId repairMaterial : repairMaterials) {
              float amount = MaterialRepairToolHook.repairAmount(tool, repairMaterial);
              if (amount > 0) {
                // add the repair kit - we just assume it works if this material was chosen
                inputs.add(repairKit.withMaterial(MaterialVariant.create(repairMaterial)));
              }
            }

            // did we actually find anything? add a fixed recipe for those materials
            if (!inputs.isEmpty()) {
              recipes.add(NamedRecipe.of(NamedRecipe.idFor(id, modifiable), parent, new FixedDisplayRecipe(modifiable.asItem(), List.copyOf(inputs), List.of(stack))));
              continue;
            }
          }
          // tool lacks constant repair options, add it to the set for the generic recipe
          dynamicTools.add(modifiable.asItem());
          dynamicToolStacks.add(stack);
        }
      }
      // if we have anything that needs materials, add the dynamic display recipe
      if (!dynamicTools.isEmpty()) {
        recipes.add(NamedRecipe.of(id, parent, new DynamicDisplayRecipe(Set.copyOf(dynamicTools), List.copyOf(dynamicToolStacks))));
      }

      // build the final recipes list
      displayRecipes = List.copyOf(recipes);
    }
    return displayRecipes;
  }

  /** Used in JEI to override the crafting table ID for the display recipes. */
  @ApiStatus.Internal
  public static void setParent(Identifier id, List<NamedRecipe<IDisplayCraftingTinkering>> recipes) {
    for (NamedRecipe<IDisplayCraftingTinkering> recipe : recipes) {
      if (recipe.recipe() instanceof DisplayRecipe display) {
        display.setParent(id);
      }
    }
  }

  /** Common logic for {@link FixedDisplayRecipe} and {@link DynamicDisplayRecipe} */
  @Getter
  private static abstract class DisplayRecipe implements IDisplayCraftingTinkering {
    @Setter
    @Nullable
    private Identifier parent;

    private final List<ItemStack> toolWithoutModifier;

    private DisplayRecipe(List<ItemStack> toolWithoutModifier) {
      this.toolWithoutModifier = toolWithoutModifier;
    }

    @Override
    public Component getTitle() {
      return TITLE;
    }

    @Override
    public Component getTooltip() {
      return TOOLTIP;
    }

    @Override
    public List<Component> getInformation() {
      return INFORMATION;
    }

    @Override
    public int getMaxToolSize() {
      return 1;
    }

    @Override
    public boolean isToolCatalyst() {
      return true;
    }

    @Override
    public int getInputCount() {
      return 1;
    }

    @Override
    public List<ItemStack> getDisplayItems(int slot, ItemStack focus, boolean focusOutput) {
      // fill slot 0 with repair kits for each valid repair material on the focus
      if (slot == 0 && !focusOutput && isTool(focus)) {
        IRepairKitItem repairKit = TinkerToolParts.repairKit.get();
        return MaterialRepairToolHook.getRepairMaterials(ToolStack.from(focus)).stream().map(repairKit::withMaterialForDisplay).toList();
      }
      return getDisplayItems(slot);
    }

    @Override
    public List<ItemStack> getToolWithModifier() {
      // we are just going to repair dynamically, so no need to store a repaired tool here
      return toolWithoutModifier;
    }

    @Override
    public RecipeResult<ItemStack> onFocused(ItemStack focus) {
      if (focus.getDamageValue() == 0) {
        return RecipeResult.failure(TinkerStationRepairRecipe.REPAIRED);
      }
      // will handle repairing dynamically as it needs to match the current input stack
      return RecipeResult.success(focus.copy());
    }


    @Override
    public boolean isSlotsDynamic() {
      return true;
    }

    @Override
    public void onDisplayUpdate(RecipeSlot<ItemStack> toolSlot, RecipeSlots<ItemStack> inputs, RecipeSlot<ItemStack> outputSlot) {
      // nothing in the output means we could not repair
      if (!outputSlot.get().isEmpty()) {
        // fetch info on the input item, will change how we repair later
        ItemStack materialItem = inputs.get(0);
        IRepairKitItem repairKit = TinkerToolParts.repairKit.get();
        MaterialId material = repairKit.getMaterial(materialItem).material();
        // did we find a material?
        if (!MaterialId.UNKNOWN.equals(material)) {
          ItemStack toolStack = toolSlot.get();
          ToolStack tool = ToolStack.from(toolStack);
          if (MaterialRepairToolHook.canRepairWith(tool, material)) {
            // scale by repair factor
            float amount = MaterialRepairToolHook.repairAmount(tool, material);
            float factor = RepairFactorModifierHook.getRepairFactor(tool, 1);
            if (amount > 0 && factor > 0) {
              amount *= factor * repairKit.getRepairAmount() / MaterialRecipe.INGOTS_PER_REPAIR;

              // we made it, we are actually repairing
              tool = tool.copyWithCount(1);
              ToolDamageUtil.repair(tool, (int) amount);
              outputSlot.set(tool.getStack());
            }
          }
        }
      }
    }
  }

  /** Display recipe for tools with constant repair options, such as staffs. */
  private static class FixedDisplayRecipe extends DisplayRecipe {

    private final Item tool;
    private final List<ItemStack> inputs;
    public FixedDisplayRecipe(Item tool, List<ItemStack> inputs, List<ItemStack> toolWithoutModifier) {
      super(toolWithoutModifier);
      this.tool = tool;
      this.inputs = inputs;
    }

    @Override
    public boolean isTool(ItemStack check) {
      return check.is(tool);
    }

    @Override
    public List<ItemStack> getDisplayItems(int slot) {
      return slot == 0 ? inputs : List.of();
    }
  }

  /** Recipe showing repair info for your specific tool. */
  private static class DynamicDisplayRecipe extends DisplayRecipe {
    private final Set<Item> tools;

    public DynamicDisplayRecipe(Set<Item> tools, List<ItemStack> toolWithoutModifier) {
      super(toolWithoutModifier);
      this.tools = tools;
    }

    @Override
    public boolean isTool(ItemStack check) {
      return tools.contains(check.getItem());
    }

    @Override
    public List<ItemStack> getDisplayItems(int slot) {
      return List.of();
    }

    @Override
    public boolean showUnfocused() {
      // this recipe only makes sense if we have materials
      return false;
    }

    @Override
    public boolean isVisibleFromItem(ItemStack focus, boolean output) {
      // only show if it has a repair material - display stacks may bring us here otherwise
      return !output && isTool(focus) && !MaterialRepairToolHook.getRepairMaterials(ToolStack.from(focus)).isEmpty();
    }
  }
}
