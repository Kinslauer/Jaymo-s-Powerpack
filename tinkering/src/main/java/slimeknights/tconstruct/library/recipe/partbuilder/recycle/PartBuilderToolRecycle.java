package slimeknights.tconstruct.library.recipe.partbuilder.recycle;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import net.minecraft.world.item.crafting.Recipe;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.objects.Object2IntArrayMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import com.jaymostinkering.neo.common.crafting.SizedIngredient;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.json.TinkerLoadables;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.partbuilder.IDisplayPartBuilderRecipe;
import slimeknights.tconstruct.library.recipe.partbuilder.IPartBuilderRecipe;
import slimeknights.tconstruct.library.recipe.partbuilder.PartBuilderInput;
import slimeknights.tconstruct.library.recipe.partbuilder.Pattern;
import slimeknights.tconstruct.library.tools.component.ModifierEntries;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.library.tools.definition.ToolDefinition;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolMaterialHook;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolPartsHook;
import slimeknights.tconstruct.library.tools.helper.ToolBuildHandler;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.item.IModifiableDisplay;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;
import slimeknights.tconstruct.library.tools.part.MaterialItemCache;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stat.ToolStats;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Recipe to break a tool into tool parts.
 * @see PartBuilderRecycle
 * @see PartBuilderToolRecycleBuilder
 */
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public class PartBuilderToolRecycle implements IPartBuilderRecipe, MultiNamedRecipe<IDisplayPartBuilderRecipe> {
  /** Title for the screen */
  private static final Component TOOL_RECYCLING = TConstruct.makeTranslation("recipe", "tool_recycling");
  /** General instructions for recycling */
  private static final List<Component> INSTRUCTIONS = Collections.singletonList(TConstruct.makeTranslation("recipe", "tool_recycling.info"));
  /** Error for trying to recycle a tool that cannot be */
  public static final List<Component> NO_MODIFIERS = Collections.singletonList(TConstruct.makeTranslation("recipe", "tool_recycling.no_modifiers").withStyle(ChatFormatting.RED));
  /** Default tool field */
  public static final SizedIngredient DEFAULT_TOOLS = SizedIngredient.of(TinkerTags.Items.MULTIPART_TOOL, 1);

  /** Loader instance */
  public static final RecordLoadable<PartBuilderToolRecycle> LOADER = RecordLoadable.create(
    Loadables.SIZED_ITEM_INGREDIENT.defaultField("tools", DEFAULT_TOOLS, true, r -> r.toolRequirement),
    Loadables.ITEM_INGREDIENT_NONEMPTY.requiredField("pattern", r -> r.pattern),
    TinkerLoadables.OPTIONAL_MATERIAL_ITEM.list(0).defaultField("parts", List.of(), r -> r.parts),
    PartBuilderToolRecycle::new);

  private final SizedIngredient toolRequirement;
  private final Ingredient pattern;
  private final List<IMaterialItem> parts;

  @Override
  public Pattern getPattern() {
    return MISSING;
  }

  /** Gets the parts for the given recipe and tool */
  private List<? extends IMaterialItem> getParts(ToolDefinition tool) {
    return !this.parts.isEmpty() ? this.parts : ToolPartsHook.parts(tool);
  }

  @Override
  public Stream<Pattern> getPatterns(PartBuilderInput inv) {
    // use the parts override if set
    ItemStack tool = inv.getItem();
    List<? extends IMaterialItem> parts = getParts(IModifiable.getToolDefinition(tool.getItem()));
    ToolMaterials materials = ToolMaterials.get(tool);
    return IntStream.range(0, parts.size()).filter(i -> parts.get(i).canUseMaterial(materials.get(i).holder()))
      .mapToObj(i -> Pattern.fromItem(parts.get(i)))
      .distinct();
  }

  @Override
  public int getCost() {
    return 0;
  }

  @Override
  public int getItemsUsed(PartBuilderInput inv) {
    return toolRequirement.count();
  }

  @Override
  public boolean partialMatch(PartBuilderInput inv) {
    return pattern.test(inv.getPatternStack()) && toolRequirement.test(inv.getItem());
  }

  @Override
  public boolean matches(PartBuilderInput inv, Level pLevel) {
    return partialMatch(inv) && ToolStack.from(inv.getItem()).getCraftedModifiers().isEmpty();
  }

  @Override
  public ItemStack assemble(PartBuilderInput inv, HolderLookup.Provider access, Pattern pattern) {
    ToolStack tool = ToolStack.from(inv.getItem());
    // find our parts list, either set or override
    ToolDefinition definition = tool.getDefinition();
    List<? extends IMaterialItem> parts = getParts(definition);
    // ensure parts list is not greater than material count
    int materialSize = Math.min(ToolMaterialHook.stats(definition).size(), parts.size());
    ToolMaterials materials = tool.getMaterials();
    // find part matching pattern
    IMaterialItem match = null;
    int matchIndex = -1;
    for (int i = 0; i < materialSize; i++) {
      IMaterialItem part = parts.get(i);
      if (pattern.matches(part) && part.canUseMaterial(materials.get(i).holder())) {
        matchIndex = i;
        match = part;
        break;
      }
    }
    // failed to find part? should never happen but safety return
    if (match == null) {
      return ItemStack.EMPTY;
    }
    // special handling for oddball cases with ancient tool recycling
    MaterialVariant variant = tool.getMaterial(matchIndex);
    if (!match.canUseMaterial(variant.holder())) {
      return ItemStack.EMPTY;
    }
    return match.withMaterial(variant);
  }

  @Override
  public ItemStack getLeftover(PartBuilderInput inv, Pattern pattern) {
    ToolStack tool = ToolStack.from(inv.getItem());

    // if the tool is damaged, we only have a chance of a second tool part
    int damage = tool.getDamage();
    if (damage > 0) {
      int max = tool.getStats().getInt(ToolStats.DURABILITY);
      if (TConstruct.RANDOM.nextInt(max) < damage) {
        return ItemStack.EMPTY;
      }
    }

    // find our parts list, either set or override
    ToolDefinition definition = tool.getDefinition();
    List<? extends IMaterialItem> requirements = getParts(definition);
    // ensure parts list is not greater than material count
    int materials = Math.min(ToolMaterialHook.stats(definition).size(), requirements.size());
    // find all parts that did not match the pattern
    IntList indices = new IntArrayList();
    boolean found = false;
    List<IMaterialItem> parts = new ArrayList<>();
    for (int i = 0; i < materials; i++) {
      IMaterialItem part = requirements.get(i);
      if (found || !pattern.matches(part)) {
        // ensure the part is actually craftable with the material. Works around issues with using repair kits for some partless types
        if (part.canUseMaterial(tool.getMaterial(i).holder())) {
          parts.add(part);
          indices.add(i);
        }
      } else {
        found = true;
      }
    }
    if (parts.isEmpty()) {
      return ItemStack.EMPTY;
    }
    int index = TConstruct.RANDOM.nextInt(parts.size());
    return parts.get(index).withMaterial(tool.getMaterial(indices.getInt(index)));
  }

  /** @deprecated use {@link IPartBuilderRecipe#assemble(PartBuilderInput, HolderLookup.Provider, Pattern)} */
  @Deprecated
  @Override
  public ItemStack getResultItem(HolderLookup.Provider registries) {
    return ItemStack.EMPTY;
  }

  @Override
  public RecipeSerializer<? extends Recipe<PartBuilderInput>> getSerializer() {
    return TinkerRecipes.partBuilderToolRecycle.get();
  }

  @Nullable
  @Override
  public Component getTitle() {
    return TOOL_RECYCLING;
  }

  @Override
  public List<Component> getText(PartBuilderInput inv) {
    return ModifierEntries.hasCrafted(inv.getItem()) ? NO_MODIFIERS : INSTRUCTIONS;
  }


  /* JEI */
  private List<NamedRecipe<IDisplayPartBuilderRecipe>> displayRecipes;

  /** Gets the display parts for a given part list. */
  private static Object2IntMap<IMaterialItem> getDisplayParts(List<? extends IMaterialItem> parts) {
    Object2IntMap<IMaterialItem> map = new Object2IntArrayMap<>(parts.size());
    for (int i = 0; i < parts.size(); i++) {
      IMaterialItem part = parts.get(i);
      if (part != IMaterialItem.EMPTY) {
        map.putIfAbsent(parts.get(i), i);
      }
    }
    return map;
  }

  @Override
  public List<NamedRecipe<IDisplayPartBuilderRecipe>> getRecipes(Identifier id, HolderLookup.Provider registries) {
    if (displayRecipes == null) {
      // if we have a parts override, might as well only compute this map once
      Object2IntMap<IMaterialItem> partsOverride = parts.isEmpty() ? Object2IntMaps.emptyMap() : getDisplayParts(parts);
      List<ItemStack> patternItems = List.of(Ingredients.getItems(this.pattern));
      displayRecipes = Arrays.stream(toolRequirement.getItems())
        .flatMap(stack -> {
          // if we have a parts override, use that instead of the tool parts
          Object2IntMap<IMaterialItem> parts = !partsOverride.isEmpty() ? partsOverride : getDisplayParts(ToolPartsHook.parts(IModifiable.getToolDefinition(stack.getItem())));
          // may have no parts if no override and the tool lacks parts
          if (parts.isEmpty()) {
            return Stream.empty();
          }
          Collection<IMaterialItem> partItems = parts.keySet();
          return Stream.of(NamedRecipe.<IDisplayPartBuilderRecipe>of(NamedRecipe.idFor(id, stack.getItem()), List.of(id), new DisplayRecipe(parts,
            partItems.stream().map(Pattern::fromItem).toList(),
            patternItems,
            List.of(IModifiableDisplay.getDisplayStack(stack)),
            parts.object2IntEntrySet().stream().map(pi -> {
              ItemStack part = pi.getKey().withMaterialForDisplay(ToolBuildHandler.getRenderMaterial(pi.getIntValue()));
              part.set(TinkerData.DISPLAY, Unit.INSTANCE);
              return part;
            }).toList(),
            partItems.stream().flatMap(part -> MaterialItemCache.getAllMaterials(part).stream()).toList()
          )));
        })
        .toList();
    }
    return displayRecipes;
  }

  @Getter
  @RequiredArgsConstructor
  private static class DisplayRecipe implements IDisplayPartBuilderRecipe {
    private final Object2IntMap<IMaterialItem> parts;
    private final List<Pattern> patterns;
    private final List<ItemStack> patternItems;
    private final List<ItemStack> materialItems;
    private final List<ItemStack> resultItems;
    private final List<ItemStack> hiddenOutputs;

    @Override
    public Component getDisplayTitle() {
      return TOOL_RECYCLING;
    }

    @Override
    public List<Component> getTooltip() {
      return INSTRUCTIONS;
    }

    @Override
    public int getCost() {
      return 0;
    }


    /* Dynamic focusing */

    @Override
    public List<ItemStack> getMaterialItems(MaterialVariant focusMaterial, ItemStack focusStack, boolean focusOutput) {
      if (!focusStack.isEmpty()) {
        ItemStack displayTool = materialItems.get(0);
        if (focusOutput) {
          // focusing on a specific tool material, show that on the input tool
          int index = parts.getOrDefault(focusStack.getItem(), -1);
          if (index != -1) {
            MaterialVariant material = IMaterialItem.getMaterialFromStack(focusStack);
            if (material.isPresent()) {
              // create a copy of the tool with the material replaced
              return List.of(ToolMaterials.get(displayTool).replaceMaterial(index, material).updateStack(new ItemStack(displayTool.getItem(), displayTool.getCount())));
            }
          }
        } else if (focusStack.is(displayTool.getItem())) {
          // if focusing on a tool, display the input as having the same tool materials. Don't copy other data as we need no modifiers to recycle
          return List.of(ToolMaterials.get(focusStack).updateStack(new ItemStack(displayTool.getItem(), displayTool.getCount())));
        }
      }
      return materialItems;
    }

    @Override
    public List<ItemStack> getResultItems(MaterialVariant focusMaterial, ItemStack focusStack, boolean focusOutput) {
      if (!focusStack.isEmpty()) {
        if (focusOutput) {
          // focusing on a specific tool material, make that our display provided its valid
          if (parts.getOrDefault(focusStack.getItem(), -1) != -1 && IMaterialItem.getMaterialFromStack(focusStack).isPresent()) {
            // keep the other parts in the list so the focus link works, saves having to duplicate this logic for patterns
            return resultItems.stream().map(stack -> stack.is(focusStack.getItem()) ? focusStack.copyWithCount(1) : stack).toList();
          }
        } else if (focusStack.is(materialItems.get(0).getItem())) {
          // if focusing on a tool, display its actual parts as results
          ToolMaterials materials = ToolMaterials.get(focusStack);
          return parts.object2IntEntrySet().stream()
            .map(pi -> pi.getKey().withMaterialForDisplay(materials.get(pi.getIntValue())))
            .toList();
        }
      }
      return resultItems;
    }
  }
}
