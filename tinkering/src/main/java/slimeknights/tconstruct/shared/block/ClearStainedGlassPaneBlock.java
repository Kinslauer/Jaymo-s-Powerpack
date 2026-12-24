package slimeknights.tconstruct.shared.block;

import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BeaconBeamBlock;
import com.jaymostinkering.neo.common.extensions.IBlockExtension;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import slimeknights.tconstruct.shared.block.ClearStainedGlassBlock.GlassColor;

import javax.annotation.Nullable;

public class ClearStainedGlassPaneBlock extends ClearGlassPaneBlock implements IBlockExtension, BeaconBeamBlock {
  private final GlassColor glassColor;
  public ClearStainedGlassPaneBlock(Properties builder, GlassColor glassColor) {
    super(builder);
    this.glassColor = glassColor;
  }

  @Override
  public DyeColor getColor() {
    return this.glassColor.getDye();
  }

  @Nullable
  @Override
  public Integer getBeaconColorMultiplier(BlockState state, LevelReader world, BlockPos pos, BlockPos beaconPos) {
    return this.glassColor.getColor();
  }
}
