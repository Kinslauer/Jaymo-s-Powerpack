package slimeknights.tconstruct.smeltery.block.entity;

import com.jaymostinkering.neo.common.extensions.IBlockEntityExtension;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import com.jaymostinkering.neo.capabilities.BlockCapabilityCache;
import com.jaymostinkering.neo.capabilities.Capabilities;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import com.jaymostinkering.neo.fluids.capability.templates.EmptyFluidHandler;
import org.jetbrains.annotations.Nullable;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;

/** This class exists simply to allow us to have a block entity renderer for obsidian gauges. Though it is useful as a cache for the capability to render. */
public class GaugeBlockEntity extends BlockEntity implements IBlockEntityExtension {
  /** Fluid handler of the neighboring block */
  private BlockCapabilityCache<IFluidHandler, @Nullable Direction> neighbor;
  public GaugeBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
    super(type, pos, state);
  }

  public GaugeBlockEntity(BlockPos pos, BlockState state) {
    this(TinkerSmeltery.gauge.get(), pos, state);
  }

  @Override
  public void onLoad() {
    IBlockEntityExtension.super.onLoad();
    if (level instanceof ServerLevel server) {
      Direction side = getBlockState().getValue(BlockStateProperties.FACING);
      this.neighbor = BlockCapabilityCache.create(Capabilities.FluidHandler.BLOCK, server, worldPosition.relative(side.getOpposite()), side);
    }
  }

  /** Gets the neighbor fluid handler. Used mainly for rendering client side */
  public IFluidHandler getTank() {
    // must have a handler and it resolve to something
    if (neighbor != null) {
      IFluidHandler handler = neighbor.getCapability();
      if (handler != null) {
        return handler;
      }
    }
    return EmptyFluidHandler.INSTANCE;
  }
}
