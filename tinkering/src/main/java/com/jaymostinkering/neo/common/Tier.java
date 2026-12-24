package com.jaymostinkering.neo.common;

import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * A mining tier, as 1.21's Tier interface (26.3 turned tool tiers into ToolMaterial records). Tinkers' tools carry a tier
 * as a stat; a block drops for the tier unless it is in the tier's "incorrect for" block tag.
 */
public interface Tier {
  /** Blocks this tier is too low to drop */
  TagKey<Block> getIncorrectBlocksForDrops();
}
