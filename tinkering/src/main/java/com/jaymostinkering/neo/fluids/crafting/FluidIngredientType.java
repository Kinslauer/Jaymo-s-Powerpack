package com.jaymostinkering.neo.fluids.crafting;

import com.mojang.serialization.MapCodec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** A kind of fluid ingredient: its codecs, as NeoForge's FluidIngredientType */
public record FluidIngredientType<T extends FluidIngredient>(MapCodec<T> codec, StreamCodec<? super RegistryFriendlyByteBuf, T> streamCodec) {
  public FluidIngredientType(MapCodec<T> codec) {
    this(codec, ByteBufCodecs.fromCodecWithRegistries(codec.codec()));
  }
}
