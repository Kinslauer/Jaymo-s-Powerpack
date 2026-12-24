package com.jaymostinkering.neo.event.level;

import com.jaymostinkering.neo.bus.Event;
import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Posted with the items and experience a broken block drops, before they appear, as NeoForge's BlockDropsEvent */
public class BlockDropsEvent extends Event implements ICancellableEvent {
  private final ServerLevel level;
  private final BlockPos pos;
  private final BlockState state;
  @Nullable
  private final BlockEntity blockEntity;
  private final List<ItemEntity> drops;
  @Nullable
  private final Entity breaker;
  private final ItemStack tool;
  private int experience;

  public BlockDropsEvent(ServerLevel level, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity, List<ItemEntity> drops, @Nullable Entity breaker, ItemStack tool) {
    this.level = level;
    this.pos = pos;
    this.state = state;
    this.blockEntity = blockEntity;
    this.drops = drops;
    this.breaker = breaker;
    this.tool = tool;
  }

  public ServerLevel getLevel() {
    return level;
  }

  public BlockPos getPos() {
    return pos;
  }

  public BlockState getState() {
    return state;
  }

  @Nullable
  public BlockEntity getBlockEntity() {
    return blockEntity;
  }

  public List<ItemEntity> getDrops() {
    return drops;
  }

  @Nullable
  public Entity getBreaker() {
    return breaker;
  }

  public ItemStack getTool() {
    return tool;
  }

  public int getDroppedExperience() {
    return experience;
  }

  public void setDroppedExperience(int experience) {
    this.experience = Math.max(0, experience);
  }
}
