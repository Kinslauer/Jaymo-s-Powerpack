package com.jaymostinkering.neo.event.entity.player;

import net.minecraft.world.phys.Vec3;
import com.jaymostinkering.neo.common.util.TriState;
import net.minecraft.world.entity.Entity;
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
    /** Whether the block may be used; read only, as Fabric's use callback has no way to skip one part of the use */
    private TriState useBlock = TriState.DEFAULT;
    private TriState useItem = TriState.DEFAULT;

    public RightClickBlock(Player player, InteractionHand hand, BlockPos pos, BlockHitResult hitVec) {
      super(player, hand, pos, hitVec.getDirection());
      this.hitVec = hitVec;
    }

    public BlockHitResult getHitVec() {
      return hitVec;
    }

    public TriState getUseBlock() {
      return useBlock;
    }

    public void setUseBlock(TriState useBlock) {
      this.useBlock = useBlock;
    }

    public TriState getUseItem() {
      return useItem;
    }

    public void setUseItem(TriState useItem) {
      this.useItem = useItem;
    }

    @Override
    public void setCanceled(boolean canceled) {
      ICancellableEvent.super.setCanceled(canceled);
      if (canceled && getCancellationResult() == InteractionResult.PASS) {
        setCancellationResult(InteractionResult.SUCCESS);
      }
    }
  }

  /** Right clicking an entity, before the entity's own use; cancelling stops it with the cancellation result */
  public static class EntityInteract extends PlayerInteractEvent implements ICancellableEvent {
    private final Entity target;
    private final Vec3 localPos;

    public EntityInteract(Player player, InteractionHand hand, Entity target, Vec3 localPos) {
      super(player, hand, target.blockPosition(), null);
      this.target = target;
      this.localPos = localPos;
    }

    /** Where on the target the player clicked, measured from the target's position */
    public Vec3 getLocalPos() {
      return localPos;
    }

    public Entity getTarget() {
      return target;
    }
  }

  /** Starting to break a block (left click); cancelling stops it */
  public static class LeftClickBlock extends PlayerInteractEvent implements ICancellableEvent {
    private final Action action;

    public LeftClickBlock(Player player, BlockPos pos, Direction face, Action action) {
      super(player, InteractionHand.MAIN_HAND, pos, face);
      this.action = action;
    }

    public Action getAction() {
      return action;
    }

    /** Which part of breaking this is; Fabric's attack callback only tells of the start */
    public enum Action {
      START, STOP, ABORT, CLIENT_HOLD
    }
  }
}
