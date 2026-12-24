package com.jaymostinkering.neo.common.conditions;

import com.jaymostinkering.neo.event.AddReloadListenerEvent;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditionType;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Carries NeoForge style load conditions inside Fabric's {@code fabric:load_conditions}, so recipes, advancements and
 * loot tables that Minecraft loads itself can be guarded by the conditions Mantle and Tinkers' Construct define (a tag
 * having entries, a config option being on). Mantle's own data loaders read {@link ICondition#CONDITIONS_KEY} directly.
 */
public record NeoForgeConditions(List<ICondition> conditions) implements ResourceCondition {
  public static final MapCodec<NeoForgeConditions> CODEC = ICondition.LIST_CODEC.xmap(NeoForgeConditions::new, NeoForgeConditions::conditions).fieldOf("conditions");
  public static final ResourceConditionType<NeoForgeConditions> TYPE = ResourceConditionType.create(Identifier.fromNamespaceAndPath("jaymostinkering", "conditions"), CODEC);

  @Override
  public ResourceConditionType<?> getType() {
    return TYPE;
  }

  @Override
  public boolean test(RegistryOps.@Nullable RegistryInfoLookup registryInfo) {
    return ICondition.conditionsMatched(conditions, AddReloadListenerEvent.currentConditionContext);
  }
}
