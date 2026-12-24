package com.jaymostinkering.neo.common.util;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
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

  /** Saves an item stack into the given compound, keeping the keys already in it. An empty stack adds nothing. */
  public static CompoundTag saveStack(HolderLookup.Provider registries, ItemStack stack, CompoundTag prefix) {
    return (CompoundTag) ItemStack.OPTIONAL_CODEC.encode(stack, registries.createSerializationContext(NbtOps.INSTANCE), prefix).getOrThrow();
  }

  /** Saves an item stack to a new compound, which is empty for an empty stack */
  public static CompoundTag saveStack(HolderLookup.Provider registries, ItemStack stack) {
    return saveStack(registries, stack, new CompoundTag());
  }

  /** Reads an item stack from a compound, giving the empty stack for an empty or unreadable one */
  public static ItemStack parseStack(HolderLookup.Provider registries, CompoundTag tag) {
    return tag.isEmpty() ? ItemStack.EMPTY : ItemStack.OPTIONAL_CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag).result().orElse(ItemStack.EMPTY);
  }

  /** Writes a block position as a tag */
  public static Tag writeBlockPos(BlockPos pos) {
    return BlockPos.CODEC.encodeStart(NbtOps.INSTANCE, pos).getOrThrow();
  }

  /** Reads a block position from a tag written by {@link #writeBlockPos(BlockPos)}, giving the origin for a missing or unreadable tag */
  public static BlockPos readBlockPos(@Nullable Tag tag) {
    return tag == null ? BlockPos.ZERO : BlockPos.CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(BlockPos.ZERO);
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
