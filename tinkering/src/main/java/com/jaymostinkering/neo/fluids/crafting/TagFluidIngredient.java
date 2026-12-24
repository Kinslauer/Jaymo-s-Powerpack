package com.jaymostinkering.neo.fluids.crafting;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;

import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/** Matches the fluids in a tag */
public final class TagFluidIngredient extends FluidIngredient {
  public static final MapCodec<TagFluidIngredient> CODEC = TagKey.codec(Registries.FLUID).xmap(TagFluidIngredient::new, TagFluidIngredient::tag).fieldOf("tag");
  public static final StreamCodec<RegistryFriendlyByteBuf, TagFluidIngredient> STREAM_CODEC = net.minecraft.resources.Identifier.STREAM_CODEC
    .map(id -> new TagFluidIngredient(TagKey.create(Registries.FLUID, id)), i -> i.tag.location()).cast();

  private final TagKey<Fluid> tag;

  public TagFluidIngredient(TagKey<Fluid> tag) {
    this.tag = tag;
  }

  public TagKey<Fluid> tag() {
    return tag;
  }

  @Override
  public boolean test(FluidStack stack) {
    return stack.is(tag);
  }

  @Override
  protected Stream<FluidStack> generateStacks() {
    return StreamSupport.stream(BuiltInRegistries.FLUID.getTagOrEmpty(tag).spliterator(), false)
      .map(Holder::value)
      .filter(fluid -> fluid.isSource(fluid.defaultFluidState()))
      .map(fluid -> new FluidStack(fluid, FluidType.BUCKET_VOLUME));
  }

  @Override
  public boolean isSimple() {
    return true;
  }

  @Override
  public FluidIngredientType<?> getType() {
    return FluidIngredientTypes.TAG;
  }

  @Override
  public int hashCode() {
    return tag.hashCode();
  }

  @Override
  public boolean equals(Object obj) {
    return obj == this || obj instanceof TagFluidIngredient other && other.tag.equals(this.tag);
  }
}
