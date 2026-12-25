package com.jaymostinkering.neo.event.entity.player;

import com.jaymostinkering.neo.bus.ICancellableEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import java.util.Optional;
import com.jaymostinkering.neo.event.entity.living.LivingEvent;
import net.minecraft.world.entity.player.Player;

/** An event about a player, as NeoForge's PlayerEvent */
public abstract class PlayerEvent extends LivingEvent {
  private final Player player;

  protected PlayerEvent(Player player) {
    super(player);
    this.player = player;
  }

  @Override
  public Player getEntity() {
    return player;
  }

  /** Posted when a player respawns or returns from the End, with the old player, as NeoForge's PlayerEvent.Clone */
  public static class Clone extends PlayerEvent {
    private final Player original;
    private final boolean wasDeath;

    public Clone(Player newPlayer, Player oldPlayer, boolean wasDeath) {
      super(newPlayer);
      this.original = oldPlayer;
      this.wasDeath = wasDeath;
    }

    public Player getOriginal() {
      return original;
    }

    public boolean isWasDeath() {
      return wasDeath;
    }
  }

  /** Posted when a player's speed at breaking a block is worked out, as NeoForge's PlayerEvent.BreakSpeed */
  public static class BreakSpeed extends PlayerEvent implements ICancellableEvent {
    private final BlockState state;
    private final float originalSpeed;
    private float newSpeed;
    private final Optional<BlockPos> pos;

    public BreakSpeed(Player player, BlockState state, float originalSpeed, @Nullable BlockPos pos) {
      super(player);
      this.state = state;
      this.originalSpeed = originalSpeed;
      this.newSpeed = originalSpeed;
      this.pos = Optional.ofNullable(pos);
    }

    public BlockState getState() {
      return state;
    }

    public float getOriginalSpeed() {
      return originalSpeed;
    }

    public float getNewSpeed() {
      return newSpeed;
    }

    public void setNewSpeed(float newSpeed) {
      this.newSpeed = newSpeed;
    }

    public Optional<BlockPos> getPosition() {
      return pos;
    }
  }
}
