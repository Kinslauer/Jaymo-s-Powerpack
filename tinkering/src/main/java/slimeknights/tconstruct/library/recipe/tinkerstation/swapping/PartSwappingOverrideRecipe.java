package slimeknights.tconstruct.library.recipe.tinkerstation.swapping;

import com.jaymostinkering.neo.common.crafting.Ingredients;
import slimeknights.tconstruct.library.recipe.tinkerstation.TinkerStationRecipeInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import com.jaymostinkering.neo.common.crafting.SizedIngredient;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.tconstruct.library.json.TinkerLoadables;
import slimeknights.tconstruct.library.materials.MaterialHolder;
import slimeknights.tconstruct.library.materials.MaterialRegistry;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.casting.material.MaterialCastingLookup;
import slimeknights.tconstruct.library.recipe.tinkerstation.IDisplayToolTinkering;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolMaterialHook;
import slimeknights.tconstruct.library.tools.helper.ToolBuildHandler;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.part.IToolPart;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/** Recipe for swapping a single material on a tool given a specific tool part. Notably allows swapping a part into a tool on an index other than the first. */
public class PartSwappingOverrideRecipe extends MaterialIndexSwappingRecipe implements MultiNamedRecipe<IDisplayToolTinkering> {
  public static final RecordLoadable<PartSwappingOverrideRecipe> LOADER = RecordLoadable.create(
    TOOLS_FIELD, STACK_SIZE_FIELD,
    TinkerLoadables.TOOL_PART_ITEM.requiredField("part", r -> r.part),
    INDICES_FIELD, EXTRA_REQUIREMENTS_FIELD,
    PartSwappingOverrideRecipe::new);

  /** Part to match allowing the swap */
  private final IToolPart part;

  protected PartSwappingOverrideRecipe(Ingredient tools, int maxStackSize, IToolPart part, int[] indices, List<SizedIngredient> extraRequirements) {
    super(tools, maxStackSize, indices, extraRequirements);
    this.part = part;
  }

  @Override
  protected boolean isMaterial(ItemStack stack) {
    return stack.getItem() == part;
  }

  @Override
  protected MaterialVariant getMaterial(ItemStack stack) {
    return part.getMaterial(stack);
  }

  @Override
  protected int getRepairValue() {
    return MaterialCastingLookup.getItemCost(part);
  }

  @Override
  public RecipeSerializer<? extends Recipe<TinkerStationRecipeInput>> getSerializer() {
    return TinkerRecipes.partSwappingOverride.get();
  }


  /* JEI */
  private List<NamedRecipe<IDisplayToolTinkering>> multiRecipes;

  @Override
  public List<NamedRecipe<IDisplayToolTinkering>> getRecipes(Identifier id, HolderLookup.Provider registries) {
    if (multiRecipes == null) {
      MaterialStatsId statType = part.getStatType();
      // since we know the part ahead of time, only need to filter materials once
      List<MaterialHolder> materials = MaterialRegistry.getVisibleMaterials().stream().filter(statType::canUseMaterial).toList();
      // create a recipe per tool, then per index, matching standard part swapping
      List<Identifier> parent = List.of(id);
      multiRecipes = Arrays.stream(Ingredients.getItems(this.tools)).flatMap(stack -> {
        ToolStack tool = ToolStack.from(stack);
        // JEI only shows up to 5 slots
        if (ToolMaterialHook.stats(tool.getDefinition()).size() > MAX_SLOTS) {
          return Stream.empty();
        }
        Identifier toolId = id.withSuffix('/' + Loadables.ITEM.getKey(stack.getItem()).toDebugFileName());
        return Arrays.stream(indices).filter(VALID_SLOT).mapToObj(i -> {
          ToolStack copy = tool.copy();
          return NamedRecipe.<IDisplayToolTinkering>of(toolId.withSuffix("/part_" + i), parent, new PartDisplayRecipe(i,
            // one part per material
            materials.stream().map(part::withMaterialForDisplay).toList(),
            // single tool with the material to swap left blank
            List.of(withMaterial(copy, i, ToolBuildHandler.getRenderMaterial(0)).copy()),
            // one output per material
            materials.stream().map(mat -> withMaterial(copy, i, mat).copy()).toList(),
            // part info
            materials, part
          ));
        });
      }).toList();
    }
    return multiRecipes;
  }
}
