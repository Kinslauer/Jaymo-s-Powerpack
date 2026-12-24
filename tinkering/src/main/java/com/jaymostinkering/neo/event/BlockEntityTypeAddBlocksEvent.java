package com.jaymostinkering.neo.event;

import com.jaymostinkering.neo.bus.Event;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** Where mods add blocks to another mod's or vanilla's block entity type, as NeoForge's BlockEntityTypeAddBlocksEvent */
public class BlockEntityTypeAddBlocksEvent extends Event {
  public void modify(BlockEntityType<?> type, Block... blocks) {
    for (Block block : blocks) {
      type.addValidBlock(block);
    }
  }
}
