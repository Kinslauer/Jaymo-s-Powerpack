package slimeknights.mantle.block.entity;

import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentMap.Builder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.component.DataComponentGetter;
import slimeknights.mantle.block.RetexturedBlock;
import slimeknights.mantle.registration.MantleData;
import slimeknights.mantle.util.RetexturedHelper;

/**
 * Standard interface that should be used by retexturable block entities.
 * NeoForge's per block entity data does not exist on Fabric, so implementations store the texture themselves.
 * <p>
 * Use alongside {@link RetexturedBlock} and {@link RetexturedHelper}. See {@link DefaultRetexturedBlockEntity} for implementation.
 */
public interface IRetexturedBlockEntity {
  /**
   * Gets the current texture block name.
   * @return Texture block name
   */
  String getTextureName();

  /**
   * Gets the current texture block
   * @return Texture block
   */
  default Block getTexture() {
    return RetexturedHelper.getBlock(getTextureName());
  }

  /**
   * Updates the texture to the given block, calling {@link RetexturedHelper#onTextureUpdated(BlockEntity)} if it changed.
   * @param texture Texture block
   */
  void updateTexture(Block texture);


  /* Component copying helpers */

  /**
   * Implementation of {@link BlockEntity#applyImplicitComponents(DataComponentGetter)} using {@link #updateTexture(Block)}.
   * For some implementations it may be easier to manually implement that method and bypass the block updates.
   */
  static void applyImplicitComponents(IRetexturedBlockEntity blockEntity, DataComponentGetter input) {
    blockEntity.updateTexture(input.getOrDefault(MantleData.BLOCK_TEXTURE.get(), Blocks.AIR));
  }

  /** Implementation of {@link BlockEntity#collectImplicitComponents(Builder)} using {@link #getTexture()}. */
  static void collectImplicitComponents(IRetexturedBlockEntity blockEntity, DataComponentMap.Builder builder) {
    Block texture = blockEntity.getTexture();
    if (texture != Blocks.AIR) {
      builder.set(MantleData.BLOCK_TEXTURE.get(), texture);
    }
  }
}
