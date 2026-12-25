package com.jaymostinkering.neo;

import net.minecraft.world.phys.Vec3;
import com.jaymostinkering.neo.common.extensions.FreshBlockEntities;
import com.jaymostinkering.neo.common.extensions.IBlockEntityExtension;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import com.jaymostinkering.neo.event.entity.living.FinalizeSpawnEvent;
import com.jaymostinkering.neo.event.entity.player.AttackEntityEvent;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import com.jaymostinkering.neo.event.server.ServerStoppingEvent;
import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.BuildCreativeModeTabContentsEvent;
import com.jaymostinkering.neo.event.OnDatapackSyncEvent;
import com.jaymostinkering.neo.event.RegisterCommandsEvent;
import com.jaymostinkering.neo.event.TagsUpdatedEvent;
import com.jaymostinkering.neo.event.entity.living.LivingDeathEvent;
import com.jaymostinkering.neo.event.entity.player.PlayerEvent;
import com.jaymostinkering.neo.event.entity.player.PlayerInteractEvent;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import com.jaymostinkering.neo.common.ItemAbilities;
import com.jaymostinkering.neo.common.ItemAbility;
import com.jaymostinkering.neo.common.extensions.IItemExtension;
import com.jaymostinkering.neo.common.extensions.IToolModifiableBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.BlockTransformer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlockTransformers;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Posts the game events that Fabric already has callbacks for. Events Fabric has no callback for are posted from the
 * mixins in {@code com.jaymostinkering.mixin}.
 */
public final class NeoEventHooks {
  private NeoEventHooks() {}

  public static void init() {
    UseBlockCallback.EVENT.register(NeoEventHooks::toolModifiesBlock);
    UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
      if (player.isSpectator() || !NeoForge.EVENT_BUS.hasListeners(PlayerInteractEvent.RightClickBlock.class)) {
        return InteractionResult.PASS;
      }
      PlayerInteractEvent.RightClickBlock event = NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, hand, hit.getBlockPos(), hit));
      return event.isCanceled() ? event.getCancellationResult() : InteractionResult.PASS;
    });
    UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
      ItemStack stack = player.getItemInHand(hand);
      return !player.isSpectator() && stack.getItem() instanceof IItemExtension extension
        ? extension.onItemUseFirst(stack, new UseOnContext(player, hand, hit)) : InteractionResult.PASS;
    });
    UseEntityCallback.EVENT.register((player, level, hand, target, hit) -> {
      if (player.isSpectator() || !NeoForge.EVENT_BUS.hasListeners(PlayerInteractEvent.EntityInteract.class)) {
        return InteractionResult.PASS;
      }
      PlayerInteractEvent.EntityInteract event = NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(player, hand, target, hit == null ? Vec3.ZERO : hit.getLocation().subtract(target.position())));
      // a cancelled interaction that passes still stops here, as on NeoForge
      return !event.isCanceled() ? InteractionResult.PASS : event.getCancellationResult() == InteractionResult.PASS ? InteractionResult.FAIL : event.getCancellationResult();
    });
    AttackEntityCallback.EVENT.register((player, level, hand, target, hit) -> {
      if (NeoForge.EVENT_BUS.post(new AttackEntityEvent(player, target)).isCanceled()) {
        return InteractionResult.FAIL;
      }
      // SUCCESS stops the attack but still tells the server about it, unlike FAIL
      ItemStack stack = player.getMainHandItem();
      boolean handled = !player.isSpectator() && stack.getItem() instanceof IItemExtension extension && extension.onLeftClickEntity(stack, player, target);
      return handled ? InteractionResult.SUCCESS : InteractionResult.PASS;
    });
    AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) ->
      NeoForge.EVENT_BUS.post(new PlayerInteractEvent.LeftClickBlock(player, pos, direction, PlayerInteractEvent.LeftClickBlock.Action.START)).isCanceled() ? InteractionResult.FAIL : InteractionResult.PASS);
    // mobs readied for spawning tell of it once they join the level
    ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((blockEntity, level) -> {
      if (blockEntity instanceof IBlockEntityExtension) {
        ((FreshBlockEntities)level).jaymostinkering$addFresh(blockEntity);
      }
    });
    ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((blockEntity, level) -> {
      if (blockEntity instanceof IBlockEntityExtension) {
        ((FreshBlockEntities)level).jaymostinkering$dropFresh(blockEntity);
      }
    });
    ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
      if (entity instanceof FinalizeSpawnEvent.Pending pending) {
        FinalizeSpawnEvent event = pending.jaymostinkering$takePendingFinalize();
        if (event != null) {
          NeoForge.EVENT_BUS.post(event);
        }
      }
    });
    ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !NeoForge.EVENT_BUS.post(new LivingDeathEvent(entity, source)).isCanceled());
    ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> NeoForge.EVENT_BUS.post(new PlayerEvent.Clone(newPlayer, oldPlayer, !alive)));
    CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> NeoForge.EVENT_BUS.post(new TagsUpdatedEvent(registries, client)));
    ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) -> NeoForge.EVENT_BUS.post(new OnDatapackSyncEvent(player.level().getServer().getPlayerList(), player)));
    ServerLifecycleEvents.SERVER_STOPPING.register(server -> NeoForge.EVENT_BUS.post(new ServerStoppingEvent(server)));
    CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> NeoForge.EVENT_BUS.post(new RegisterCommandsEvent(dispatcher, environment, context)));
    CreativeModeTabEvents.MODIFY_OUTPUT_ALL.register((tab, output) -> NeoForge.EVENT_BUS.post(new BuildCreativeModeTabContentsEvent(tab, output)));
  }

  /** Strips, flattens or tills blocks that say so through {@link IToolModifiableBlock}, as vanilla's transformers would */
  private static InteractionResult toolModifiesBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
    if (player.isSpectator()) {
      return InteractionResult.PASS;
    }
    BlockPos pos = hit.getBlockPos();
    BlockState state = level.getBlockState(pos);
    if (!(state.getBlock() instanceof IToolModifiableBlock block)) {
      return InteractionResult.PASS;
    }
    ItemStack stack = player.getItemInHand(hand);
    Holder<BlockTransformer> transformer = stack.get(DataComponents.BLOCK_TRANSFORMER);
    if (transformer == null) {
      return InteractionResult.PASS;
    }
    ItemAbility ability;
    SoundEvent sound;
    if (transformer.is(BlockTransformers.AXE)) {
      // vanilla axes leave the block alone when the off hand holds a shield the player means to raise
      if (hand == InteractionHand.MAIN_HAND && player.getOffhandItem().is(Items.SHIELD) && !player.isSecondaryUseActive()) {
        return InteractionResult.PASS;
      }
      ability = ItemAbilities.AXE_STRIP;
      sound = SoundEvents.AXE_STRIP.value();
    } else if (transformer.is(BlockTransformers.SHOVEL)) {
      ability = ItemAbilities.SHOVEL_FLATTEN;
      sound = SoundEvents.SHOVEL_FLATTEN.value();
    } else if (transformer.is(BlockTransformers.HOE)) {
      ability = ItemAbilities.HOE_TILL;
      sound = SoundEvents.HOE_TILL.value();
    } else {
      return InteractionResult.PASS;
    }
    BlockState modified = block.getToolModifiedState(state, new UseOnContext(player, hand, hit), ability, false);
    if (modified == null) {
      return InteractionResult.PASS;
    }
    level.playSound(player, pos, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
    if (!level.isClientSide()) {
      level.setBlock(pos, modified, Block.UPDATE_ALL_IMMEDIATE);
      level.gameEvent(GameEvent.BLOCK_CHANGE, pos, new GameEvent.Context(player, modified));
      stack.hurtAndBreak(1, player, hand);
    }
    return InteractionResult.SUCCESS;
  }
}
