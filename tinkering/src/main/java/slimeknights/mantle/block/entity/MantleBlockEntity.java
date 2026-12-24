package slimeknights.mantle.block.entity;

import com.jaymostinkering.neo.common.extensions.IBlockEntityExtension;
import lombok.extern.slf4j.Slf4j;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/** Block entity with additional utilities to make NBT syncing easier. */
@Slf4j
public class MantleBlockEntity extends BlockEntity implements IBlockEntityExtension {

  public MantleBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
    super(type, pos, state);
  }

  /** Checks if the level is not null and its serverside side */
  public boolean isServerSide() {
    return this.level != null && !level.isClientSide();
  }

  /** Checks if the level is not null and its client side */
  public boolean isClient() {
    return this.level != null && level.isClientSide();
  }

  /**
   * Marks the chunk dirty without performing comparator updates (twice!!) or block state checks
   * Used since most of our markDirty calls only adjust TE data
   * @see #setChanged()
   */
  public void setChangedFast() {
    if (level != null) {
      level.blockEntityChanged(worldPosition);
    }
  }
  
  
  /**
   * Redraws the block on the client, so its model reads the block entity's render data again, as NeoForge's
   * requestModelDataUpdate. Does nothing on the server.
   */
  public void requestModelDataUpdate() {
    if (level != null && level.isClientSide()) {
      BlockState state = getBlockState();
      level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_IMMEDIATE);
    }
  }


  /* Syncing */

  /**
   * If true, this TE syncs when {@link net.minecraft.world.level.Level#blockUpdated(BlockPos, Block) is called
   * Syncs data from {@link #saveSynced(ValueOutput)}
   */
  protected boolean shouldSyncOnUpdate() {
    return false;
  }

  @Override
  @Nullable
  public ClientboundBlockEntityDataPacket getUpdatePacket() {
    return shouldSyncOnUpdate() ? ClientboundBlockEntityDataPacket.create(this) : null;
  }

  /**
   * Writes data that is synced to the client in {@link #getUpdateTag(Provider)} and saved in {@link #saveAdditional(ValueOutput)}
   * @param output  Output to write to
   */
  protected void saveSynced(ValueOutput output) {}

  @Override
  public CompoundTag getUpdateTag(Provider registries) {
    try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(problemPath(), log)) {
      TagValueOutput output = TagValueOutput.createWithContext(reporter, registries);
      saveSynced(output);
      return output.buildResult();
    }
  }

  @Override
  protected void saveAdditional(ValueOutput output) {
    super.saveAdditional(output);
    saveSynced(output);
  }
}
