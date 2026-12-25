package com.jaymostinkering.neo.common.crafting;

import net.minecraft.world.item.Item;
import net.minecraft.tags.TagKey;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;

import java.util.Arrays;

/** An ingredient with a count, as NeoForge's SizedIngredient */
public record SizedIngredient(Ingredient ingredient, int count) {
  /** 26.3 ingredients are tag or item lists with no map form, so unlike NeoForge the ingredient sits under "ingredient" here too */
  public static final Codec<SizedIngredient> FLAT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
    Ingredient.CODEC.fieldOf("ingredient").forGetter(SizedIngredient::ingredient),
    ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(SizedIngredient::count)
  ).apply(instance, SizedIngredient::new));
  public static final Codec<SizedIngredient> NESTED_CODEC = FLAT_CODEC;
  public static final StreamCodec<RegistryFriendlyByteBuf, SizedIngredient> STREAM_CODEC = StreamCodec.composite(
    Ingredient.CONTENTS_STREAM_CODEC, SizedIngredient::ingredient,
    ByteBufCodecs.VAR_INT, SizedIngredient::count,
    SizedIngredient::new);

  public SizedIngredient {
    if (count <= 0) {
      throw new IllegalArgumentException("Size must be positive");
    }
  }

  public static SizedIngredient of(ItemLike item, int count) {
    return new SizedIngredient(Ingredient.of(item), count);
  }

  public static SizedIngredient of(TagKey<Item> tag, int count) {
    return new SizedIngredient(Ingredients.of(tag), count);
  }

  /** Whether the stack matches and has enough items */
  public boolean test(ItemStack stack) {
    return ingredient.test(stack) && stack.getCount() >= count;
  }

  /** The matching stacks at this count */
  public ItemStack[] getItems() {
    return IngredientStacks.of(ingredient).stream().map(stack -> stack.copyWithCount(count)).toArray(ItemStack[]::new);
  }

  @Override
  public String toString() {
    return count + "x " + Arrays.toString(getItems());
  }
}
