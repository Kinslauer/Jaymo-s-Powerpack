package slimeknights.tconstruct.shared.block;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import slimeknights.mantle.block.IMultipartConnectedBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import net.minecraft.world.level.block.state.BlockBehaviour.Properties;

public class ClearGlassPaneBlock extends BetterPaneBlock implements IMultipartConnectedBlock {
  public ClearGlassPaneBlock(Properties builder) {
    super(builder);
    this.registerDefaultState(IMultipartConnectedBlock.defaultConnections(this.defaultBlockState()));
  }

  @Override
  protected void createBlockStateDefinition(Builder<Block, BlockState> builder) {
    super.createBlockStateDefinition(builder);
    IMultipartConnectedBlock.fillStateContainer(builder);
  }

  @Override
  protected BlockState updateShape(BlockState stateIn, LevelReader world, ScheduledTickAccess ticks, BlockPos currentPos, Direction facing, BlockPos facingPos, BlockState facingState, RandomSource random) {
    BlockState state = super.updateShape(stateIn, world, ticks, currentPos, facing, facingPos, facingState, random);
    return getConnectionUpdate(state, facing, facingState);
  }

  /** Connects to the same pane, when both are only a center post or neither are; the same rule as the client's "pane" connection */
  @Override
  public boolean connects(BlockState state, BlockState neighbor) {
    return state.getBlock() == neighbor.getBlock() && hasSide(state) == hasSide(neighbor);
  }

  /** Checks if a pane state reaches out to any side */
  private static boolean hasSide(BlockState state) {
    return isSet(state, PipeBlock.NORTH) || isSet(state, PipeBlock.EAST) || isSet(state, PipeBlock.SOUTH) || isSet(state, PipeBlock.WEST);
  }

  private static boolean isSet(BlockState state, BooleanProperty prop) {
    return state.hasProperty(prop) && state.getValue(prop);
  }
}
