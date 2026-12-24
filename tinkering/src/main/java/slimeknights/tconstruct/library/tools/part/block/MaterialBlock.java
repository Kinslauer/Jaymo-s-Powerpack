package slimeknights.tconstruct.library.tools.part.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType.BlockEntitySupplier;
import net.minecraft.world.level.block.state.BlockState;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;

import javax.annotation.Nullable;

/** Block for {@link MaterialBlockItem} or {@link ToolPartBlockItem}. Uses {@link MaterialBlockEntity} */
public class MaterialBlock extends Block implements EntityBlock {
  /** Block entity constructor. Used since addons cannot add new blocks to our block entity. */
  private final BlockEntitySupplier<? extends MaterialBlockEntity> blockEntity;
  public MaterialBlock(Properties pProperties, BlockEntitySupplier<? extends MaterialBlockEntity> blockEntity) {
    super(pProperties);
    this.blockEntity = blockEntity;
  }

  @Nullable
  @Override
  public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
    return blockEntity.create(pos, state);
  }

  @Override
  protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
    ItemStack stack = new ItemStack(state.getBlock());
    if (level.getBlockEntity(pos) instanceof MaterialBlockEntity be) {
      stack = IMaterialItem.withMaterial(stack, be.getMaterial());
    }
    return stack;
  }
}
