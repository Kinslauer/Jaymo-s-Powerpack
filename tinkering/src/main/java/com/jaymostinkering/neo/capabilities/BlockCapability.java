package com.jaymostinkering.neo.capabilities;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * Something a block can offer from one side, as NeoForge's BlockCapability: providers are registered per block entity
 * type or per block, and {@link #fallbacks} let a capability read another system (such as Fabric's transfer API).
 * @param <T> what is offered
 * @param <C> the side or other context asked with
 */
public final class BlockCapability<T, C> {
  private final String name;
  private final Map<BlockEntityType<?>, BiFunction<BlockEntity, C, @Nullable T>> byType = new IdentityHashMap<>();
  private final Map<Block, IBlockCapabilityProvider<T, C>> byBlock = new IdentityHashMap<>();
  private final List<IBlockCapabilityProvider<T, C>> fallbacks = new ArrayList<>();

  public BlockCapability(String name) {
    this.name = name;
  }

  /** Looks the capability up at the given place, or null if nothing offers it */
  @Nullable
  public T getCapability(Level level, BlockPos pos, @Nullable C context) {
    return getCapability(level, pos, null, null, context);
  }

  /** Looks the capability up when the state and block entity are already known */
  @Nullable
  public T getCapability(Level level, BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity blockEntity, @Nullable C context) {
    return find(level, pos, state, blockEntity, context, true);
  }

  /** Looks only at providers registered here, not the fallbacks */
  @Nullable
  public T getRegisteredCapability(Level level, BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity blockEntity, @Nullable C context) {
    return find(level, pos, state, blockEntity, context, false);
  }

  @Nullable
  private T find(Level level, BlockPos pos, @Nullable BlockState state, @Nullable BlockEntity blockEntity, @Nullable C context, boolean withFallbacks) {
    if (state == null) {
      state = level.getBlockState(pos);
    }
    if (blockEntity == null && state.hasBlockEntity()) {
      blockEntity = level.getBlockEntity(pos);
    }
    IBlockCapabilityProvider<T, C> blockProvider = byBlock.get(state.getBlock());
    if (blockProvider != null) {
      T found = blockProvider.getCapability(level, pos, state, blockEntity, context);
      if (found != null) {
        return found;
      }
    }
    if (blockEntity != null && !blockEntity.isRemoved()) {
      BiFunction<BlockEntity, C, @Nullable T> typeProvider = byType.get(blockEntity.getType());
      if (typeProvider != null) {
        T found = typeProvider.apply(blockEntity, context);
        if (found != null) {
          return found;
        }
      }
    }
    if (!withFallbacks) {
      return null;
    }
    for (IBlockCapabilityProvider<T, C> fallback : fallbacks) {
      T found = fallback.getCapability(level, pos, state, blockEntity, context);
      if (found != null) {
        return found;
      }
    }
    return null;
  }

  @SuppressWarnings("unchecked")
  <BE extends BlockEntity> void registerBlockEntity(BlockEntityType<BE> type, BiFunction<? super BE, C, @Nullable T> provider) {
    byType.put(type, (be, context) -> provider.apply((BE) be, context));
  }

  void registerBlock(IBlockCapabilityProvider<T, C> provider, Block... blocks) {
    for (Block block : blocks) {
      byBlock.put(block, provider);
    }
  }

  /** Adds a lookup asked when no registered provider answers */
  public void addFallback(IBlockCapabilityProvider<T, C> provider) {
    fallbacks.add(provider);
  }

  /** Whether a provider was registered for this block entity type */
  public boolean isRegistered(BlockEntityType<?> type) {
    return byType.containsKey(type);
  }

  /** Whether a provider was registered for this block */
  public boolean isRegistered(Block block) {
    return byBlock.containsKey(block);
  }

  @Override
  public String toString() {
    return "BlockCapability[" + name + "]";
  }
}
