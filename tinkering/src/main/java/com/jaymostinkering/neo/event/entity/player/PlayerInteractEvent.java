package com.jaymostinkering.neo.event.entity.player;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/** A player using a hand on something, as NeoForge's PlayerInteractEvent */
public abstract class PlayerInteractEvent extends PlayerEvent {
  private final InteractionHand hand;
  private final BlockPos pos;
  @Nullable
  private final Direction face;
  private InteractionResult cancellationResult = InteractionResult.PASS;

  protected PlayerInteractEvent(Player player, InteractionHand hand, BlockPos pos, @Nullable Direction face) {
    super(player);
    this.hand = hand;
    this.pos = pos;
    this.face = face;
  }

  public InteractionHand getHand() {
    return hand;
  }

  public ItemStack getItemStack() {
    return getEntity().getItemInHand(hand);
  }

  public BlockPos getPos() {
    return pos;
  }

  @Nullable
  public Direction getFace() {
    return face;
  }

  public Level getLevel() {
    return getEntity().level();
  }

  public InteractionResult getCancellationResult() {
    return cancellationResult;
  }

  public void setCancellationResult(InteractionResult result) {
    this.cancellationResult = result;
  }

  /** Right clicking a block; posted from Fabric's block use callback. Cancelling stops the use with the cancellation result. */
  public static class RightClickBlock extends PlayerInteractEvent implements ICancellableEvent {
    private final BlockHitResult hitVec;

    public RightClickBlock(Player player, InteractionHand hand, BlockPos pos, BlockHitResult hitVec) {
      super(player, hand, pos, hitVec.getDirection());
      this.hitVec = hitVec;
    }

    public BlockHitResult getHitVec() {
      return hitVec;
    }

    @Override
    public void setCanceled(boolean canceled) {
      ICancellableEvent.super.setCanceled(canceled);
      if (canceled && getCancellationResult() == InteractionResult.PASS) {
        setCancellationResult(InteractionResult.SUCCESS);
      }
    }
  }
}
