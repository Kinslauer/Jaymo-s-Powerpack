package com.jaymostinkering.neo.common.util;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import javax.annotation.Nullable;

/**
 * Lets code written against NeoForge's tag-based block entity saving run on 26.3's value input and output.
 * The whole tag is written into, or read from, the root of the value map, so saved keys stay where they were.
 */
public final class TagBridge {
  private TagBridge() {}

  /** Codec that spreads a compound's keys over the root of a map */
  private static final MapCodec<CompoundTag> ROOT = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);
  /** Server that is running, for registries when a block entity has no level yet */
  @Nullable
  private static MinecraftServer server;

  /** Starts tracking the running server */
  public static void init() {
    ServerLifecycleEvents.SERVER_STARTING.register(started -> server = started);
    ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> server = null);
  }

  /** Writes every key of the tag into the output */
  public static void write(ValueOutput output, CompoundTag tag) {
    if (!tag.isEmpty()) {
      output.store(ROOT, tag);
    }
  }

  /** Reads the whole input as a tag */
  public static CompoundTag read(ValueInput input) {
    return input.read(ROOT).orElseGet(CompoundTag::new);
  }

  /** The running server, or null if this is a client on someone else's */
  @Nullable
  public static MinecraftServer getServer() {
    return server;
  }

  /** Gets registries for saving, from the level if set, otherwise the running server */
  public static HolderLookup.Provider registries(@Nullable Level level) {
    if (level != null) {
      return level.registryAccess();
    }
    MinecraftServer current = server;
    if (current != null) {
      return current.registryAccess();
    }
    return RegistryAccess.EMPTY;
  }
}
