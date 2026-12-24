package com.jaymostinkering.neo.event.entity;

import com.jaymostinkering.neo.bus.Event;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Adds attributes to entity types that already have attributes, as NeoForge's EntityAttributeModificationEvent. Posted
 * on the start-up bus when the game freezes its registries, from Fabric's default attribute MODIFY event, so every
 * mod's entities are listed; the additions are then added to those entities' default attributes.
 */
public class EntityAttributeModificationEvent extends Event {
  /** Additions per entity type, read when default attributes are looked up */
  public static final Map<EntityType<? extends LivingEntity>, List<Addition>> ADDITIONS = new IdentityHashMap<>();

  public record Addition(Holder<Attribute> attribute, double value) {}

  private final List<EntityType<? extends LivingEntity>> types = new ArrayList<>();

  @SuppressWarnings("unchecked")
  public EntityAttributeModificationEvent() {
    for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
      if (DefaultAttributes.hasSupplier(type)) {
        types.add((EntityType<? extends LivingEntity>) type);
      }
    }
  }

  /** Every entity type that has attributes */
  public List<EntityType<? extends LivingEntity>> getTypes() {
    return types;
  }

  public void add(EntityType<? extends LivingEntity> type, Holder<Attribute> attribute, double value) {
    ADDITIONS.computeIfAbsent(type, t -> new ArrayList<>()).add(new Addition(attribute, value));
  }

  public void add(EntityType<? extends LivingEntity> type, Holder<Attribute> attribute) {
    add(type, attribute, attribute.value().getDefaultValue());
  }

  public boolean has(EntityType<? extends LivingEntity> type, Holder<Attribute> attribute) {
    AttributeSupplier supplier = DefaultAttributes.getSupplier(type);
    return supplier.hasAttribute(attribute) || ADDITIONS.getOrDefault(type, List.of()).stream().anyMatch(a -> a.attribute().equals(attribute));
  }
}
