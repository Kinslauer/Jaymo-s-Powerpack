package slimeknights.tconstruct.tools.recipe;

import net.minecraft.world.item.crafting.Recipe;
import com.jaymostinkering.neo.common.crafting.Ingredients;
import lombok.Getter;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.mantle.util.RegistryHelper;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.json.IntRange;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.recipe.RecipeResult;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.display.RecipeSlot;
import slimeknights.tconstruct.library.recipe.display.RecipeSlots;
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
import slimeknights.tconstruct.tools.modules.cosmetic.BannerModule;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Recipe to add a banner to a shield.
 * @see slimeknights.mantle.recipe.data.SimpleRecipeBuilder
 */
public class BannerModifierRecipe implements ITinkerStationRecipe, MultiNamedRecipe<IDisplayModifierRecipe> {
  private static final RecipeResult<LazyToolStack> NO_PATTERNS = RecipeResult.failure(TConstruct.makeTranslationKey("recipe", "banner.clear.no_patterns"));
  public static final RecordLoadable<BannerModifierRecipe> LOADER = RecordLoadable.create(
    Loadables.ITEM_INGREDIENT.defaultField("clear_input", Ingredients.EMPTY, false, r -> r.clearInput),
    BannerModifierRecipe::new);

  private final Ingredient clearInput;

  public BannerModifierRecipe(Ingredient clearInput) {
    this.clearInput = clearInput;
    ModifierRecipeLookup.addRecipeModifier(null, TinkerModifiers.banner);
  }

  @Override
  public boolean matches(TinkerStationRecipeInput inv, Level world) {
    // ensure this modifier can be applied
    if (!inv.getTinkerableStack().is(TinkerTags.Items.BANNER)) {
      return false;
    }
    // slots must be only banner
    boolean banner = false;
    boolean clear = false;
    for (int i = 0; i < inv.getInputCount(); i++) {
      ItemStack input = inv.getInput(i);
      if (!input.isEmpty()) {
        if (clearInput.test(input)) {
          // multiple clears
          if (clear) return false;
          clear = true;
        }
        else if (input.getItem() instanceof BannerItem) {
          // multiple banners
          if (banner) return false;
          banner = true;
        } else {
          // non-banner input
          return false;
        }
      }
    }
    // clear is not required, just one copy allowed
    return banner;
  }

  /** Adds the dye color base to the patterns component */
  private static BannerPatternLayers prependLayer(Holder<BannerPattern> base, DyeColor baseColor, BannerPatternLayers patterns) {
    return new BannerPatternLayers.Builder()
      .add(new BannerPatternLayers.Layer(base, baseColor))
      .addAll(patterns)
      .build();
  }

  @Override
  public RecipeResult<LazyToolStack> getValidatedResult(TinkerStationRecipeInput inv, HolderLookup.Provider registries) {
    ToolStack tool = inv.getTinkerable().copyMaxCount(shrinkToolSlotBy());

    ModifierId key = TinkerModifiers.banner.id();

    // locate the banner
    ItemStack banner = ItemStack.EMPTY;
    DyeColor dye = DyeColor.BLACK;
    for (int i = 0; i < inv.getInputCount(); i++) {
      ItemStack stack = inv.getInput(i);
      if (!stack.isEmpty() && stack.getItem() instanceof BannerItem bannerItem) {
        banner = stack;
        dye = bannerItem.getColor();
        // only need 1
        break;
      }
    }
    // should never happen
    if (banner.isEmpty()) {
      return RecipeResult.pass();
    }
    // remove the dye if clear
    if (!Ingredients.isEmpty(clearInput)) {
      for (int i = 0; i < inv.getInputCount(); i++) {
        ItemStack stack = inv.getInput(i);
        if (!stack.isEmpty() && clearInput.test(stack)) {
          dye = null;
          break;
        }
      }
    }

    // get the banner data
    BannerPatternLayers patterns = BannerModule.getPatterns(banner);
    // disallow no patterns when going clear
    if (dye == null && patterns.layers().isEmpty()) {
      return NO_PATTERNS;
    }

    // if the base color is set, add in a base pattern
    // done this way over a separate component to simplfy the model and banner module
    if (dye != null) {
      Holder<BannerPattern> base = registries.get(BannerPatterns.CROSS).orElse(null);
      if (base != null) {
        patterns = prependLayer(base, dye, patterns);
      }
    }
    // set the patterns to the tool
    tool.set(DataComponents.BANNER_PATTERNS, patterns);

    // add the modifier if missing
    if (tool.getModifierLevel(key) == 0) {
      tool.addModifier(key, 1);
    }
    return LazyToolStack.success(tool);
  }

  @Override
  public RecipeSerializer<? extends Recipe<TinkerStationRecipeInput>> getSerializer() {
    return TinkerRecipes.bannerModifier.get();
  }


  /* JEI */

  @Nullable
  private List<NamedRecipe<IDisplayModifierRecipe>> displayRecipes;

  /** Creates the tag for a single pattern with the given color */
  private static BannerPatternLayers createSinglePattern(Holder<BannerPattern> pattern, DyeColor color) {
    return new BannerPatternLayers(List.of(new BannerPatternLayers.Layer(pattern, color)));
  }

  @Override
  public List<NamedRecipe<IDisplayModifierRecipe>> getRecipes(Identifier id, HolderLookup.Provider registries) {
    if (displayRecipes == null) {
      List<ItemStack> toolInputs = RegistryHelper.getTagValueStream(BuiltInRegistries.ITEM, TinkerTags.Items.BANNER)
        .map(item -> {
          ItemStack stack = IModifiableDisplay.getDisplayStack(item);
          if (stack.getMaxStackSize() > 1) {
            stack = stack.copyWithCount(Math.min(stack.getMaxStackSize(), DEFAULT_TOOL_STACK_SIZE));
          }
          return stack;
        }).toList();
      List<ItemStack> banners = RegistryHelper.getTagValueStream(BuiltInRegistries.ITEM, ItemTags.BANNERS)
        .filter(item -> item instanceof BannerItem)
        .map(ItemStack::new).toList();
      if (toolInputs.isEmpty()) {
        // emptying banner tag is fine, if a little weird
        TConstruct.LOG.debug("Skipping creating banner modifier display recipes {}: No tools in tag {}", id, TinkerTags.Items.BANNER);
        displayRecipes = List.of();
      } else if (banners.isEmpty()) {
        TConstruct.LOG.error("Unable to create banner modifier display recipes {}: Banner tag {} has no BannerItem", id, ItemTags.BANNERS);
        displayRecipes = List.of();
      } else {
        List<NamedRecipe<IDisplayModifierRecipe>> recipes = new ArrayList<>(!Ingredients.isEmpty(clearInput) ? 2 : 1);
        List<Identifier> parent = List.of(id);
        // create standard recipe
        recipes.add(NamedRecipe.of(id, new DisplayRecipe(toolInputs, banners, List.of(), registries)));
        // if we have an ingredient that makes it clear, add the clear recipe
        if (!Ingredients.isEmpty(clearInput)) {
          // we want a pattern on it to make it more clear what it does
          // but put a white pattern on the black banner for visibility
          BannerPatternLayers patterns, patternsBlack;
          Holder<BannerPattern> cross = registries.get(BannerPatterns.CROSS).orElse(null);
          if (cross != null) {
            patterns = createSinglePattern(cross, DyeColor.BLACK);
            patternsBlack = createSinglePattern(cross, DyeColor.WHITE);
          } else {
            patterns = null;
            patternsBlack = null;
          }
          // add the recipe to the end of the stream
          List<ItemStack> bannersWithPattern = banners.stream().map(stack -> {
            stack = stack.copy();
            BannerPatternLayers applyPatterns = stack.getItem() == Items.BANNER.pick(DyeColor.BLACK) ? patternsBlack : patterns;
            if (applyPatterns != null) {
              stack.set(DataComponents.BANNER_PATTERNS, applyPatterns);
            }
            return stack;
          }).toList();
          recipes.add(NamedRecipe.of(id.withSuffix("/clear"), parent, new DisplayRecipe(toolInputs, bannersWithPattern, List.of(Ingredients.getItems(clearInput)), registries)));
        }
        displayRecipes = List.copyOf(recipes);
      }
    }
    return displayRecipes;
  }

  /** Display recipe instance */
  private static class DisplayRecipe implements IDisplayModifierRecipe {
    private static final IntRange LEVELS = new IntRange(1, 1);
    private final ModifierEntry RESULT = new ModifierEntry(TinkerModifiers.banner, 1);

    private final List<ItemStack> banners;
    private final List<ItemStack> clearInput;
    @Getter
    private final List<ItemStack> toolWithoutModifier;
    @Getter
    private final List<ItemStack> toolWithModifier;
    @Getter
    private final Component variant;
    @Nullable
    private final Holder<BannerPattern> basePattern;
    public DisplayRecipe(List<ItemStack> tools, List<ItemStack> banners, List<ItemStack> clearInput, HolderLookup.Provider registries) {
      this.toolWithoutModifier = tools;
      this.banners = banners;
      this.clearInput = clearInput;
      BannerPatternLayers patterns = banners.get(0).getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY);
      if (!clearInput.isEmpty()) {
        this.variant = TConstruct.makeTranslation("recipe", "banner.clear");
        // clear input means skip the base layer
        this.basePattern = null;
      } else {
        this.variant = TConstruct.makeTranslation("recipe", "banner.solid");
        this.basePattern = registries.get(BannerPatterns.BASE).orElse(null);
        if (basePattern != null) {
          patterns = prependLayer(basePattern, DyeColor.WHITE, patterns);
        }
      }
      // build tools with modifier
      ModifierEntries results = ModifierEntries.create(RESULT);
      // apply a default pattern to the result tools for the sake of offbrand JEI. You will never see it in real JEI
      BannerPatternLayers finalPatterns = patterns;
      toolWithModifier = tools.stream().map(stack -> IDisplayModifierRecipe.withModifiers(stack, DEFAULT_TOOL_STACK_SIZE, results, data -> data.set(DataComponents.BANNER_PATTERNS, finalPatterns))).toList();
    }

    @Override
    public ModifierEntry getDisplayResult() {
      return RESULT;
    }

    @Override
    public int getInputCount() {
      return clearInput.isEmpty() ? 1 : 2;
    }

    @Override
    public List<ItemStack> getDisplayItems(int slot) {
      if (slot == 0) {
        return banners;
      }
      if (slot == 1) {
        return clearInput;
      }
      return List.of();
    }

    @Override
    public List<ItemStack> getDisplayItems(int slot, ItemStack focus, boolean focusOutput) {
      // if focus input is a banner with patterns, use that
      if (slot == 0 && !focusOutput && !focus.isEmpty() && focus.getItem() instanceof BannerItem
          // skip using it if the example pattern lacks patterns, as that won't give a useful result
          && (clearInput.isEmpty() || !BannerModule.getPatterns(focus).layers().isEmpty())) {
        return List.of(focus.copyWithCount(1));
      }
      return getDisplayItems(slot);
    }

    @Override
    public IntRange getLevel() {
      return LEVELS;
    }

    @Override
    public boolean isTool(ItemStack check) {
      return check.is(TinkerTags.Items.BANNER);
    }

    @Nullable
    @Override
    public Component canApply(ToolStackView tool) {
      return null;
    }

    @Override
    public void applyModifier(ToolStack tool) {
      // you aren't really going to see this tool, but offbrand recipe viewers may not call the other hook
      BannerPatternLayers patterns = BannerModule.getPatterns(banners.get(0));
      // if requested, add a white base layer
      if (basePattern != null) {
        patterns = prependLayer(basePattern, DyeColor.WHITE, patterns);
      }
      tool.set(DataComponents.BANNER_PATTERNS, patterns);

      // add the modifier if missing
      ModifierId modifier = TinkerModifiers.banner.id();
      if (tool.getModifierLevel(modifier) == 0) {
        tool.addModifier(modifier, 1);
      }
    }

    @Override
    public boolean isSlotsDynamic() {
      return true;
    }

    @Override
    public void onDisplayUpdate(RecipeSlot<ItemStack> toolSlot, RecipeSlots<ItemStack> inputs, RecipeSlot<ItemStack> output) {
      // add banner to the currently displayed tool from the currently displayed banner
      ItemStack bannerStack = inputs.get(0);
      // apply banner to display tool
      ItemStack toolStack = toolSlot.get();
      if (!toolStack.isEmpty() && bannerStack.getItem() instanceof BannerItem banner) {
        BannerPatternLayers patterns = BannerModule.getPatterns(banners.get(0));
        // if requested, add a base layer
        if (basePattern != null) {
          patterns = prependLayer(basePattern, banner.getColor(), patterns);
        }
        // if clear, skip the color. Still better that we have a BannerItem though
        ToolStack tool = ToolStack.copyFrom(toolStack);
        tool.set(DataComponents.BANNER_PATTERNS, patterns);

        // add the modifier if missing
        ModifierId modifier = RESULT.id();
        if (tool.getModifierLevel(modifier) == 0) {
          tool.addModifier(modifier, 1);
        }
        // build the display stack
        output.set(tool.getStack());
      }
    }

    @Override
    public boolean shouldDisplayValidate() {
      return false;
    }
  }
}
