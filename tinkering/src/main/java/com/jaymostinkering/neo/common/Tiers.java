package com.jaymostinkering.neo.common;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/** The vanilla mining tiers, lowest first, each with the vanilla tag of blocks it is too low for */
public enum Tiers implements Tier {
  WOOD(BlockTags.INCORRECT_FOR_WOODEN_TOOL, Tags.Blocks.NEEDS_WOOD_TOOL),
  GOLD(BlockTags.INCORRECT_FOR_GOLD_TOOL, Tags.Blocks.NEEDS_GOLD_TOOL),
  STONE(BlockTags.INCORRECT_FOR_STONE_TOOL, BlockTags.NEEDS_STONE_TOOL),
  COPPER(BlockTags.INCORRECT_FOR_COPPER_TOOL, BlockTags.NEEDS_STONE_TOOL),
  IRON(BlockTags.INCORRECT_FOR_IRON_TOOL, BlockTags.NEEDS_IRON_TOOL),
  DIAMOND(BlockTags.INCORRECT_FOR_DIAMOND_TOOL, BlockTags.NEEDS_DIAMOND_TOOL),
  NETHERITE(BlockTags.INCORRECT_FOR_NETHERITE_TOOL, Tags.Blocks.NEEDS_NETHERITE_TOOL);

  private final TagKey<Block> incorrect;
  private final TagKey<Block> needs;

  Tiers(TagKey<Block> incorrect, TagKey<Block> needs) {
    this.incorrect = incorrect;
    this.needs = needs;
  }

  @Override
  public TagKey<Block> getIncorrectBlocksForDrops() {
    return incorrect;
  }

  /** The tag of blocks that need at least this tier. Copper shares stone's, as vanilla has no tag between them. */
  public TagKey<Block> getTag() {
    return needs;
  }
}
