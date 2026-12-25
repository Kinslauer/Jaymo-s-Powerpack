package com.jaymostinkering.neo.fluids.crafting;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.stream.Stream;

/** Matches only an empty stack */
public final class EmptyFluidIngredient extends FluidIngredient {
  public static final EmptyFluidIngredient INSTANCE = new EmptyFluidIngredient();
  public static final MapCodec<EmptyFluidIngredient> CODEC = MapCodec.unit(INSTANCE);
  public static final StreamCodec<RegistryFriendlyByteBuf, EmptyFluidIngredient> STREAM_CODEC = StreamCodec.unit(INSTANCE);

  private EmptyFluidIngredient() {}

  @Override
  public boolean test(FluidStack stack) {
    return stack.isEmpty();
  }

  @Override
  protected Stream<FluidStack> generateStacks() {
    return Stream.empty();
  }

  @Override
  public boolean isSimple() {
    return true;
  }

  @Override
  public FluidIngredientType<?> getType() {
    return FluidIngredientTypes.EMPTY;
  }

  @Override
  public int hashCode() {
    return 0;
  }

  @Override
  public boolean equals(Object obj) {
    return obj == this;
  }
}
