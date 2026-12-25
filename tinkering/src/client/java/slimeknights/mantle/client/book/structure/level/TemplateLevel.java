// Credit to Immersive Engineering and blusunrize for the original fake world this replaces
// See: https://github.com/BluSunrize/ImmersiveEngineering/blob/1.18/src/main/java/blusunrize/immersiveengineering/common/util/fakeworld/TemplateWorld.java
package slimeknights.mantle.client.book.structure.level;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The blocks of a book structure, read by the block renderer while drawing the structure. Blocks hidden by the
 * predicate (the layer and step-through views) read as air, so their neighbours draw their faces. Everything is fully
 * lit, in plains colours.
 * <p>
 * This used to be a whole fake level; drawing blocks only needs a block and tint getter now.
 */
public class TemplateLevel implements BlockAndTintGetter {
  private final Map<BlockPos, StructureBlockInfo> blocks = new HashMap<>();
  private final Map<BlockPos, BlockEntity> blockEntities = new HashMap<>();
  private final Predicate<BlockPos> shouldShow;
  @Nullable
  private final Holder<Biome> biome;
  private final int height;

  public TemplateLevel(List<StructureBlockInfo> blocks, Predicate<BlockPos> shouldShow) {
    this.shouldShow = shouldShow;
    Minecraft minecraft = Minecraft.getInstance();
    this.biome = minecraft.level == null ? null : minecraft.level.registryAccess().lookupOrThrow(Registries.BIOME).get(Biomes.PLAINS).orElse(null);
    int height = 1;
    for (StructureBlockInfo info : blocks) {
      this.blocks.put(info.pos(), info);
      height = Math.max(height, info.pos().getY() + 1);
      // block entities carry the data some block models draw from, such as the texture of a retextured block
      if (info.nbt() != null && minecraft.level != null) {
        BlockEntity blockEntity = BlockEntity.loadStatic(info.pos(), info.state(), info.nbt(), minecraft.level.registryAccess());
        if (blockEntity != null) {
          this.blockEntities.put(info.pos(), blockEntity);
        }
      }
    }
    this.height = height;
  }

  @Override
  public BlockState getBlockState(BlockPos pos) {
    if (this.shouldShow.test(pos)) {
      StructureBlockInfo info = this.blocks.get(pos);
      if (info != null) {
        return info.state();
      }
    }
    return Blocks.VOID_AIR.defaultBlockState();
  }

  @Override
  public FluidState getFluidState(BlockPos pos) {
    return getBlockState(pos).getFluidState();
  }

  @Nullable
  @Override
  public BlockEntity getBlockEntity(BlockPos pos) {
    return this.shouldShow.test(pos) ? this.blockEntities.get(pos) : null;
  }

  @Override
  public int getHeight() {
    return this.height;
  }

  @Override
  public int getMinY() {
    return 0;
  }


  /* Light and colour */

  @Override
  public LevelLightEngine getLightEngine() {
    return LevelLightEngine.EMPTY;
  }

  @Override
  public int getBrightness(LightLayer layer, BlockPos pos) {
    return 15;
  }

  @Override
  public int getRawBrightness(BlockPos pos, int darkening) {
    return 15;
  }

  @Override
  public CardinalLighting cardinalLighting() {
    return CardinalLighting.DEFAULT;
  }

  @Override
  public int getBlockTint(BlockPos pos, ColorResolver color) {
    return this.biome == null ? -1 : color.getColor(this.biome.value(), pos.getX(), pos.getZ());
  }
}
