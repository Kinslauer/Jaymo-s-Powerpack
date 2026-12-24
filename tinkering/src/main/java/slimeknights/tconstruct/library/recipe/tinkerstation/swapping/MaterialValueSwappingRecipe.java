package slimeknights.tconstruct.library.recipe.tinkerstation.swapping;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import com.jaymostinkering.neo.common.crafting.SizedIngredient;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.data.predicate.IJsonPredicate;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.tconstruct.library.json.predicate.material.MaterialPredicate;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.material.MaterialRecipe;
import slimeknights.tconstruct.library.recipe.material.MaterialRecipeCache;
import slimeknights.tconstruct.library.recipe.tinkerstation.IDisplayToolTinkering;
import slimeknights.tconstruct.library.recipe.tinkerstation.TinkerStationRecipeInput;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolMaterialHook;
import slimeknights.tconstruct.library.tools.helper.ToolBuildHandler;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;

/** Recipe for swapping materials on a tool based on material items. For best results, there needs to not be a repairable part that supports the same materials. */
public class MaterialValueSwappingRecipe extends MaterialIndexSwappingRecipe implements MultiNamedRecipe<IDisplayToolTinkering> {
  public static final RecordLoadable<MaterialValueSwappingRecipe> LOADER = RecordLoadable.create(
    TOOLS_FIELD, STACK_SIZE_FIELD,
    MaterialPredicate.LOADER.requiredField("material", r -> r.material),
    IntLoadable.FROM_ONE.requiredField("cost", r -> r.cost),
    INDICES_FIELD, EXTRA_REQUIREMENTS_FIELD,
    MaterialValueSwappingRecipe::new);

  /** Predicate matching materials to allow */
  private final IJsonPredicate<MaterialVariant> material;
  /** Amount of material needed to swap the part */
  private final int cost;

  protected MaterialValueSwappingRecipe(Ingredient tools, int maxStackSize, IJsonPredicate<MaterialVariant> material, int cost, int[] indices, List<SizedIngredient> extraRequirements) {
    super(tools, maxStackSize, indices, extraRequirements);
    this.material = material;
    this.cost = cost;
  }

  @Override
  protected boolean isMaterial(ItemStack stack) {
    MaterialRecipe recipe = MaterialRecipeCache.findRecipe(stack);
    return recipe != MaterialRecipe.EMPTY && this.material.matches(recipe.getMaterial()) && stack.getCount() >= recipe.getItemsUsed(cost);
  }

  @Override
  protected MaterialVariant getMaterial(ItemStack stack) {
    return MaterialRecipeCache.findRecipe(stack).getMaterial();
  }

  @Override
  protected int getRepairValue() {
    return cost;
  }

  @Override
  public RecipeSerializer<? extends Recipe<TinkerStationRecipeInput>> getSerializer() {
    return TinkerRecipes.materialValueSwapping.get();
  }

  @Override
  protected boolean shrinkPart(TinkerStationRecipeInput.Mutable inv, int index, ItemStack stack) {
    MaterialRecipe recipe = MaterialRecipeCache.findRecipe(stack);
    // need to ensure the recipe is a valid material, for the sake of extra requirements
    if (recipe != MaterialRecipe.EMPTY && this.material.matches(recipe.getMaterial())) {
      int used = recipe.getItemsUsed(cost);
      inv.shrinkInput(index, used);
      ItemStack leftover = recipe.getLeftover(cost);
      if (!leftover.isEmpty()) {
        inv.giveItem(leftover);
      }
    }
    return false;
  }


  /* JEI */
  private List<NamedRecipe<IDisplayToolTinkering>> multiRecipes;

  @Override
  public List<NamedRecipe<IDisplayToolTinkering>> getRecipes(Identifier id, HolderLookup.Provider registries) {
    if (multiRecipes == null) {
      // since each tool may have its own valid materials, we may need to filter this list again
      // however, we can avoid duplicating the stacks more than once since the cost is constant, along with apply the common filter
      record MaterialStacks(MaterialVariant variant, List<ItemStack> stacks) {}
      List<MaterialStacks> materialStacks = new ArrayList<>();
      for (MaterialVariant material : MaterialRecipeCache.getAllVariants()) {
        if (this.material.matches(material)) {
          List<ItemStack> newStacks = MaterialRecipeCache.getRecipes(material.id()).stream()
            .flatMap(recipe -> Arrays.stream(Ingredients.getItems(recipe.getIngredient()))
              .map(stack -> stack.copyWithCount(recipe.getItemsUsed(cost)))).toList();
          materialStacks.add(new MaterialStacks(material, newStacks));
        }
      }
      // final recipes: 1 per tool and 1 per part in the tool
      // for most usages, this will be just 1 recipe
      List<Identifier> parent = List.of(id);
      multiRecipes = Arrays.stream(Ingredients.getItems(tools)).flatMap(tool -> {
        List<MaterialStatsId> statTypes = ToolMaterialHook.stats(IModifiable.getToolDefinition(tool.getItem()));
        Identifier toolId = id.withSuffix('/' + Loadables.ITEM.getKey(tool.getItem()).toDebugFileName());
        return Arrays.stream(indices).filter(VALID_SLOT).filter(i -> i < statTypes.size()).mapToObj(i -> {
          MaterialStatsId statType = statTypes.get(i);
          // filter the materials for this tool
          List<MaterialStacks> filtered = materialStacks.stream().filter(count -> statType.canUseMaterial(count.variant.holder())).toList();
          return NamedRecipe.<IDisplayToolTinkering>of(toolId.withSuffix("/material_" + i), parent, new DisplayRecipe(
            i,
            filtered.stream().flatMap(count -> count.stacks.stream()).toList(),
            List.of(withMaterial(tool.copy(), i, ToolBuildHandler.getRenderMaterial(i))),
            materialStacks.stream().flatMap(count -> {
              ItemStack withMaterial = withMaterial(tool.copy(), i, count.variant);
              return IntStream.range(0, count.stacks.size()).mapToObj(j -> withMaterial);
            }).toList(),
            filtered.stream().flatMap(count -> {
              MaterialVariant variant = count.variant;
              return IntStream.range(0, count.stacks.size()).mapToObj(j -> variant);
            }).toList()
          ));
        });
      }).toList();
    }
    return multiRecipes;
  }

  /** Recipe combining linked with material. */
  private class DisplayRecipe extends LinkedDisplayRecipe {
    public DisplayRecipe(int index, List<ItemStack> input, List<ItemStack> toolWithoutModifier, List<ItemStack> toolWithModifier, List<? extends MaterialVariant> materials) {
      super(index, input, toolWithoutModifier, toolWithModifier, materials);
    }

    @Override
    public Component getTitle() {
      return MATERIAL_TITLE;
    }

    @Override
    public Component getTooltip() {
      return MATERIAL_TOOLTIP;
    }


    /* Dynamic focus */

    @Override
    public List<ItemStack> getDisplayItems(int slot, ItemStack focus, boolean focusOutput) {
      if (slot == index && !focus.isEmpty() && (focusOutput || isTool(focus))) {
        MaterialVariant material = ToolMaterials.get(focus, index);
        IntStream indices;
        if (focusOutput) {
          // if focusing on the output, filter to just materials that produce the output
          indices = IntStream.range(0, materials.size()).filter(i -> material.matchesVariant(materials.get(i)));
        } else {
          // if focusing on the input, and focus is a tool, display all parts that are not the original material
          indices = indicesWithout(material);
        }
        // if nothing matches the filter, just return the original list
        List<ItemStack> filtered = indices.mapToObj(input::get).toList();
        if (!filtered.isEmpty()) return filtered;
      }
      return getDisplayItems(slot);
    }

    @Override
    public List<ItemStack> getToolWithModifier(ItemStack focus, boolean focusOutput) {
      if (!focus.isEmpty()) {
        if (focusOutput) {
          // find all matching materials to display. This may include material variants hence mapping instead of a single item
          ToolMaterials materials = ToolMaterials.get(focus);
          MaterialVariant material = materials.get(index);
          Function<MaterialVariant,ItemStack> applyMaterial = newMaterial -> replaceMaterial(materials, newMaterial, focus);
          List<ItemStack> results = this.materials.stream().filter(material::matchesVariant).map(applyMaterial).toList();
          if (!results.isEmpty()) {
            return results;
          } else {
            // on the chance the result stack isn't usable, duplicate the rest of the materials as an animation over parts
            return this.materials.stream().map(applyMaterial).toList();
          }
        } else if (isTool(focus)) {
          return getInputFocusWithModifier(focus);
        }
      }
      return toolWithModifier;
    }
  }
}
