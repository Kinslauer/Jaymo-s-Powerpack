package slimeknights.tconstruct.smeltery.block.controller;

import com.jaymostinkering.neo.common.extensions.IBlockExtension;
import com.jaymostinkering.neo.common.extensions.IBlockTooltip;
import java.util.function.Consumer;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item.TooltipContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import slimeknights.mantle.block.RetexturedBlock;
import slimeknights.mantle.network.PacketHelper;
import slimeknights.mantle.util.RetexturedHelper;
import slimeknights.tconstruct.smeltery.block.entity.controller.HeatingStructureBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.multiblock.MultiblockResult;
import slimeknights.tconstruct.smeltery.network.StructureErrorPositionPacket;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Multiblock that displays the error from the tile entity on right click
 */
public abstract class HeatingControllerBlock extends ControllerBlock implements IBlockExtension, IBlockTooltip {
  protected HeatingControllerBlock(Properties builder) {
    super(builder);
  }

  @Override
  protected InteractionResult openGui(BlockState state, Level world, BlockPos pos, Player player) {
    InteractionResult interaction = super.openGui(state, world, pos, player);

    // only need to update if holding the proper items
    if (!world.isClientSide() && world.getBlockEntity(pos) instanceof HeatingStructureBlockEntity te) {
      MultiblockResult result = te.getStructureResult();
      if (!result.isSuccess() && te.showDebugBlockBorder(player)) {
        PacketHelper.sendToPlayer(player, new StructureErrorPositionPacket(pos, result.getPos()));
      }
    }
    return interaction;
  }

  @Override
  protected boolean displayStatus(BlockState state, Level world, BlockPos pos, Player player) {
    if (!world.isClientSide() && world.getBlockEntity(pos) instanceof HeatingStructureBlockEntity te) {
      MultiblockResult result = te.getStructureResult();
      if (!result.isSuccess()) {
        player.sendOverlayMessage(result.getMessage());
        PacketHelper.sendToPlayer(player, new StructureErrorPositionPacket(pos, result.getPos()));
      }
    }
    return true;
  }

  @Override
  public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
    RetexturedHelper.addTooltip(stack, tooltip, flag);
  }

  @Override
  public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
    super.setPlacedBy(world, pos, state, placer, stack);
    if (world.getBlockEntity(pos) instanceof HeatingStructureBlockEntity te) {
      // check structure
      te.updateStructure();
    }
  }

  @Override
  public void onRemove(BlockState state, Level worldIn, BlockPos pos, BlockState newState, boolean isMoving) {
    if (!newState.is(this) && worldIn.getBlockEntity(pos) instanceof HeatingStructureBlockEntity te) {
      te.invalidateStructure();
    }
  }

  @Override
  protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
    return RetexturedBlock.getPickBlock(level, pos, state);
  }


  /* No rotation if in a structure  */

  @Override
  protected BlockState rotate(BlockState state, Rotation rotation) {
    if (state.getValue(IN_STRUCTURE)) {
      return state;
    }
    return super.rotate(state, rotation);
  }

  @Override
  protected BlockState mirror(BlockState state, Mirror mirror) {
    if (state.getValue(IN_STRUCTURE)) {
      return state;
    }
    return super.mirror(state, mirror);
  }
}
