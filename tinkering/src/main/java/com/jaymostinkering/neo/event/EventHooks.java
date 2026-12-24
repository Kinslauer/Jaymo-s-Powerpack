package com.jaymostinkering.neo.event;

import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.common.util.BlockSnapshot;
import com.jaymostinkering.neo.event.enchanting.EnchantedBlockLootEvent;
import com.jaymostinkering.neo.event.enchanting.EnchantedEntityLootEvent;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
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

  /** Lets listeners change the enchantment level a block loot table reads from the tool; unchanged when the table has no block or position */
  public static int getBlockLootEnchantmentLevel(ItemInstance tool, Holder<Enchantment> enchantment, int level, LootContext context) {
    BlockState state = context.getOptional(LootContextParams.BLOCK_STATE);
    Vec3 origin = context.getOptional(LootContextParams.ORIGIN);
    if (state == null || origin == null) {
      return level;
    }
    ItemStack stack = tool instanceof ItemStack itemStack ? itemStack : ItemStack.EMPTY;
    return NeoForge.EVENT_BUS.post(new EnchantedBlockLootEvent(
      context.getLevel(), BlockPos.containing(origin), state, stack, enchantment, level, context.getOptional(LootContextParams.THIS_ENTITY))).getEnchantmentLevel();
  }

  /** Lets listeners change the enchantment level a mob loot table reads from the killer; unchanged when the table has no damage source or mob */
  public static int getEntityLootEnchantmentLevel(Holder<Enchantment> enchantment, int level, LootContext context) {
    DamageSource source = context.getOptional(LootContextParams.DAMAGE_SOURCE);
    if (source != null && context.getOptional(LootContextParams.THIS_ENTITY) instanceof LivingEntity living) {
      return NeoForge.EVENT_BUS.post(new EnchantedEntityLootEvent(living, source, enchantment, level)).getEnchantmentLevel();
    }
    return level;
  }
}
