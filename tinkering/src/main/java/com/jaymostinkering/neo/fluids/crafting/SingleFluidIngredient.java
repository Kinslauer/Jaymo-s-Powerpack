package com.jaymostinkering.neo.fluids.crafting;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

import java.util.stream.Stream;

/** Matches one fluid */
public final class SingleFluidIngredient extends FluidIngredient {
  public static final MapCodec<SingleFluidIngredient> CODEC = BuiltInRegistries.FLUID.holderByNameCodec()
    .validate(fluid -> fluid.is(Fluids.EMPTY.builtInRegistryHolder()) ? DataResult.error(() -> "Fluid must not be minecraft:empty") : DataResult.success(fluid))
    .fieldOf("fluid").xmap(SingleFluidIngredient::new, SingleFluidIngredient::fluid);
  public static final StreamCodec<RegistryFriendlyByteBuf, SingleFluidIngredient> STREAM_CODEC = ByteBufCodecs.holderRegistry(Registries.FLUID)
    .map(SingleFluidIngredient::new, SingleFluidIngredient::fluid);

  private final Holder<Fluid> fluid;

  public SingleFluidIngredient(Holder<Fluid> fluid) {
    if (fluid.is(Fluids.EMPTY.builtInRegistryHolder())) {
      throw new IllegalStateException("SingleFluidIngredient must not be constructed with minecraft:empty, use FluidIngredient.empty() instead!");
    }
    this.fluid = fluid;
  }

  public Holder<Fluid> fluid() {
    return fluid;
  }

  @Override
  public boolean test(FluidStack stack) {
    return stack.is(fluid);
  }

  @Override
  protected Stream<FluidStack> generateStacks() {
    return Stream.of(new FluidStack(fluid, FluidType.BUCKET_VOLUME));
  }

  @Override
  public boolean isSimple() {
    return true;
  }

  @Override
  public FluidIngredientType<?> getType() {
    return FluidIngredientTypes.SINGLE;
  }

  @Override
  public int hashCode() {
    return fluid.value().hashCode();
  }

  @Override
  public boolean equals(Object obj) {
    return obj == this || obj instanceof SingleFluidIngredient other && other.fluid.is(this.fluid);
  }
}
