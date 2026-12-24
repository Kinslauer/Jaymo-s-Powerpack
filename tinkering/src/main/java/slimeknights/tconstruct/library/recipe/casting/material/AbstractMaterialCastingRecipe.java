package slimeknights.tconstruct.library.recipe.casting.material;

import net.minecraft.world.item.crafting.Recipe;
import lombok.Getter;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import com.jaymostinkering.neo.fluids.FluidStack;
import slimeknights.mantle.data.loadable.field.LoadableField;
import slimeknights.mantle.data.loadable.primitive.IntLoadable;
import slimeknights.mantle.data.predicate.IJsonPredicate;
import slimeknights.tconstruct.library.json.predicate.material.MaterialPredicate;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.recipe.casting.AbstractCastingRecipe;
import slimeknights.tconstruct.library.recipe.casting.CastingRecipeInput;
import slimeknights.tconstruct.library.recipe.casting.ICastingRecipe;

import java.util.List;

/**
 * Casting recipe that takes an arbitrary fluid of a given amount and set the material on the output based on that fluid
 */
public abstract class AbstractMaterialCastingRecipe extends AbstractCastingRecipe {
  protected static final LoadableField<Integer,AbstractMaterialCastingRecipe> ITEM_COST_FIELD = IntLoadable.FROM_ONE.requiredField("item_cost", r -> r.itemCost);
  protected static final LoadableField<IJsonPredicate<MaterialVariant>,AbstractMaterialCastingRecipe> MATERIALS_FIELD = MaterialPredicate.LOADER.defaultField("allowed_materials", r -> r.materials);

  private final RecipeSerializer<?> serializer;
  protected final int itemCost;
  protected final IJsonPredicate<MaterialVariant> materials;

  public AbstractMaterialCastingRecipe(RecipeType<?> type, RecipeSerializer<?> serializer, String group, Ingredient cast, int itemCost, boolean consumed, boolean switchSlots, IJsonPredicate<MaterialVariant> materials) {
    super(type, group, cast, consumed, switchSlots);
    this.serializer = serializer;
    this.itemCost = itemCost;
    this.materials = materials;
  }

  /** Gets the material fluid recipe for the given recipe */
  protected MaterialFluidRecipe getFluidRecipe(CastingRecipeInput inv) {
    return MaterialCastingLookup.getCastingFluid(inv.getFluid().getFluid(), materials);
  }

  @Override
  public int getCoolingTime(CastingRecipeInput inv) {
    MaterialFluidRecipe recipe = getFluidRecipe(inv);
    if (recipe != MaterialFluidRecipe.EMPTY) {
      return ICastingRecipe.calcCoolingTime(recipe.getTemperature(), recipe.getFluidAmount(inv.getFluid().getFluid()) * itemCost);
    }
    return 1;
  }

  @Override
  public int getFluidAmount(CastingRecipeInput inv) {
    return getFluidRecipe(inv).getFluidAmount(inv.getFluid().getFluid()) * itemCost;
  }

  /** Resizes the fluid with respect to the item cost */
  protected FluidStack resizeFluid(FluidStack fluid) {
    if (itemCost == 1) {
      return fluid;
    }
    return fluid.copyWithAmount(itemCost * fluid.getAmount());
  }

  /** Resizes the list of the fluids with respect to the item cost */
  protected List<FluidStack> resizeFluids(List<FluidStack> fluids) {
    if (itemCost != 1) {
      return fluids.stream().map(this::resizeFluid).toList();
    }
    return fluids;
  }

  @SuppressWarnings("unchecked")
  @Override
  public RecipeSerializer<? extends Recipe<CastingRecipeInput>> getSerializer() {
    return (RecipeSerializer<? extends Recipe<CastingRecipeInput>>) serializer;
  }
}
