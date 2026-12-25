package com.jaymostinkering.mixin;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnPlacements;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** Reads which entities already have a spawn placement, so a second registration adds to it instead of failing */
@Mixin(SpawnPlacements.class)
public interface SpawnPlacementsAccessor {
  @Accessor("DATA_BY_TYPE")
  static Map<EntityType<?>, ?> jaymostinkering$getDataByType() {
    throw new AssertionError();
  }
}
