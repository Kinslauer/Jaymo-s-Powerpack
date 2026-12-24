package slimeknights.tconstruct.world.worldgen.trees.feature;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import slimeknights.tconstruct.world.worldgen.trees.config.SlimeFungusConfig;

/** Huge slime fungus, which grows on a tag of ground blocks rather than one block */
public record SlimeFungusFeature(SlimeFungusConfig config) implements Feature {
  public static final MapCodec<SlimeFungusFeature> CODEC = SlimeFungusConfig.CODEC.xmap(SlimeFungusFeature::new, SlimeFungusFeature::config);

  @Override
  public MapCodec<SlimeFungusFeature> codec() {
    return CODEC;
  }

  @Override
  public boolean place(WorldGenLevel level, ChunkGenerator chunkGenerator, RandomSource random, BlockPos origin) {
    // must be on the right ground; vanilla's fungus then checks the same ground block, height and replacing
    BlockState ground = level.getBlockState(origin.below());
    if (!ground.is(config.groundTag())) {
      return false;
    }
    return config.toVanilla(ground).place(level, chunkGenerator, random, origin);
  }
}
