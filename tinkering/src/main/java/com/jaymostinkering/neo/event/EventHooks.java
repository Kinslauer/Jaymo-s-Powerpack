package com.jaymostinkering.neo.event;

import com.jaymostinkering.neo.common.util.BlockSnapshot;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Stands in for the NeoForge EventHooks Tinkers calls. Where Fabric has a matching callback it is asked (breaking a
 * block); the rest are events no other mod in the pack listens for on Fabric, so they let the action go ahead unchanged.
 */
public final class EventHooks {
  private EventHooks() {}

  /** Crafting result taken; Fabric has no crafting event, the stack's own onCraftedBy is called by the caller */
  public static void firePlayerCraftingEvent(Player player, ItemStack crafted, Container craftMatrix) {}

  /** A player is about to break a block with a tool's area effect: -1 if another mod stops it, else 0 experience to add */
  public static int onBlockBreakEvent(Level level, GameType gameType, ServerPlayer player, BlockPos pos) {
    BlockState state = level.getBlockState(pos);
    if (!PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, state, level.getBlockEntity(pos))) {
      return -1;
    }
    return 0;
  }

  /** A tool broke a block itself in place of vanilla: tells the other mods, which vanilla's own breaking would have */
  public static void onBlockBroken(Level level, ServerPlayer player, BlockPos pos, BlockState state, @javax.annotation.Nullable BlockEntity blockEntity) {
    PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(level, player, pos, state, blockEntity);
  }

  /** Whether placing a block is stopped; nothing stops it on Fabric */
  public static boolean onBlockPlace(@javax.annotation.Nullable Entity entity, BlockSnapshot snapshot, Direction direction) {
    return false;
  }

  /** Whether a projectile's impact is stopped; nothing stops it on Fabric */
  public static boolean onProjectileImpact(Projectile projectile, HitResult hit) {
    return false;
  }

  /** A held item broke while in use; Fabric has no event for it */
  public static void onPlayerDestroyItem(Player player, ItemStack stack, @javax.annotation.Nullable InteractionHand hand) {}

  /** Knockback from an explosion, unchanged */
  public static Vec3 getExplosionKnockback(Level level, Object explosion, Entity entity, Vec3 knockback) {
    return knockback;
  }

  /** Whether an explosion is stopped before it starts; nothing stops it on Fabric */
  public static boolean onExplosionStart(Level level, Object explosion) {
    return false;
  }

  /** The entities an explosion is about to hit, unchanged */
  public static void onExplosionDetonate(Level level, Object explosion, java.util.List<Entity> entities, double diameter) {}
}
