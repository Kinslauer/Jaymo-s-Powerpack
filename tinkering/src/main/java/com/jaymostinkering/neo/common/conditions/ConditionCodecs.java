package com.jaymostinkering.neo.common.conditions;

import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

/** The built-in load conditions, under NeoForge's names so Tinkers' data files load unchanged */
public final class ConditionCodecs {
  private ConditionCodecs() {}

  public static void register() {
    register("true", TrueCondition.CODEC);
    register("false", FalseCondition.CODEC);
    register("not", NotCondition.CODEC);
    register("and", AndCondition.CODEC);
    register("or", OrCondition.CODEC);
    register("mod_loaded", ModLoadedCondition.CODEC);
    register("item_exists", ItemExistsCondition.CODEC);
    ResourceConditions.register(NeoForgeConditions.TYPE);
  }

  private static void register(String name, MapCodec<? extends ICondition> codec) {
    Registry.register(NeoForgeRegistries.CONDITION_SERIALIZERS, Identifier.fromNamespaceAndPath("neoforge", name), codec);
  }
}
