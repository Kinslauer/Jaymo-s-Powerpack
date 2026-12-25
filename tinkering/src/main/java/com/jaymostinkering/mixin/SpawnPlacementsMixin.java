package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.event.entity.RegisterSpawnPlacementsEvent;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Adds the spawn predicates registered through {@link RegisterSpawnPlacementsEvent} to vanilla's spawn rules */
@Mixin(SpawnPlacements.class)
public abstract class SpawnPlacementsMixin {
  @ModifyReturnValue(method = "checkSpawnRules", at = @At("RETURN"))
  private static <T extends Entity> boolean jaymostinkering$addedPredicates(boolean original, EntityType<T> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
    // peaceful keeps out what it always keeps out
    if (!type.isAllowedInPeaceful() && level.getDifficulty() == Difficulty.PEACEFUL) {
      return original;
    }
    return RegisterSpawnPlacementsEvent.combine(original, type, level, reason, pos, random);
  }
}
