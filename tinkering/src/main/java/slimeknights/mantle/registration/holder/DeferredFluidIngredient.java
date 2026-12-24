package slimeknights.mantle.registration.holder;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import com.jaymostinkering.neo.fluids.crafting.FluidIngredient;
import com.jaymostinkering.neo.fluids.crafting.FluidIngredientType;
import com.jaymostinkering.neo.registries.DeferredHolder;
import com.jaymostinkering.neo.registries.NeoForgeRegistries;

/** {@link DeferredHolder} for a {@link FluidIngredientType}. */
public class DeferredFluidIngredient<T extends FluidIngredient> extends DeferredHolder<FluidIngredientType<?>,FluidIngredientType<T>> {
  protected DeferredFluidIngredient(ResourceKey<FluidIngredientType<?>> key) {
    super(key);
  }

  /** Creates a new instance for the given resource location */
  public static <T extends FluidIngredient> DeferredFluidIngredient<T> createType(Identifier key) {
    return createType(ResourceKey.create(NeoForgeRegistries.Keys.FLUID_INGREDIENT_TYPES, key));
  }

  /** Creates a new instance for the given resource key */
  public static <T extends FluidIngredient> DeferredFluidIngredient<T> createType(ResourceKey<FluidIngredientType<?>> key) {
    return new DeferredFluidIngredient<>(key);
  }
}
