package com.jaymostinkering.neo.fluids.crafting;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.material.Fluid;

import java.util.Arrays;
import java.util.stream.Stream;

/** A fluid ingredient with an amount in millibuckets, as NeoForge's SizedFluidIngredient */
public record SizedFluidIngredient(FluidIngredient ingredient, int amount) {
  public static final MapCodec<SizedFluidIngredient> FLAT_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
    FluidIngredient.MAP_CODEC_NONEMPTY.forGetter(SizedFluidIngredient::ingredient),
    ExtraCodecs.POSITIVE_INT.optionalFieldOf("amount", com.jaymostinkering.neo.fluids.FluidType.BUCKET_VOLUME).forGetter(SizedFluidIngredient::amount)
  ).apply(instance, SizedFluidIngredient::new));
  public static final Codec<SizedFluidIngredient> NESTED_CODEC = RecordCodecBuilder.create(instance -> instance.group(
    FluidIngredient.CODEC_NON_EMPTY.fieldOf("ingredient").forGetter(SizedFluidIngredient::ingredient),
    ExtraCodecs.POSITIVE_INT.optionalFieldOf("amount", com.jaymostinkering.neo.fluids.FluidType.BUCKET_VOLUME).forGetter(SizedFluidIngredient::amount)
  ).apply(instance, SizedFluidIngredient::new));
  public static final StreamCodec<RegistryFriendlyByteBuf, SizedFluidIngredient> STREAM_CODEC = StreamCodec.composite(
    FluidIngredient.STREAM_CODEC, SizedFluidIngredient::ingredient,
    ByteBufCodecs.VAR_INT, SizedFluidIngredient::amount,
    SizedFluidIngredient::new);

  public SizedFluidIngredient {
    if (amount <= 0) {
      throw new IllegalArgumentException("Size must be positive");
    }
  }

  public static SizedFluidIngredient of(Fluid fluid, int amount) {
    return new SizedFluidIngredient(FluidIngredient.single(fluid), amount);
  }

  public static SizedFluidIngredient of(FluidStack stack) {
    return new SizedFluidIngredient(FluidIngredient.single(stack), stack.getAmount());
  }

  public static SizedFluidIngredient of(TagKey<Fluid> tag, int amount) {
    return new SizedFluidIngredient(FluidIngredient.tag(tag), amount);
  }

  /** Whether the stack matches and has enough */
  public boolean test(FluidStack stack) {
    return ingredient.test(stack) && stack.getAmount() >= amount;
  }

  /** The matching stacks at this amount */
  public FluidStack[] getFluids() {
    return Stream.of(ingredient.getStacks()).map(s -> s.copyWithAmount(amount)).toArray(FluidStack[]::new);
  }

  @Override
  public String toString() {
    return amount + "x " + Arrays.toString(ingredient.getStacks());
  }
}
