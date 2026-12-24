package slimeknights.tconstruct.smeltery.block.entity;

import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.templates.FluidTank;
import com.jaymostinkering.neo.items.IItemHandler;
import net.minecraft.world.level.block.Block;
import slimeknights.tconstruct.common.config.Config;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.fluid.FluidTankAnimated;
import slimeknights.tconstruct.library.fluid.IFluidTankUpdater;
import slimeknights.tconstruct.library.fluid.item.SimpleFluidContent;
import slimeknights.tconstruct.smeltery.network.FluidUpdatePacket;

/**
 * Common logic between various tanks and the melter and alloyer
 */
public interface ITankBlockEntity extends IFluidTankUpdater, FluidUpdatePacket.IFluidPacketReceiver {
  /**
   * Gets the tank in this tile entity
   * @return  Tank
   */
  FluidTankAnimated getTank();

  /**
   * Sets the tag on the stack based on the contained tank
   * @param stack  Stack
   */
  default void setTankTag(ItemStack stack) {
    SimpleFluidContent.set(stack, getTank().getFluid());
  }

  
  /*
   * Comparator
   */

  /**
   * Gets the comparator strength for the tank
   * @return  Tank comparator strength
   */
  default int comparatorStrength() {
    FluidTankAnimated tank = getTank();
    if (tank.isEmpty()) {
      return 0;
    }
    return 1 + 14 * tank.getFluidAmount() / tank.getCapacity();
  }

  /**
   * Gets the last comparator strength for this tank
   * @return  Last comparator strength
   */
  int getLastStrength();

  /**
   * Updates the last comparator strength for this tank
   * @param strength  Last comparator strength
   */
  void setLastStrength(int strength);

  @Override
  default void onTankContentsChanged() {
    int newStrength = this.comparatorStrength();
    BlockEntity te = self();
    Level world = te.getLevel();
    if (newStrength != getLastStrength() && world != null) {
      world.updateNeighborsAt(te.getBlockPos(), te.getBlockState().getBlock());
      setLastStrength(newStrength);
    }
  }

  /*
   * Fluid tank updater
   */

  /** If true, the fluid is rendered as part of the model */
  default boolean isFluidInModel() {
    return Config.CLIENT.tankFluidModel.get();
  }

  @Override
  default void updateFluidTo(FluidStack fluid) {
    // update tank fluid
    FluidTankAnimated tank = getTank();
    int oldAmount = tank.getFluidAmount();
    int newAmount = fluid.getAmount();
    tank.setFluid(fluid);

    // update the tank render offset from the change
    tank.setRenderOffset(tank.getRenderOffset() + newAmount - oldAmount);

    // update the block model
    if (isFluidInModel()) {
      // on the client, redraw the block when the amount changes; the client level passes this to the level renderer
      BlockEntity be = self();
      Level level = be.getLevel();
      if (level != null && level.isClientSide() && oldAmount != newAmount) {
        BlockState state = be.getBlockState();
        level.sendBlockUpdated(be.getBlockPos(), state, state, Block.UPDATE_ALL);
      }
    }
  }


  /*
   * Tile entity methods
   */

  /** @return block entity instance */
  default BlockEntity self() {
    return (BlockEntity) this;
  }


  /* Component copying helpers */

  /**
   * Implementation of {@link BlockEntity#applyImplicitComponents(DataComponentGetter)} using {@link #getTank()}.
   */
  static void applyImplicitComponents(FluidTank tank, DataComponentGetter input) {
    SimpleFluidContent content = input.getOrDefault(TinkerData.TANK.get(), SimpleFluidContent.EMPTY);
    if (!content.isEmpty()) {
      tank.setFluid(content.copy());
    }
  }

  /** Implementation of {@link BlockEntity#collectImplicitComponents(DataComponentMap.Builder)} using {@link #getTank()}. */
  static void collectImplicitComponents(FluidTank tank, DataComponentMap.Builder builder) {
    if (!tank.isEmpty()) {
      builder.set(TinkerData.TANK.get(), SimpleFluidContent.copyOf(tank.getFluid()));
    }
  }


  /*
   * Helpers
   */

  /**
   * Implements logic for {@link net.minecraft.world.level.block.Block#getAnalogOutputSignal(BlockState, Level, BlockPos)}
   * @param world  World instance
   * @param pos    Block position
   * @return  Comparator power
   */
  static int getComparatorInputOverride(LevelAccessor world, BlockPos pos) {
    if (world.getBlockEntity(pos) instanceof ITankBlockEntity te) {
      return te.comparatorStrength();
    }
    return 0;
  }

  /** Helper to implement {@link net.minecraft.world.level.block.Block#getCloneItemStack(LevelReader, BlockPos, BlockState)} */
  static ItemStack getCloneItemStack(ItemStack stack, BlockGetter world, BlockPos pos) {
    if (world.getBlockEntity(pos) instanceof ITankBlockEntity tank) {
      tank.setTankTag(stack);
    }
    return stack;
  }

  /** Represents a tank block entity with an inventory */
  interface ITankInventoryBlockEntity extends ITankBlockEntity {
    /** Gets the associated item handler for this tank with an inventory */
    IItemHandler getItemHandler();
  }
}
