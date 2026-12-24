package com.jaymostinkering.neo.event.entity;

import com.jaymostinkering.mixin.SpawnPlacementsAccessor;
import com.jaymostinkering.neo.bus.Event;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnPlacementType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;

/**
 * Where mods set or add to where entities may spawn, as NeoForge's RegisterSpawnPlacementsEvent. An entity with no
 * placement yet is registered with vanilla; for one that has one, the predicate is kept here and combined with vanilla's
 * answer by {@code SpawnPlacementsMixin}. The placement type and heightmap of an entity that already has them stay.
 */
public class RegisterSpawnPlacementsEvent extends Event {
  private static final Map<EntityType<?>, List<Extra>> EXTRAS = new IdentityHashMap<>();

  private record Extra(SpawnPlacements.SpawnPredicate<?> predicate, Operation operation) {}

  @SuppressWarnings({"unchecked", "rawtypes"})
  public <T extends Entity> void register(EntityType<T> type, @Nullable SpawnPlacementType placementType, @Nullable Heightmap.Types heightmap, SpawnPlacements.SpawnPredicate<T> predicate, Operation operation) {
    if (!SpawnPlacementsAccessor.jaymostinkering$getDataByType().containsKey(type)) {
      SpawnPlacements.register((EntityType) type, placementType != null ? placementType : SpawnPlacements.getPlacementType(type), heightmap != null ? heightmap : SpawnPlacements.getHeightmapType(type), (SpawnPlacements.SpawnPredicate) predicate);
    } else {
      EXTRAS.computeIfAbsent(type, t -> new ArrayList<>()).add(new Extra(predicate, operation));
    }
  }

  /** Combines vanilla's answer with the predicates added for an entity that already had a placement */
  @SuppressWarnings({"unchecked", "rawtypes"})
  public static boolean combine(boolean vanilla, EntityType<?> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
    List<Extra> extras = EXTRAS.get(type);
    if (extras == null) {
      return vanilla;
    }
    boolean result = vanilla;
    for (Extra extra : extras) {
      boolean test = ((SpawnPlacements.SpawnPredicate) extra.predicate()).test(type, level, reason, pos, random);
      result = switch (extra.operation()) {
        case OR -> result || test;
        case AND -> result && test;
        case REPLACE -> test;
      };
    }
    return result;
  }

  public enum Operation {
    OR, AND, REPLACE
  }
}
