package com.jaymostinkering.dangers;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.smeltery.block.entity.multiblock.MultiblockStructureData;

import java.util.HashMap;
import java.util.Map;

/**
 * The walls of a working smeltery or foundry burn whoever leans on them or stands on them. Anything between, such as
 * planks or a slab, keeps a player off the wall. Working structures report themselves, so nothing scans for them, and
 * only the blocks a player's box touches are looked at.
 */
public final class HotWalls {
  /** How often each player is checked, in ticks */
  public static final int CHECK_TICKS = 20;
  /** How near counts as touching, in blocks */
  public static final double TOUCH = 0.05;
  /** Damage from each check */
  public static final float BURN = 1;
  /** How long walls stay hot after the structure last said it's working, in ticks: a little over its own check */
  private static final int HOT_TIME = 60;

  /** Lets others spare a player from hot walls, such as gloves made for it: true from any listener spares them */
  public static final Event<Spared> SPARED = EventFactory.createArrayBacked(Spared.class, listeners -> player -> {
    for (Spared listener : listeners) {
      if (listener.isSpared(player)) {
        return true;
      }
    }
    return false;
  });

  /** Listener for {@link #SPARED} */
  @FunctionalInterface
  public interface Spared {
    boolean isSpared(ServerPlayer player);
  }

  /** A working structure, hot until the given game time */
  private record Hot(MultiblockStructureData structure, long until) {}

  /** Working structures by their controller */
  private static final Map<ResourceKey<Level>, Map<BlockPos,Hot>> HOT = new HashMap<>();

  private HotWalls() {}

  /** Registers the player check */
  static void init() {
    ServerTickEvents.END_SERVER_TICK.register(server -> {
      if (!HOT.isEmpty()) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
          if ((server.getTickCount() + player.getId()) % CHECK_TICKS == 0) {
            touch(player);
          }
        }
      }
    });
    ServerLifecycleEvents.SERVER_STOPPED.register(server -> HOT.clear());
  }

  /** Called by a structure every second it works */
  static void working(ServerLevel level, BlockPos controller, MultiblockStructureData structure) {
    HOT.computeIfAbsent(level.dimension(), key -> new HashMap<>()).put(controller.immutable(), new Hot(structure, level.getGameTime() + HOT_TIME));
  }

  /** Called by a structure that stopped working */
  static void cooled(ServerLevel level, BlockPos controller) {
    Map<BlockPos,Hot> hot = HOT.get(level.dimension());
    if (hot != null && hot.remove(controller) != null && hot.isEmpty()) {
      HOT.remove(level.dimension());
    }
  }

  /**
   * Burns a player who touches a hot wall
   * @return  True if they were burnt
   */
  public static boolean touch(ServerPlayer player) {
    ServerLevel level = player.level();
    Map<BlockPos,Hot> hot = HOT.get(level.dimension());
    if (hot == null || player.isSpectator() || player.fireImmune() || SPARED.invoker().isSpared(player)) {
      return false;
    }
    long now = level.getGameTime();
    hot.values().removeIf(structure -> structure.until < now);
    if (hot.isEmpty()) {
      HOT.remove(level.dimension());
      return false;
    }
    AABB touch = player.getBoundingBox().inflate(TOUCH);
    for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(touch.minX), Mth.floor(touch.minY), Mth.floor(touch.minZ),
                                               Mth.floor(touch.maxX), Mth.floor(touch.maxY), Mth.floor(touch.maxZ))) {
      if (isHot(level, pos, hot)) {
        if (!player.hurtServer(level, level.damageSources().inFire(), BURN)) {
          return false;
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.3f, 1.8f);
        level.sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + 0.4, player.getZ(), 4, 0.25, 0.3, 0.25, 0.01);
        return true;
      }
    }
    return false;
  }

  /** Checks if the block is part of a working structure */
  private static boolean isHot(ServerLevel level, BlockPos pos, Map<BlockPos,Hot> hot) {
    for (Hot working : hot.values()) {
      if (working.structure.contains(pos)) {
        BlockState state = level.getBlockState(pos);
        return state.is(TinkerTags.Blocks.SMELTERY) || state.is(TinkerTags.Blocks.FOUNDRY);
      }
    }
    return false;
  }
}
