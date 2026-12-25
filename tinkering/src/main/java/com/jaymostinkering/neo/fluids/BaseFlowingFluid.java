package com.jaymostinkering.neo.fluids;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * A plain flowing fluid built from settings, as NeoForge's BaseFlowingFluid: a source and a flowing half, a bucket, a
 * block and a {@link FluidType}.
 */
public abstract class BaseFlowingFluid extends FlowingFluid implements FluidType.Holder {
  private final Supplier<? extends FluidType> fluidType;
  private final Supplier<? extends Fluid> flowing;
  private final Supplier<? extends Fluid> still;
  private final @Nullable Supplier<? extends Item> bucket;
  private final @Nullable Supplier<? extends LiquidBlock> block;
  private final int slopeFindDistance;
  private final int levelDecreasePerBlock;
  private final float explosionResistance;
  private final int tickRate;

  protected BaseFlowingFluid(Properties properties) {
    this.fluidType = properties.fluidType;
    this.still = properties.still;
    this.flowing = properties.flowing;
    this.bucket = properties.bucket;
    this.block = properties.block;
    this.slopeFindDistance = properties.slopeFindDistance;
    this.levelDecreasePerBlock = properties.levelDecreasePerBlock;
    this.explosionResistance = properties.explosionResistance;
    this.tickRate = properties.tickRate;
  }

  @Override
  public FluidType getFluidType() {
    return fluidType.get();
  }

  @Override
  public Fluid getFlowing() {
    return flowing.get();
  }

  @Override
  public Fluid getSource() {
    return still.get();
  }

  @Override
  protected boolean canConvertToSource(ServerLevel level) {
    return getFluidType().canConvertToSource();
  }

  @Override
  protected void beforeDestroyingBlock(LevelAccessor level, BlockPos pos, BlockState state) {
    BlockEntity blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
    Block.dropResources(state, level, pos, blockEntity);
  }

  @Override
  protected int getSlopeFindDistance(LevelReader level) {
    return slopeFindDistance;
  }

  @Override
  protected int getDropOff(LevelReader level) {
    return levelDecreasePerBlock;
  }

  @Override
  public Item getBucket() {
    return bucket != null ? bucket.get() : Items.AIR;
  }

  @Override
  protected boolean canBeReplacedWith(FluidState state, BlockGetter level, BlockPos pos, Fluid fluid, Direction direction) {
    return direction == Direction.DOWN && !isSame(fluid);
  }

  @Override
  public int getTickDelay(LevelReader level) {
    return tickRate;
  }

  @Override
  protected float getExplosionResistance() {
    return explosionResistance;
  }

  @Override
  protected BlockState createLegacyBlock(FluidState state) {
    if (block != null) {
      return block.get().defaultBlockState().setValue(LiquidBlock.LEVEL, getLegacyLevel(state));
    }
    return Blocks.AIR.defaultBlockState();
  }

  @Override
  public boolean isSame(Fluid fluid) {
    return fluid == still.get() || fluid == flowing.get();
  }

  /** The flowing half */
  public static class Flowing extends BaseFlowingFluid {
    public Flowing(Properties properties) {
      super(properties);
      registerDefaultState(getStateDefinition().any().setValue(LEVEL, 7));
    }

    @Override
    protected void createFluidStateDefinition(StateDefinition.Builder<Fluid, FluidState> builder) {
      super.createFluidStateDefinition(builder);
      builder.add(LEVEL);
    }

    @Override
    public int getAmount(FluidState state) {
      return state.getValue(LEVEL);
    }

    @Override
    public boolean isSource(FluidState state) {
      return false;
    }
  }

  /** The source half */
  public static class Source extends BaseFlowingFluid {
    public Source(Properties properties) {
      super(properties);
    }

    @Override
    public int getAmount(FluidState state) {
      return 8;
    }

    @Override
    public boolean isSource(FluidState state) {
      return true;
    }
  }

  /** Settings for a flowing fluid */
  public static class Properties {
    private final Supplier<? extends FluidType> fluidType;
    private final Supplier<? extends Fluid> still;
    private final Supplier<? extends Fluid> flowing;
    private @Nullable Supplier<? extends Item> bucket;
    private @Nullable Supplier<? extends LiquidBlock> block;
    private int slopeFindDistance = 4;
    private int levelDecreasePerBlock = 1;
    private float explosionResistance = 1;
    private int tickRate = 5;

    public Properties(Supplier<? extends FluidType> fluidType, Supplier<? extends Fluid> still, Supplier<? extends Fluid> flowing) {
      this.fluidType = fluidType;
      this.still = still;
      this.flowing = flowing;
    }

    public Properties bucket(Supplier<? extends Item> bucket) { this.bucket = bucket; return this; }
    public Properties block(Supplier<? extends LiquidBlock> block) { this.block = block; return this; }
    public Properties slopeFindDistance(int value) { this.slopeFindDistance = value; return this; }
    public Properties levelDecreasePerBlock(int value) { this.levelDecreasePerBlock = value; return this; }
    public Properties explosionResistance(float value) { this.explosionResistance = value; return this; }
    public Properties tickRate(int value) { this.tickRate = value; return this; }
  }
}
