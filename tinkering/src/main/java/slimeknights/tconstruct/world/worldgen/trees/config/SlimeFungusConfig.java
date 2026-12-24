package slimeknights.tconstruct.world.worldgen.trees.config;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.feature.HugeFungusFeature;
import com.mojang.serialization.MapCodec;

/**
 * Extension of huge fungus config that replaces the ground state with a ground tag
 */
public record SlimeFungusConfig(TagKey<Block> groundTag, BlockState stemState, BlockState hatState, BlockState decorState, BlockPredicate replaceableBlocks, boolean planted) {
  public static final MapCodec<SlimeFungusConfig> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
    TagKey.codec(Registries.BLOCK).fieldOf("valid_base").forGetter(SlimeFungusConfig::groundTag),
    BlockState.CODEC.fieldOf("stem_state").forGetter(SlimeFungusConfig::stemState),
    BlockState.CODEC.fieldOf("hat_state").forGetter(SlimeFungusConfig::hatState),
    BlockState.CODEC.fieldOf("decor_state").forGetter(SlimeFungusConfig::decorState),
    BlockPredicate.CODEC.fieldOf("replaceable_blocks").forGetter(SlimeFungusConfig::replaceableBlocks),
    Codec.BOOL.fieldOf("planted").orElse(false).forGetter(SlimeFungusConfig::planted)
  ).apply(instance, SlimeFungusConfig::new));

  /** Makes vanilla's huge fungus with these blocks, standing on the given ground */
  public HugeFungusFeature toVanilla(BlockState ground) {
    return new HugeFungusFeature(ground, stemState, hatState, decorState, replaceableBlocks, planted);
  }
}
