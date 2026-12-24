package slimeknights.tconstruct.smeltery.block.entity.component;

import lombok.Getter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import com.jaymostinkering.neo.client.model.data.ModelData;
import com.jaymostinkering.neo.common.util.LazyOptional;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import com.jaymostinkering.neo.fluids.capability.templates.EmptyFluidHandler;
import com.jaymostinkering.neo.capabilities.Capabilities;
import com.jaymostinkering.neo.items.IItemHandler;
import com.jaymostinkering.neo.items.wrapper.EmptyItemHandler;
import slimeknights.mantle.block.entity.IRetexturedBlockEntity;
import slimeknights.mantle.util.RetexturedHelper;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;
import slimeknights.tconstruct.smeltery.block.entity.tank.ISmelteryTankHandler;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Objects;

import static slimeknights.mantle.util.RetexturedHelper.TAG_TEXTURE;

/**
 * Shared logic between drains, ducts and chutes: each offers its master's handler, looked up whenever asked so a
 * master that changes or goes away is never held on to.
 */
public abstract class SmelteryInputOutputBlockEntity<T> extends SmelteryComponentBlockEntity implements IRetexturedBlockEntity {
  /** Handler offered while there is a master that has none */
  protected final T emptyInstance;

  /* Retexturing */
  @Nonnull
  @Getter
  private Block texture = Blocks.AIR;

  protected SmelteryInputOutputBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, T emptyInstance) {
    super(type, pos, state);
    this.emptyInstance = emptyInstance;
  }

  @Override
  protected void setMaster(@Nullable BlockPos master, @Nullable Block block) {
    assert level != null;
    boolean masterChanged = !Objects.equals(getMasterPos(), master);
    super.setMaster(master, block);
    // notify neighbors of the change (state change skips the notify flag)
    if (masterChanged) {
      // anything holding on to the old master's handler through this block lets go of it
      LazyOptional.invalidateAll(this);
      level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
    }
  }

  /**
   * Gets the handler the parent offers through this block
   * @param parent  Parent block entity
   * @return  Handler from the parent, or null if it has none
   */
  @Nullable
  protected abstract T getHandler(BlockEntity parent);

  /** Gets the handler this block offers: its master's, or null when it has no master */
  @Nullable
  public T getHandler() {
    if (level != null && validateMaster()) {
      BlockPos master = getMasterPos();
      if (master != null) {
        BlockEntity parent = level.getBlockEntity(master);
        if (parent != null) {
          T handler = getHandler(parent);
          return handler != null ? handler : emptyInstance;
        }
      }
    }
    return null;
  }


  /* Retexturing */

  /** Model data for the block's model, holding the texture */
  @Nonnull
  public ModelData getModelData() {
    return RetexturedHelper.getModelData(getTexture());
  }

  @Override
  public Object getRenderData() {
    return getModelData();
  }

  @Override
  public String getTextureName() {
    return RetexturedHelper.getTextureName(texture);
  }

  @Override
  public void updateTexture(Block texture) {
    Block oldTexture = this.texture;
    this.texture = texture;
    if (oldTexture != texture) {
      setChangedFast();
      RetexturedHelper.onTextureUpdated(this);
    }
  }


  /* Saving */

  @Override
  protected boolean shouldSyncOnUpdate() {
    return true;
  }

  @Override
  protected void saveSynced(ValueOutput output) {
    super.saveSynced(output);
    if (texture != Blocks.AIR) {
      output.putString(TAG_TEXTURE, getTextureName());
    }
  }

  @Override
  protected void loadAdditional(ValueInput input) {
    super.loadAdditional(input);
    Block newTexture = input.getString(TAG_TEXTURE).map(RetexturedHelper::getBlock).orElse(Blocks.AIR);
    if (newTexture != texture) {
      texture = newTexture;
      RetexturedHelper.onTextureUpdated(this);
    }
  }


  /** Fluid implementation of smeltery IO */
  public static abstract class SmelteryFluidIO extends SmelteryInputOutputBlockEntity<IFluidHandler> {
    protected SmelteryFluidIO(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state, EmptyFluidHandler.INSTANCE);
    }

    /** Wraps the master's tank before it is offered */
    protected IFluidHandler makeWrapper(IFluidHandler tank) {
      return tank;
    }

    @Nullable
    @Override
    protected IFluidHandler getHandler(BlockEntity parent) {
      // fluid capability is not exposed directly in the smeltery
      if (parent instanceof ISmelteryTankHandler tankHandler) {
        return makeWrapper(tankHandler.getTank());
      }
      return null;
    }
  }

  /** Item implementation of smeltery IO */
  public static class ChuteBlockEntity extends SmelteryInputOutputBlockEntity<IItemHandler> {
    public ChuteBlockEntity(BlockPos pos, BlockState state) {
      this(TinkerSmeltery.chute.get(), pos, state);
    }

    protected ChuteBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state, EmptyItemHandler.INSTANCE);
    }

    @Nullable
    @Override
    protected IItemHandler getHandler(BlockEntity parent) {
      return Capabilities.ItemHandler.BLOCK.getCapability(parent.getLevel(), parent.getBlockPos(), parent.getBlockState(), parent, null);
    }
  }
}
