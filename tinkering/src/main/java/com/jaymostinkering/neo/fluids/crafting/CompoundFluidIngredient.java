package com.jaymostinkering.neo.fluids.crafting;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.List;
import java.util.stream.Stream;

/** Matches if any of its children match */
public final class CompoundFluidIngredient extends FluidIngredient {
  public static final MapCodec<CompoundFluidIngredient> CODEC = FluidIngredient.LIST_CODEC_NON_EMPTY.xmap(CompoundFluidIngredient::new, CompoundFluidIngredient::children).fieldOf("children");
  public static final StreamCodec<RegistryFriendlyByteBuf, CompoundFluidIngredient> STREAM_CODEC = FluidIngredient.STREAM_CODEC.apply(
    net.minecraft.network.codec.ByteBufCodecs.list()).map(CompoundFluidIngredient::new, CompoundFluidIngredient::children);

  private final List<FluidIngredient> children;

  public CompoundFluidIngredient(List<? extends FluidIngredient> children) {
    if (children.isEmpty()) {
      throw new IllegalArgumentException("Compound fluid ingredient must have at least one child");
    }
    this.children = List.copyOf(children);
  }

  /** Makes one ingredient from these, empty for none and the child itself for one */
  public static FluidIngredient of(List<FluidIngredient> children) {
    if (children.isEmpty()) {
      return FluidIngredient.empty();
    }
    if (children.size() == 1) {
      return children.getFirst();
    }
    return new CompoundFluidIngredient(children);
  }

  public static FluidIngredient of(FluidIngredient... children) {
    return of(List.of(children));
  }

  public static FluidIngredient of(Stream<FluidIngredient> children) {
    return of(children.toList());
  }

  public List<FluidIngredient> children() {
    return children;
  }

  @Override
  public boolean test(FluidStack stack) {
    for (FluidIngredient child : children) {
      if (child.test(stack)) {
        return true;
      }
    }
    return false;
  }

  @Override
  protected Stream<FluidStack> generateStacks() {
    return children.stream().flatMap(child -> Stream.of(child.getStacks()));
  }

  @Override
  public boolean isSimple() {
    return children.stream().allMatch(FluidIngredient::isSimple);
  }

  @Override
  public FluidIngredientType<?> getType() {
    return FluidIngredientTypes.COMPOUND;
  }

  @Override
  public int hashCode() {
    return children.hashCode();
  }

  @Override
  public boolean equals(Object obj) {
    return obj == this || obj instanceof CompoundFluidIngredient other && other.children.equals(this.children);
  }
}
