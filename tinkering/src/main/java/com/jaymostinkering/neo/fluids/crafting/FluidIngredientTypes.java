package com.jaymostinkering.neo.fluids.crafting;

import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

/** The built-in fluid ingredient types, under NeoForge's names so Tinkers' data files load unchanged */
public final class FluidIngredientTypes {
  private FluidIngredientTypes() {}

  public static final FluidIngredientType<EmptyFluidIngredient> EMPTY = new FluidIngredientType<>(EmptyFluidIngredient.CODEC, EmptyFluidIngredient.STREAM_CODEC);
  public static final FluidIngredientType<SingleFluidIngredient> SINGLE = new FluidIngredientType<>(SingleFluidIngredient.CODEC, SingleFluidIngredient.STREAM_CODEC);
  public static final FluidIngredientType<TagFluidIngredient> TAG = new FluidIngredientType<>(TagFluidIngredient.CODEC, TagFluidIngredient.STREAM_CODEC);
  public static final FluidIngredientType<CompoundFluidIngredient> COMPOUND = new FluidIngredientType<>(CompoundFluidIngredient.CODEC, CompoundFluidIngredient.STREAM_CODEC);

  /** Registers the types; called from the shim's init */
  public static void register() {
    Registry<FluidIngredientType<?>> registry = NeoForgeRegistries.FLUID_INGREDIENT_TYPES;
    Registry.register(registry, Identifier.fromNamespaceAndPath("neoforge", "empty"), EMPTY);
    Registry.register(registry, Identifier.fromNamespaceAndPath("neoforge", "single"), SINGLE);
    Registry.register(registry, Identifier.fromNamespaceAndPath("neoforge", "tag"), TAG);
    Registry.register(registry, Identifier.fromNamespaceAndPath("neoforge", "compound"), COMPOUND);
  }
}
