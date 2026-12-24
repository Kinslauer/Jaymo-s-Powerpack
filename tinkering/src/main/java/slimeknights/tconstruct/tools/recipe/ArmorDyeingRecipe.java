package slimeknights.tconstruct.tools.recipe;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.crafting.Recipe;
import lombok.Getter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import net.minecraft.tags.ItemTags;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.mantle.util.RegistryHelper;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.json.IntRange;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.recipe.RecipeResult;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.modifiers.ModifierRecipeLookup;
import slimeknights.tconstruct.library.recipe.modifiers.adding.IDisplayModifierRecipe;
import slimeknights.tconstruct.library.recipe.tinkerstation.ITinkerStationRecipe;
import slimeknights.tconstruct.library.recipe.tinkerstation.TinkerStationRecipeInput;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.item.IModifiableDisplay;
import slimeknights.tconstruct.library.tools.stack.LazyToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.tools.TinkerModifiers;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;

/**
 * Recipe to dye travelers gear.
 * @see slimeknights.mantle.recipe.data.SimpleRecipeBuilder
 */
public class ArmorDyeingRecipe implements ITinkerStationRecipe, MultiNamedRecipe<IDisplayModifierRecipe> {
  public ArmorDyeingRecipe() {
    ModifierRecipeLookup.addRecipeModifier(null, TinkerModifiers.dyed);
  }

  @Override
  public boolean matches(TinkerStationRecipeInput inv, Level world) {
    // ensure this modifier can be applied
    if (!inv.getTinkerableStack().is(TinkerTags.Items.DYEABLE)) {
      return false;
    }
    // slots must be only dyes, and have at least 1 dye
    boolean found = false;
    for (int i = 0; i < inv.getInputCount(); i++) {
      ItemStack input = inv.getInput(i);
      if (!input.isEmpty()) {
        if (!input.is(ItemTags.DYES)) {
          return false;
        }
        found = true;
      }
    }
    return found;
  }

  @Override
  public RecipeResult<LazyToolStack> getValidatedResult(TinkerStationRecipeInput inv, HolderLookup.Provider registries) {
    ToolStack tool = inv.getTinkerable().copyMaxCount(shrinkToolSlotBy());

    ModifierId key = TinkerModifiers.dyed.id();
    int nr = 0, nb = 0, ng = 0;
    int brightness = 0;
    int count = 0;

    // copy existing color
    DataComponentType<TextColor> component = TinkerModifiers.dyed.getHook(ModifierHooks.DYE_COMPONENT).dyeComponent();
    TextColor current = tool.get(component);
    if (current != null) {
      int color = current.getValue();
      int r = color >> 16 & 255;
      int g = color >>  8 & 255;
      int b = color       & 255;
      brightness = Math.max(r, Math.max(g, b));
      nr = r;
      ng = g;
      nb = b;
      count++;
    }

    // copy color from each dye
    for (int i = 0; i < inv.getInputCount(); i++) {
      ItemStack stack = inv.getInput(i);
      if (!stack.isEmpty()) {
        DyeColor dye = stack.get(DataComponents.DYE);
        if (dye != null) {
          int rgb = dye.getTextureDiffuseColor();
          int r = ARGB.red(rgb);
          int g = ARGB.green(rgb);
          int b = ARGB.blue(rgb);
          brightness += Math.max(r, Math.max(g, b));
          nr += r;
          ng += g;
          nb += b;
          count++;
        }
      }
    }

    // should never happen, but lets not crash
    if (count == 0) {
      return RecipeResult.pass();
    }

    // build the final color
    nr /= count;
    ng /= count;
    nb /= count;
    float scaledBrightness = (float)brightness / count / Math.max(nr, Math.max(ng, nb));
    nr = (int)(nr * scaledBrightness);
    ng = (int)(ng * scaledBrightness);
    nb = (int)(nb * scaledBrightness);
    tool.set(component, TextColor.fromRgb((nr << 16) | (ng << 8) | nb));

    // add the modifier if missing
    if (tool.getModifierLevel(key) == 0) {
      tool.addModifier(key, 1);
    }
    return LazyToolStack.success(tool);
  }

  @Override
  public RecipeSerializer<? extends Recipe<TinkerStationRecipeInput>> getSerializer() {
    return TinkerRecipes.armorDyeing.get();
  }


  /* JEI */

  @Nullable
  private List<NamedRecipe<IDisplayModifierRecipe>> displayRecipes;

  @Override
  public List<NamedRecipe<IDisplayModifierRecipe>> getRecipes(Identifier id, HolderLookup.Provider registries) {
    if (displayRecipes == null) {
      List<ItemStack> toolInputs = RegistryHelper.getTagValueStream(BuiltInRegistries.ITEM, TinkerTags.Items.DYEABLE)
        .map(item -> {
          ItemStack stack = IModifiableDisplay.getDisplayStack(item);
          if (stack.getMaxStackSize() > 1) {
            stack = stack.copyWithCount(Math.min(stack.getMaxStackSize(), DEFAULT_TOOL_STACK_SIZE));
          }
          return stack;
        }).toList();
      if (!toolInputs.isEmpty()) {
        List<Identifier> parent = List.of(id);
        displayRecipes = Arrays.stream(DyeColor.values()).map(dye -> NamedRecipe.<IDisplayModifierRecipe>of(id.withSuffix("/" + dye.getSerializedName()), parent, new DisplayRecipe(toolInputs, dye))).toList();
      } else {
        displayRecipes = List.of();
      }
    }
    return displayRecipes;
  }

  private static class DisplayRecipe implements IDisplayModifierRecipe {
    private static final IntRange LEVELS = new IntRange(1, 1);
    private final ModifierEntry RESULT = new ModifierEntry(TinkerModifiers.dyed, 1);

    private final List<ItemStack> dyes;
    @Getter
    private final List<ItemStack> toolWithoutModifier;
    @Getter
    private final List<ItemStack> toolWithModifier;
    @Getter
    private final Component variant;
    private final TextColor tintColor;
    private final int r;
    private final int g;
    private final int b;
    private final int brightness;
    public DisplayRecipe(List<ItemStack> tools, DyeColor color) {
      this.toolWithoutModifier = tools;
      // every item that counts as this dye, vanilla or not
      this.dyes = BuiltInRegistries.ITEM.stream().filter(item -> item.components().get(DataComponents.DYE) == color).map(ItemStack::new).toList();
      this.variant = Component.translatable("color.minecraft." + color.getSerializedName());

      int diffuseColor = color.getTextureDiffuseColor();
      this.tintColor = TextColor.fromRgb(diffuseColor);
      ModifierEntries results = ModifierEntries.create(RESULT);
      DataComponentType<TextColor> component = TinkerModifiers.dyed.getHook(ModifierHooks.DYE_COMPONENT).dyeComponent();
      toolWithModifier = tools.stream().map(stack -> IDisplayModifierRecipe.withModifiers(stack, DEFAULT_TOOL_STACK_SIZE, results, data -> data.set(component, tintColor))).toList();

      // cache some color properties for later
      this.r = diffuseColor >> 16 & 255;
      this.g = diffuseColor >>  8 & 255;
      this.b = diffuseColor       & 255;
      this.brightness = Math.max(r, Math.max(g, b));
    }

    @Override
    public ModifierEntry getDisplayResult() {
      return RESULT;
    }

    @Override
    public int getInputCount() {
      return 1;
    }

    @Override
    public List<ItemStack> getDisplayItems(int slot) {
      if (slot == 0) {
        return dyes;
      }
      return List.of();
    }

    @Override
    public IntRange getLevel() {
      return LEVELS;
    }

    @Override
    public boolean isTool(ItemStack check) {
      return check.is(TinkerTags.Items.DYEABLE);
    }

    @Nullable
    @Override
    public Component canApply(ToolStackView tool) {
      return null;
    }

    @Override
    public void applyModifier(ToolStack tool) {
      // store into tool NBT
      DataComponentType<TextColor> component = TinkerModifiers.dyed.getHook(ModifierHooks.DYE_COMPONENT).dyeComponent();
      TextColor current = tool.get(component);
      if (current != null) {
        int color = current.getValue();
        int r = color >> 16 & 255;
        int g = color >>  8 & 255;
        int b = color       & 255;
        int nr = (r + this.r) / 2;
        int ng = (g + this.g) / 2;
        int nb = (b + this.b) / 2;

        // build the final color
        float brightness = (Math.max(r, Math.max(g, b)) + this.brightness) / 2f / Math.max(nr, Math.max(ng, nb));
        nr = (int)(nr * brightness);
        ng = (int)(ng * brightness);
        nb = (int)(nb * brightness);
        tool.set(component, TextColor.fromRgb((nr << 16) | (ng << 8) | nb));
      } else {
        tool.set(component, tintColor);
      }
      // add the modifier if missing
      ModifierId modifier = TinkerModifiers.dyed.id();
      if (tool.getModifierLevel(modifier) == 0) {
        tool.addModifier(modifier, 1);
      }
    }
  }
}
