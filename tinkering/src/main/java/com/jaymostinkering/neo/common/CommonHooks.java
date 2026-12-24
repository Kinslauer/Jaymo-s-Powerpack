package com.jaymostinkering.neo.common;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import net.minecraft.tags.ItemTags;
import com.jaymostinkering.neo.event.entity.living.LivingGetProjectileEvent;
import com.jaymostinkering.neo.common.extensions.IToolModifiableBlock;
import com.jaymostinkering.neo.common.util.TagBridge;
import com.jaymostinkering.neo.event.entity.player.CriticalHitEvent;
import com.jaymostinkering.neo.event.entity.player.SweepAttackEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.BlockTransformer;
import net.minecraft.core.component.BlockTransformer.BlockTransformData;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.BlockTransformers;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import slimeknights.mantle.client.SafeClientAccess;

import java.util.Map;

/** Stands in for NeoForge's CommonHooks and for a few methods NeoForge or older versions have on vanilla classes */
public final class CommonHooks {
  private CommonHooks() {}

  /** The vanilla transformer behind each ability, and the sound that tells its steps apart (null when it has one kind) */
  private static final Map<ItemAbility, Transform> TRANSFORMS = Map.of(
    ItemAbilities.AXE_STRIP, new Transform(BlockTransformers.AXE, SoundEvents.AXE_STRIP),
    ItemAbilities.AXE_SCRAPE, new Transform(BlockTransformers.AXE, SoundEvents.AXE_SCRAPE),
    ItemAbilities.AXE_WAX_OFF, new Transform(BlockTransformers.AXE, SoundEvents.AXE_WAX_OFF),
    ItemAbilities.SHOVEL_FLATTEN, new Transform(BlockTransformers.SHOVEL, SoundEvents.SHOVEL_FLATTEN),
    ItemAbilities.HOE_TILL, new Transform(BlockTransformers.HOE, SoundEvents.HOE_TILL));

  private record Transform(ResourceKey<BlockTransformer> transformer, Holder<SoundEvent> sound) {}

  public static CriticalHitEvent fireCriticalHit(Player player, Entity target, boolean vanillaCritical, float damageModifier) {
    return NeoForge.EVENT_BUS.post(new CriticalHitEvent(player, target, damageModifier, vanillaCritical));
  }

  public static SweepAttackEvent fireSweepAttack(Player player, Entity target, boolean isVanillaSweep) {
    return NeoForge.EVENT_BUS.post(new SweepAttackEvent(player, target, isVanillaSweep));
  }

  /** The world's enchantments, whichever side asks, or null before a world is loaded */
  @Nullable
  public static HolderLookup.RegistryLookup<Enchantment> enchantments() {
    MinecraftServer server = TagBridge.getServer();
    if (server != null && server.isSameThread()) {
      return server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
    }
    Level level = SafeClientAccess.getLevel();
    if (level != null) {
      return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
    }
    return server == null ? null : server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
  }

  /** Shows the sweep in front of the player, as the vanilla sweep attack does */
  public static void sweepAttack(Player player) {
    if (player.level() instanceof ServerLevel level) {
      double dx = -Mth.sin(player.getYRot() * Mth.DEG_TO_RAD);
      double dz = Mth.cos(player.getYRot() * Mth.DEG_TO_RAD);
      level.sendParticles(ParticleTypes.SWEEP_ATTACK, player.getX() + dx, player.getY(0.5), player.getZ() + dz, 0, dx, 0, dz, 0);
    }
  }

  /** Hurts the entity, on the server only, and says whether it took the damage */
  /** Asks listeners which ammunition the entity uses for the weapon, starting from the given ammo */
  public static ItemStack getProjectile(LivingEntity entity, ItemStack weapon, ItemStack ammo) {
    return NeoForge.EVENT_BUS.post(new LivingGetProjectileEvent(entity, weapon, ammo)).getProjectileItemStack();
  }

  public static boolean hurt(Entity entity, DamageSource source, float amount) {
    return entity.level() instanceof ServerLevel level && entity.hurtServer(level, source, amount);
  }

  /** Knocks the entity away from the given direction, as when it is hit without a known cause */
  public static void knockback(LivingEntity entity, double power, double x, double z) {
    entity.knockback(power, x, z, entity.damageSources().generic(), 0);
  }

  /** Starts the cooldown every stack of the item shares by default */
  public static void addCooldown(Player player, Item item, int ticks) {
    player.getCooldowns().addCooldown(BuiltInRegistries.ITEM.getKey(item), ticks);
  }

  /** Drops the stack at the entity's feet, on the server only */
  @Nullable
  public static ItemEntity spawnAtLocation(Entity entity, ItemStack stack) {
    return entity.level() instanceof ServerLevel level ? entity.spawnAtLocation(level, stack) : null;
  }

  /** Shows the item in the slot breaking, and drops the effects it gave from there */
  public static void broadcastBreakEvent(LivingEntity entity, EquipmentSlot slot) {
    entity.onEquippedItemBroken(entity.getItemBySlot(slot), slot);
  }

  /** Shows the item in the hand breaking */
  public static void broadcastBreakEvent(LivingEntity entity, InteractionHand hand) {
    broadcastBreakEvent(entity, hand.asEquipmentSlot());
  }

  /**
   * What the tool turns the block into: the block's own answer if it is an {@link IToolModifiableBlock}, otherwise from
   * vanilla's transformer for that kind of tool. Unless simulating, drops what the transformer drops as well.
   * @return New state, or null if this ability does nothing here
   */
  @Nullable
  public static BlockState getToolModifiedState(BlockState state, UseOnContext context, ItemAbility ability, boolean simulate) {
    if (state.getBlock() instanceof IToolModifiableBlock block) {
      BlockState modified = block.getToolModifiedState(state, context, ability, simulate);
      if (modified != null) {
        return modified;
      }
    }
    Level level = context.getLevel();
    BlockPos pos = context.getClickedPos();
    if (ability == ItemAbilities.SHOVEL_DOUSE) {
      if (state.getBlock() instanceof CampfireBlock && state.getValue(CampfireBlock.LIT)) {
        if (!simulate) {
          CampfireBlock.douse(context.getPlayer(), level, pos, state);
        }
        return state.setValue(CampfireBlock.LIT, false);
      }
      return null;
    }
    Transform transform = TRANSFORMS.get(ability);
    if (transform == null) {
      return null;
    }
    BlockTransformer transformer = level.registryAccess().lookupOrThrow(Registries.BLOCK_TRANSFORMER).getValue(transform.transformer);
    if (transformer == null) {
      return null;
    }
    for (BlockTransformData data : transformer.transforms()) {
      if (data.sound().value() == transform.sound.value() && !data.disallowedFaces().contains(context.getClickedFace())) {
        BlockState modified = data.blockStateProvider().value().getOptionalState(level, level.getRandom(), pos);
        if (modified != null) {
          if (!simulate && level instanceof ServerLevel serverLevel) {
            data.loot().ifPresent(table -> Block.dropFromBlockInteractLootTable(serverLevel, table, pos, state, level.getBlockEntity(pos), context.getItemInHand(), context.getPlayer(),
              (dropLevel, stack) -> {
                if (data.dropStrategy() == BlockTransformer.DropStrategy.CLICKED_FACE) {
                  Block.popResourceFromFace(dropLevel, pos, context.getClickedFace(), stack);
                } else {
                  Block.popResource(dropLevel, pos, stack);
                }
              }));
          }
          return data.updateFromNeighbors() ? Block.updateFromNeighbourShapes(modified, level, pos) : modified;
        }
      }
    }
    return null;
  }

  /** The tool a loot table is rolling for as a stack, or null if it has none. The game also allows a stack template here. */
  @Nullable
  public static ItemStack lootTool(net.minecraft.world.level.storage.loot.LootContext context) {
    net.minecraft.world.item.ItemInstance tool = context.getOptional(net.minecraft.world.level.storage.loot.parameters.LootContextParams.TOOL);
    if (tool instanceof ItemStack stack) {
      return stack;
    }
    if (tool instanceof net.minecraft.world.item.ItemStackTemplate template) {
      return template.create();
    }
    return null;
  }

  /** Whether piglins leave the wearer of this stack alone: vanilla's tag, or the item's own say */
  public static boolean makesPiglinsNeutral(ItemStack stack, LivingEntity wearer) {
    return stack.is(ItemTags.PIGLIN_SAFE_ARMOR) || stack.getItem() instanceof IItemExtension extension && extension.makesPiglinsNeutral(stack, wearer);
  }
}
