package com.jaymostinkering.neo.common;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A block or entity shears can harvest, as NeoForge's IShearable. Vanilla's shearable mobs use 26.3's own Shearable
 * interface; Tinkers' shears check both.
 */
public interface IShearable {
  default boolean isShearable(@Nullable Player player, ItemStack item, Level level, BlockPos pos) {
    return true;
  }

  /** Shears this, returning what drops */
  default List<ItemStack> onSheared(@Nullable Player player, ItemStack item, Level level, BlockPos pos) {
    return List.of();
  }

  /** Drops one sheared item at the place */
  default void spawnShearedDrop(Level level, BlockPos pos, ItemStack drop) {
    level.addFreshEntity(new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, drop));
  }
}
