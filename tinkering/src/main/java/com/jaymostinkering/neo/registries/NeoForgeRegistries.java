package com.jaymostinkering.neo.registries;

import com.jaymostinkering.neo.common.conditions.ICondition;
import com.jaymostinkering.neo.common.crafting.IngredientType;
import com.jaymostinkering.neo.common.loot.IGlobalLootModifier;
import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.fluids.crafting.FluidIngredientType;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/** The registries NeoForge adds that Mantle and Tinkers' Construct use, made with Fabric's registry builder. */
public final class NeoForgeRegistries {
  private NeoForgeRegistries() {}

  public static final Registry<FluidType> FLUID_TYPES = FabricRegistryBuilder.create(Keys.FLUID_TYPES).attribute(RegistryAttribute.SYNCED).buildAndRegister();
  public static final Registry<MapCodec<? extends ICondition>> CONDITION_SERIALIZERS = FabricRegistryBuilder.create(Keys.CONDITION_CODECS).buildAndRegister();
  public static final Registry<IngredientType<?>> INGREDIENT_TYPES = FabricRegistryBuilder.create(Keys.INGREDIENT_TYPES).attribute(RegistryAttribute.SYNCED).buildAndRegister();
  public static final Registry<FluidIngredientType<?>> FLUID_INGREDIENT_TYPES = FabricRegistryBuilder.create(Keys.FLUID_INGREDIENT_TYPES).attribute(RegistryAttribute.SYNCED).buildAndRegister();
  public static final Registry<MapCodec<? extends IGlobalLootModifier>> GLOBAL_LOOT_MODIFIER_SERIALIZERS = FabricRegistryBuilder.create(Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS).buildAndRegister();

  /** Called at mod init so the registries exist before anything is registered into them */
  public static void init() {}

  public static final class Keys {
    private Keys() {}

    public static final ResourceKey<Registry<FluidType>> FLUID_TYPES = key("fluid_type");
    public static final ResourceKey<Registry<MapCodec<? extends ICondition>>> CONDITION_CODECS = key("condition_codecs");
    public static final ResourceKey<Registry<IngredientType<?>>> INGREDIENT_TYPES = key("ingredient_serializer");
    public static final ResourceKey<Registry<FluidIngredientType<?>>> FLUID_INGREDIENT_TYPES = key("fluid_ingredient_type");
    public static final ResourceKey<Registry<MapCodec<? extends IGlobalLootModifier>>> GLOBAL_LOOT_MODIFIER_SERIALIZERS = key("global_loot_modifier_serializers");

    private static <T> ResourceKey<Registry<T>> key(String name) {
      return ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("jaymostinkering", name));
    }
  }
}
