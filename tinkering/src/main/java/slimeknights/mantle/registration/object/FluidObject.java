package slimeknights.mantle.registration.object;

import net.minecraft.core.registries.Registries;
import lombok.Getter;
import lombok.experimental.Accessors;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.Fluid;
import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.fluids.crafting.FluidIngredient;
import com.jaymostinkering.neo.fluids.crafting.SizedFluidIngredient;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.recipe.helper.FluidOutput;
import slimeknights.mantle.recipe.ingredient.IngredientHelper;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * Object containing registry entries for a fluid with no flowing form.
 * @param <F>  Fluid class
 * @see FlowingFluidObject
 */
@SuppressWarnings("WeakerAccess")
public class FluidObject<F extends Fluid> extends HolderWrapper<Fluid, F> implements ItemLike, IdAwareObject {
  /** Fluid name, used for tag creation */
  @Getter @Accessors(fluent = true)
  protected final Identifier id;

  /** Tag in the forge namespace, crafting equivalence */
  @Getter @Nullable
  protected final TagKey<Fluid> commonTag;
  private final Supplier<? extends FluidType> type;

  /** Main constructor */
  public FluidObject(Identifier id, @Nullable String tagName, Supplier<? extends FluidType> type, Holder<Fluid> still) {
    super(still);
    this.id = id;
    this.commonTag = tagName == null ? null : TagKey.create(Registries.FLUID, Mantle.commonResource(tagName));
    this.type = type;
  }

  /** Gets the fluid type for this object */
  public FluidType getType() {
    return type.get();
  }

  /**
   * Gets the bucket form of this fluid.
   * @return  Bucket form, or null if no bucket
   * @see #asItem()
   */
  @Nullable
  public Item getBucket() {
    Item bucket = asItem();
    if (bucket == Items.AIR) {
      return null;
    }
    return bucket;
  }

  /**
   * Gets the bucket form of this fluid
   * @return  Bucket form, or air if no bucket
   * @see #getBucket()
   */
  @Override
  public Item asItem() {
    return get().getBucket();
  }

  /** Gets a holder set using either the fluid tag or the still value. */
  public HolderSet<Fluid> holderSet() {
    if (commonTag != null) {
      return IngredientHelper.fluidSet(commonTag);
    }
    return HolderSet.direct(getHolder());
  }

  /**
   * Creates a sizeless ingredient from this object
   * @return  Ingredient instance
   */
  public FluidIngredient ingredient() {
    if (commonTag != null) {
      return FluidIngredient.tag(commonTag);
    }
    return FluidIngredient.single(get());
  }

  /**
   * Creates a sized ingredient from this object
   * @param amount     Ingredient amount
   * @return  Ingredient instance
   */
  public SizedFluidIngredient ingredient(int amount) {
    return new SizedFluidIngredient(ingredient(), amount);
  }

  /**
   * Creates a recipe result from this object
   * @param amount     Result amount
   * @return  Result instance
   */
  public FluidOutput result(int amount) {
    if (commonTag != null) {
      return FluidOutput.fromTag(commonTag, amount);
    }
    return FluidOutput.fromFluid(get(), amount);
  }
}
