package slimeknights.tconstruct.smeltery.block.entity.multiblock;

import net.minecraft.world.level.block.state.BlockState;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.smeltery.block.entity.controller.SmelteryBlockEntity;

public class SmelteryMultiblock extends HeatingStructureMultiblock<SmelteryBlockEntity> {
  public SmelteryMultiblock(SmelteryBlockEntity smeltery) {
    super(smeltery, true, false, false);
  }

  @Override
  protected boolean isValidBlock(BlockState block) {
    return block.is(TinkerTags.Blocks.SMELTERY);
  }

  @Override
  protected boolean isValidFloor(BlockState block) {
    return block.is(TinkerTags.Blocks.SMELTERY_FLOOR);
  }

  @Override
  protected boolean isValidTank(BlockState block) {
    return block.is(TinkerTags.Blocks.SMELTERY_TANKS);
  }

  @Override
  protected boolean isValidWall(BlockState block) {
    return block.is(TinkerTags.Blocks.SMELTERY_WALL);
  }
}
