package slimeknights.tconstruct.tables.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType.BlockEntitySupplier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.jaymostinkering.neo.items.IItemHandler;
import com.jaymostinkering.neo.items.ItemHandlerHelper;
import slimeknights.tconstruct.tables.block.entity.chest.AbstractChestBlockEntity;
import slimeknights.tconstruct.tables.block.entity.inventory.IChestItemHandler;

import javax.annotation.Nullable;

/**
 * Shared block logic for all chest types
 */
public class ChestBlock extends TabbedTableBlock {
  private static final VoxelShape SHAPE = Shapes.or(
    Block.box( 0.0D, 15.0D,  0.0D, 16.0D, 16.0D, 16.0D), //top
    Block.box( 1.0D,  3.0D,  1.0D, 15.0D, 16.0D, 15.0D), //middle
    Block.box( 0.5D,  0.0D,  0.5D,  2.5D, 15.0D,  2.5D), //leg
    Block.box(13.5D,  0.0D,  0.5D, 15.5D, 15.0D,  2.5D), //leg
    Block.box(13.5D,  0.0D, 13.5D, 15.5D, 15.0D, 15.5D), //leg
    Block.box( 0.5D,  0.0D, 13.5D,  2.5D, 15.0D, 15.5D)  //leg
  );

  private final BlockEntitySupplier<? extends BlockEntity> blockEntity;

  public ChestBlock(Properties builder, BlockEntitySupplier<? extends BlockEntity> blockEntity) {
    super(builder);
    this.blockEntity = blockEntity;
  }

  @Nullable
  @Override
  public BlockEntity newBlockEntity(BlockPos pPos, BlockState pState) {
    return blockEntity.create(pPos, pState);
  }

  @Override
  public VoxelShape getShape(BlockState state, BlockGetter worldIn, BlockPos pos, CollisionContext context) {
    return SHAPE;
  }

  @Override
  protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
    // don't insert offhand, that gets a little weird
    if (hand == InteractionHand.MAIN_HAND) {
      if (level.getBlockEntity(pos) instanceof AbstractChestBlockEntity chest && chest.canInsert(player, stack)) {
        ItemStack rest = ItemHandlerHelper.insertItem(chest.getItemHandler(), stack, false);
        if (rest.isEmpty() || rest.getCount() < stack.getCount()) {
          player.setItemInHand(hand, rest);
          return InteractionResult.SUCCESS;
        }
      }
    }
    return InteractionResult.TRY_WITH_EMPTY_HAND;
  }

  @Override
  protected void dropInventoryItems(BlockState state, Level worldIn, BlockPos pos, IItemHandler inventory) {
    // only drop if the block doesn't keep inventory
    if (!(inventory instanceof IChestItemHandler chest) || !chest.keepsInventory()) {
      dropInventoryItems(worldIn, pos, inventory);
    }
  }
}
