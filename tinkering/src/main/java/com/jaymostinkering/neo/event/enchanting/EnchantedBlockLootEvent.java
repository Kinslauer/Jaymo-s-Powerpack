package com.jaymostinkering.neo.event.enchanting;

import com.jaymostinkering.neo.bus.Event;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Changes the level of an enchantment used by a block's loot table (fortune, silk touch), as NeoForge's EnchantedBlockLootEvent */
public class EnchantedBlockLootEvent extends Event {
  private final ServerLevel world;
  private final BlockPos pos;
  private final BlockState state;
  private final ItemStack tool;
  private final Holder<Enchantment> enchantment;
  @Nullable
  private final Entity entity;
  private int level;

  public EnchantedBlockLootEvent(ServerLevel world, BlockPos pos, BlockState state, ItemStack tool, Holder<Enchantment> enchantment, int level, @Nullable Entity entity) {
    this.world = world;
    this.pos = pos;
    this.state = state;
    this.tool = tool;
    this.enchantment = enchantment;
    this.level = level;
    this.entity = entity;
  }

  public ServerLevel getLevel() {
    return world;
  }

  public BlockPos getPos() {
    return pos;
  }

  public BlockState getState() {
    return state;
  }

  /** The tool breaking the block; empty when the loot table was given something that is not a stack */
  public ItemStack getTool() {
    return tool;
  }

  public Holder<Enchantment> getEnchantment() {
    return enchantment;
  }

  /** The entity breaking the block, if any */
  @Nullable
  public Entity getEntity() {
    return entity;
  }

  public int getEnchantmentLevel() {
    return level;
  }

  public void setEnchantmentLevel(int level) {
    this.level = Math.max(0, level);
  }
}
