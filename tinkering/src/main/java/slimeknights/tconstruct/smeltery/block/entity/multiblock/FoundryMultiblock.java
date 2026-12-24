package slimeknights.tconstruct.smeltery.block.entity.multiblock;

import net.minecraft.world.level.block.state.BlockState;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.smeltery.block.entity.controller.FoundryBlockEntity;

public class FoundryMultiblock extends HeatingStructureMultiblock<FoundryBlockEntity> {
  public FoundryMultiblock(FoundryBlockEntity foundry) {
    super(foundry, true, true, false);
  }

  @Override
  protected boolean isValidBlock(BlockState block) {
    return block.is(TinkerTags.Blocks.FOUNDRY);
  }

  @Override
  protected boolean isValidFloor(BlockState block) {
    return block.is(TinkerTags.Blocks.FOUNDRY_FLOOR);
  }

  @Override
  protected boolean isValidTank(BlockState block) {
    return block.is(TinkerTags.Blocks.FOUNDRY_TANKS);
  }

  @Override
  protected boolean isValidWall(BlockState block) {
    return block.is(TinkerTags.Blocks.FOUNDRY_WALL);
  }
}
