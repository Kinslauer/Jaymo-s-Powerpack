package slimeknights.tconstruct.tables.block.entity.table;

import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import com.jaymostinkering.neo.common.util.TagBridge;
import net.minecraft.core.component.DataComponentGetter;
import lombok.Getter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import com.jaymostinkering.neo.client.model.data.ModelData;
import slimeknights.mantle.block.entity.IRetexturedBlockEntity;
import slimeknights.mantle.util.RetexturedHelper;
import slimeknights.tconstruct.shared.block.entity.TableBlockEntity;

import javax.annotation.Nonnull;

public abstract class RetexturedTableBlockEntity extends TableBlockEntity implements IRetexturedBlockEntity {
  private static final String TAG_TEXTURE = "texture";

  @Nonnull @Getter
  protected Block texture = Blocks.AIR;
  public RetexturedTableBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Component name, int size) {
    super(type, pos, state, name, size);
  }

  /** @deprecated moved to block entity renderer */
  @Deprecated(forRemoval = true)
  public AABB getRenderBoundingBox() {
    return AABB.encapsulatingFullBlocks(worldPosition, worldPosition.above());
  }


  /* Textures */

  @Nonnull
  public ModelData getModelData() {
    return RetexturedHelper.getModelData(texture);
  }

  @Override
  public Object getRenderData() {
    return getModelData();
  }

  @Override
  public String getTextureName() {
    return RetexturedHelper.getTextureName(texture);
  }

  private void textureUpdated() {
    // update the texture in BE data
    if (level != null && level.isClientSide()) {
      Block normalizedTexture = texture == Blocks.AIR ? null : texture;
      ModelData data = getModelData();
      if (data.get(RetexturedHelper.BLOCK_PROPERTY) != normalizedTexture) {
        requestModelDataUpdate();
        BlockState state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, 0);
      }
    }
  }

  @Override
  public void updateTexture(Block texture) {
    Block oldTexture = this.texture;
    this.texture = texture;
    if (oldTexture != texture) {
      setChangedFast();
      textureUpdated();
    }
  }

  @Override
  protected void collectImplicitComponents(DataComponentMap.Builder components) {
    super.collectImplicitComponents(components);
    IRetexturedBlockEntity.collectImplicitComponents(this, components);
  }

  @Override
  protected void applyImplicitComponents(DataComponentGetter components) {
    super.applyImplicitComponents(components);
    IRetexturedBlockEntity.applyImplicitComponents(this, components);
  }

  @Override
  public void saveSynced(ValueOutput output) {
    super.saveSynced(output);
    CompoundTag tags = new CompoundTag();
    if (texture != Blocks.AIR) {
      tags.putString(TAG_TEXTURE, getTextureName());
    }
    TagBridge.write(output, tags);
  }

  @Override
  public void loadAdditional(ValueInput input) {
    super.loadAdditional(input);
    CompoundTag tags = TagBridge.read(input);
    if (tags.contains(TAG_TEXTURE)) {
      texture = RetexturedHelper.getBlock(tags.getStringOr(TAG_TEXTURE, ""));
      textureUpdated();
    }
  }
}
