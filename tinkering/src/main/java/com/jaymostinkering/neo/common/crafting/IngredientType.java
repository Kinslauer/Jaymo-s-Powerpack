package com.jaymostinkering.neo.common.crafting;

import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredientSerializer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * A kind of custom ingredient, as NeoForge's IngredientType: its codecs. Once registered in
 * {@link NeoForgeRegistries#INGREDIENT_TYPES} it is also handed to Fabric as a {@link CustomIngredientSerializer}, so the
 * ingredient loads anywhere a vanilla ingredient does.
 */
public final class IngredientType<T extends ICustomIngredient> {
  private final MapCodec<T> codec;
  private final StreamCodec<? super RegistryFriendlyByteBuf, T> streamCodec;
  private Serializer<T> serializer;

  public IngredientType(MapCodec<T> codec, StreamCodec<? super RegistryFriendlyByteBuf, T> streamCodec) {
    this.codec = codec;
    this.streamCodec = streamCodec;
  }

  public IngredientType(MapCodec<T> codec) {
    this(codec, ByteBufCodecs.fromCodecWithRegistries(codec.codec()));
  }

  public MapCodec<T> codec() {
    return codec;
  }

  public StreamCodec<? super RegistryFriendlyByteBuf, T> streamCodec() {
    return streamCodec;
  }

  /** The Fabric serializer for this type, made when it is registered */
  public CustomIngredientSerializer<T> serializer() {
    return Objects.requireNonNull(serializer, "Ingredient type used before it was registered");
  }

  /** Hands this type to Fabric under its registry name */
  public void bind(Identifier id) {
    if (serializer == null) {
      serializer = new Serializer<>(id, this);
      CustomIngredientSerializer.register(serializer);
    }
  }

  private record Serializer<T extends ICustomIngredient>(Identifier id, IngredientType<T> type) implements CustomIngredientSerializer<T> {
    @Override
    public Identifier getIdentifier() {
      return id;
    }

    @Override
    public MapCodec<T> getCodec() {
      return type.codec;
    }

    @SuppressWarnings("unchecked")
    @Override
    public StreamCodec<RegistryFriendlyByteBuf, T> getStreamCodec() {
      return (StreamCodec<RegistryFriendlyByteBuf, T>) type.streamCodec;
    }
  }
}
