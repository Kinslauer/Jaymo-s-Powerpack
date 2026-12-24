package slimeknights.tconstruct.library.recipe.material;

import net.minecraft.world.item.crafting.Recipe;
import com.jaymostinkering.neo.common.crafting.Ingredients;
import lombok.Getter;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.recipe.ICustomOutputRecipe;
import slimeknights.mantle.recipe.helper.ItemOutput;
import slimeknights.mantle.recipe.helper.LoadableRecipeSerializer;
import slimeknights.mantle.recipe.input.SingleItemInput;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.tables.TinkerTables;

import java.util.Arrays;
import java.util.List;

/**
 * Recipe assigning materials to items.
 * @see slimeknights.tconstruct.library.recipe.casting.material.MaterialFluidRecipe
 */
public class MaterialRecipe implements ICustomOutputRecipe<SingleItemInput>, IMaterialValue, IDisplayMaterialRecipe {
  /** Empty material instance for the cache */
  public static final MaterialRecipe EMPTY = new MaterialRecipe("", Ingredients.EMPTY, 0, 0, MaterialId.UNKNOWN, ItemOutput.EMPTY);
  public static final RecordLoadable<MaterialRecipe> LOADER = RecordLoadable.create(
    LoadableRecipeSerializer.RECIPE_GROUP,
    Loadables.ITEM_INGREDIENT_NONEMPTY.requiredField("ingredient", MaterialRecipe::getIngredient),
    IMaterialValue.VALUE_FIELD,
    IMaterialValue.NEEDED_FIELD,
    MaterialVariantId.LOADABLE.requiredField("material", r -> r.getMaterial().id()),
    ItemOutput.OPTIONAL_STACK_LOADABLE.defaultField("leftover", ItemOutput.EMPTY, false, r -> r.leftover),
    MaterialRecipe::new);

  /** Vanilla requires 4 ingots for full repair, we drop it down to 3 to mesh better with nuggets and blocks and to fit small head costs better */
  public static final float INGOTS_PER_REPAIR = 3f;

  @Getter
  protected final String group;
  @Getter
  protected final Ingredient ingredient;
  /** Amount of material this recipe returns */
  @Getter
  protected final int value;
  /** Amount of input items needed to craft this material */
  @Getter
  protected final int needed;
  /** Material ID for the recipe return */
  @Getter
  protected final MaterialVariant material;
  /** Leftover stack of value 1, used if the value is more than 1 */
  protected final ItemOutput leftover;

  /**
   * Creates a new material recipe
   */
  @SuppressWarnings("WeakerAccess")
  public MaterialRecipe(String group, Ingredient ingredient, int value, int needed, MaterialVariantId materialId, ItemOutput leftover) {
    this.group = group;
    this.ingredient = ingredient;
    this.value = value;
    this.needed = needed;
    this.material = MaterialVariant.create(materialId);
    // ignore leftover if the value is 1, its useless to us
    this.leftover = value > 1 ? leftover : ItemOutput.EMPTY;

    // save recipe into the cache
    // TODO: migrate away from recipes?
    MaterialRecipeCache.registerRecipe(this);
  }

  /* Basic */

  @Override
  public RecipeType<? extends Recipe<SingleItemInput>> getType() {
    return TinkerRecipes.materialType.get();
  }


  @Override
  public RecipeSerializer<? extends Recipe<SingleItemInput>> getSerializer() {
    return TinkerRecipes.materialItem.get();
  }

  @Override
  public boolean hasLeftover() {
    return !this.leftover.isEmpty();
  }

  @Override
  public ItemStack getLeftover() {
    // TODO: would be nice to not copy for the recipe display
    return this.leftover.get().copy();
  }

  /* Material methods */

  @Override
  public boolean matches(SingleItemInput inv, Level worldIn) {
    return material.isBound() && this.ingredient.test(inv.getItem());
  }

  public NonNullList<Ingredient> getIngredients() {
    return NonNullList.of(Ingredients.EMPTY, ingredient);
  }

  /** Cache of the display items list */
  private List<ItemStack> displayItems = null;

  /** Gets a list of stacks for display in the recipe */
  @Override
  public List<ItemStack> getDisplayItems() {
    if (displayItems == null) {
      if (needed > 1) {
        displayItems = Arrays.stream(Ingredients.getItems(ingredient)).map(stack -> stack.copyWithCount(needed)).toList();
      } else {
        displayItems = List.of(Ingredients.getItems(ingredient));
      }
    }
    return displayItems;
  }

  /**
   * Gets the amount to repair per item for tool repair
   * @param amount  Base material amount, typically the head durability stat
   * @return  Float amount per item to repair
   */
  public float scaleRepair(float amount) {
    // not cached as it may vary per stat type
    return this.getValue() * amount / INGOTS_PER_REPAIR / this.getNeeded();
  }

  /** Checks that all materials in this recipe are known */
  @Override
  public boolean isVisible() {
    return material.isBound() && !material.get().isHidden();
  }
}
