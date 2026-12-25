package com.jaymostinkering.neo.common.crafting;

import net.minecraft.world.level.ItemLike;
import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import slimeknights.mantle.recipe.ingredient.IngredientHelper;

import java.util.stream.Stream;

/** What NeoForge and older versions offer on Ingredient itself: an empty ingredient, tags by key and display stacks */
public final class Ingredients {
  private Ingredients() {}

  private static final IngredientType<EmptyIngredient> EMPTY_TYPE = new IngredientType<>(MapCodec.unit(EmptyIngredient.INSTANCE));

  /** Ingredient matching only empty stacks. Compare using {@link #isEmpty(Ingredient)}, as reading one makes a new instance. */
  public static final Ingredient EMPTY = EmptyIngredient.INSTANCE.toVanilla();

  /** Registers the empty ingredient's type */
  public static void init() {
    Registry.register(NeoForgeRegistries.INGREDIENT_TYPES, Identifier.fromNamespaceAndPath("jaymostinkering", "empty"), EMPTY_TYPE);
    EMPTY_TYPE.bind(Identifier.fromNamespaceAndPath("jaymostinkering", "empty"));
    BlockTagIngredient.register();
  }

  /** Whether this is the empty ingredient */
  public static boolean isEmpty(Ingredient ingredient) {
    return ingredient == EMPTY || ingredient.getCustomIngredient() instanceof EmptyIngredient;
  }

  /** Ingredient for everything in the tag, which may be filled in later */
  public static Ingredient of(TagKey<Item> tag) {
    return Ingredient.of(IngredientHelper.itemSet(tag));
  }

  /** Ingredient for any of the items; here so one name covers items and tags */
  public static Ingredient of(ItemLike... items) {
    return Ingredient.of(items);
  }

  /** Stacks to show as matching the ingredient */
  public static ItemStack[] getItems(Ingredient ingredient) {
    return isEmpty(ingredient) ? new ItemStack[0] : IngredientStacks.of(ingredient).toArray(ItemStack[]::new);
  }

  /** The one instance of the empty ingredient */
  private enum EmptyIngredient implements ICustomIngredient {
    INSTANCE;

    @Override
    public boolean test(ItemStack stack) {
      return stack.isEmpty();
    }

    @Override
    public Stream<ItemStack> getItems() {
      return Stream.empty();
    }

    @Override
    public boolean isSimple() {
      return true;
    }

    @Override
    public IngredientType<?> getType() {
      return EMPTY_TYPE;
    }
  }
}
