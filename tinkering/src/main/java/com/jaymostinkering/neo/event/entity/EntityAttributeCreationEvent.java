package com.jaymostinkering.neo.event.entity;

import com.jaymostinkering.neo.bus.Event;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;

/** Where mods give their own living entities their attributes, as NeoForge's EntityAttributeCreationEvent */
public class EntityAttributeCreationEvent extends Event {
  public void put(EntityType<? extends LivingEntity> entity, AttributeSupplier map) {
    FabricDefaultAttributeRegistry.register(entity, map);
  }
}
