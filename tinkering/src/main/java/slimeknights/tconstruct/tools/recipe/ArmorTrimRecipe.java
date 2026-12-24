package slimeknights.tconstruct.tools.recipe;

import net.minecraft.core.component.DataComponents;
import slimeknights.tconstruct.common.recipe.RecipeCacheInvalidator;
import slimeknights.mantle.recipe.helper.RecipeLookup;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingTrimRecipe;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeAccess;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.world.item.crafting.Recipe;
import lombok.Getter;
import net.minecraft.core.Holder.Reference;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimPattern;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.mantle.util.RegistryHelper;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.TinkerData;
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
import java.util.List;
import java.util.Optional;

/**
 * Recipe handling armor trims on tinkers armor.
 * @see slimeknights.mantle.recipe.data.SimpleRecipeBuilder
 */
public class ArmorTrimRecipe implements ITinkerStationRecipe, MultiNamedRecipe<IDisplayModifierRecipe> {
  protected static final String KEY_INVALID_MATERIAL = TConstruct.makeTranslationKey("recipe", "modifier.armor_trim.invalid_material");
  protected static final String KEY_INVALID_PATTERN = TConstruct.makeTranslationKey("recipe", "modifier.armor_trim.invalid_pattern");

  public ArmorTrimRecipe() {
    ModifierRecipeLookup.addRecipeModifier(null, TinkerModifiers.trim);
  }

  /** Smithing templates by the pattern their trim recipe gives; patterns no longer name their template item */
  @Nullable
  private static Map<Item,Holder<TrimPattern>> templatePatterns = null;
  static {
    RecipeCacheInvalidator.addReloadListener(client -> templatePatterns = null);
  }

  /**
   * Gets the pattern each smithing template gives, read from the smithing trim recipes.
   * On the client that is the recipes the server sent, so anything showing these recipes there should call this first.
   */
  public static Map<Item,Holder<TrimPattern>> getTemplatePatterns(RecipeAccess recipes) {
    Map<Item,Holder<TrimPattern>> patterns = templatePatterns;
    if (patterns == null) {
      Map<Item,Holder<TrimPattern>> map = new LinkedHashMap<>();
      for (RecipeHolder<SmithingRecipe> holder : RecipeLookup.allOfType(recipes, RecipeType.SMITHING)) {
        if (holder.value() instanceof SmithingTrimRecipe trim) {
          trim.templateIngredient().ifPresent(template -> template.items().forEach(item -> map.putIfAbsent(item.value(), trim.pattern)));
        }
      }
      templatePatterns = patterns = map;
    }
    return patterns;
  }

  /** Match for the trim item finding method */
  private record TrimItems(ItemStack template, ItemStack material) {}

  /** Finds the trim template and material */
  @Nullable
  private static TrimItems findInputs(TinkerStationRecipeInput inv, Map<Item,Holder<TrimPattern>> templates) {
    ItemStack template = ItemStack.EMPTY;
    ItemStack material = ItemStack.EMPTY;
    for (int i = 0; i < inv.getInputCount(); i++) {
      ItemStack stack = inv.getInput(i);
      if (!stack.isEmpty()) {
        // find the two matching tags, but ensure no duplicates
        if (templates.containsKey(stack.getItem())) {
          if (!template.isEmpty()) {
            return null;
          }
          template = stack;
        }
        if (stack.is(ItemTags.TRIM_MATERIALS)) {
          if (!material.isEmpty()) {
            return null;
          }
          material = stack;
        }
      }
    }
    // if we found both, we match
    if (!material.isEmpty() && !template.isEmpty()) {
      return new TrimItems(template, material);
    }
    return null;
  }

  @Override
  public boolean matches(TinkerStationRecipeInput inv, Level world) {
    // ensure this modifier can be applied
    if (!inv.getTinkerableStack().is(TinkerTags.Items.TRIM)) {
      return false;
    }
    // need to locate two things: the trim material, and the trim template
    return findInputs(inv, getTemplatePatterns(world.recipeAccess())) != null;
  }

  /** Gets the component set in the trim module. */
  private static DataComponentType<ArmorTrim> getComponentType() {
    return TinkerModifiers.trim.getHook(ModifierHooks.TRIM_COMPONENT).getTrimComponent();
  }

  @Override
  public RecipeResult<LazyToolStack> getValidatedResult(TinkerStationRecipeInput inv, HolderLookup.Provider registries) {
    // first need to find our trim and material instances
    // matching filled the template lookup; should never be missing here
    Map<Item,Holder<TrimPattern>> templates = templatePatterns;
    TrimItems trimItems = templates == null ? null : findInputs(inv, templates);
    if (trimItems == null) {
      return RecipeResult.pass();
    }
    // validate the material nad pattern items
    Holder<TrimMaterial> material = trimItems.material.get(DataComponents.PROVIDES_TRIM_MATERIAL);
    if (material == null) {
      return RecipeResult.failure(KEY_INVALID_MATERIAL, trimItems.material.getDisplayName());
    }
    Holder<TrimPattern> pattern = templates.get(trimItems.template.getItem());
    if (pattern == null) {
      return RecipeResult.failure(KEY_INVALID_PATTERN, trimItems.template.getDisplayName());
    }

    // store into tool NBT
    ToolStack tool = inv.getTinkerable().copyMaxCount(shrinkToolSlotBy());
    tool.set(getComponentType(), new ArmorTrim(material, pattern));

    // add the modifier if missing
    ModifierId modifier = TinkerModifiers.trim.id();
    if (tool.getModifierLevel(modifier) == 0) {
      tool.addModifier(modifier, 1);
    }
    return LazyToolStack.success(tool);
  }

  @Override
  public RecipeSerializer<? extends Recipe<TinkerStationRecipeInput>> getSerializer() {
    return TinkerRecipes.armorTrimModifier.get();
  }


  /* JEI */

  private List<NamedRecipe<IDisplayModifierRecipe>> displayRecipes = null;

  @Override
  public List<NamedRecipe<IDisplayModifierRecipe>> getRecipes(Identifier id, HolderLookup.Provider registries) {
    if (displayRecipes == null) {
      // the templates are only known once the lookup has been filled from the recipes, see getTemplatePatterns
      Map<Item,Holder<TrimPattern>> templates = templatePatterns;
      if (templates == null) {
        return List.of();
      }
      List<ItemStack> trims = templates.keySet().stream().map(ItemStack::new).toList();
      List<ItemStack> toolInputs = RegistryHelper.getTagValueStream(BuiltInRegistries.ITEM, TinkerTags.Items.TRIM)
                                                 .map(IModifiableDisplay::getDisplayStack).toList();
      displayRecipes = List.of();
      if (!trims.isEmpty() && !toolInputs.isEmpty()) {
        // one recipe per material
        // TODO: worth using just a single material? focus link material to output tool?
        List<Identifier> parent = List.of(id);
        // just find any pattern, item looks the same (and tooltip will be simplified)
        Optional<Reference<TrimPattern>> pattern = registries.lookupOrThrow(Registries.TRIM_PATTERN).listElements().findAny();
        if (pattern.isPresent()) {
          displayRecipes = registries.lookupOrThrow(Registries.TRIM_MATERIAL).listElements()
            .map(material -> NamedRecipe.<IDisplayModifierRecipe>of(
              id.withSuffix('/' + material.key().identifier().toDebugFileName()), parent,
              new DisplayRecipe(toolInputs, trims, new ArmorTrim(material, pattern.get()))))
            .toList();
        }
      }
    }
    return displayRecipes;
  }

  private static class DisplayRecipe implements IDisplayModifierRecipe {
    private static final IntRange LEVELS = new IntRange(1, 1);
    private final ModifierEntry RESULT = new ModifierEntry(TinkerModifiers.trim, 1);

    @Getter
    private final List<ItemStack> toolWithoutModifier;
    @Getter
    private final List<ItemStack> toolWithModifier;
    private final List<ItemStack> trimItems;
    private final ArmorTrim trim;
    private final List<ItemStack> materialItem;
    @Getter
    private final Component variant;

    public DisplayRecipe(List<ItemStack> tools, List<ItemStack> trimItems, ArmorTrim trim) {
      this.trim = trim;
      toolWithoutModifier = tools;
      this.trimItems = trimItems;
      Holder<TrimMaterial> materialHolder = trim.material();
      TrimMaterial material = materialHolder.value();
      // materials no longer name their item either, the items say which material they give
      this.materialItem = RegistryHelper.getTagValueStream(BuiltInRegistries.ITEM, ItemTags.TRIM_MATERIALS)
        .filter(item -> materialHolder.equals(item.components().get(DataComponents.PROVIDES_TRIM_MATERIAL)))
        .map(ItemStack::new).toList();
      this.variant = material.description().plainCopy();

      ModifierEntries results = ModifierEntries.create(RESULT);
      DataComponentType<ArmorTrim> componentType = getComponentType();
      toolWithModifier = tools.stream().map(stack -> IDisplayModifierRecipe.withModifiers(stack, results, data -> {
        data.set(componentType, trim);
        data.set(TinkerData.HIDE_TRIM_PATTERN, Unit.INSTANCE);
      })).toList();

    }

    @Override
    public int getInputCount() {
      return 2;
    }

    @Override
    public List<ItemStack> getDisplayItems(int slot) {
      return switch (slot) {
        case 0 -> trimItems;
        case 1 -> materialItem;
        default -> List.of();
      };
    }

    @Override
    public ModifierEntry getDisplayResult() {
      return RESULT;
    }

    @Override
    public IntRange getLevel() {
      return LEVELS;
    }


    /* Dynamic */

    @Override
    public boolean isTool(ItemStack check) {
      return check.is(TinkerTags.Items.TRIM);
    }

    @Nullable
    @Override
    public Component canApply(ToolStackView tool) {
      // just say we can always apply trim for simplicity
      return null;
    }

    @Override
    public void applyModifier(ToolStack tool) {
      // store into tool NBT
      tool.set(getComponentType(), trim);
      // hide pattern, it doesn't show on the item model and saves us a recipe variant per pattern
      tool.set(TinkerData.HIDE_TRIM_PATTERN, Unit.INSTANCE);

      // add the modifier if missing
      ModifierId modifier = TinkerModifiers.trim.id();
      if (tool.getModifierLevel(modifier) == 0) {
        tool.addModifier(modifier, 1);
      }
    }

    @Override
    public boolean shouldDisplayValidate() {
      return false;
    }
  }
}
