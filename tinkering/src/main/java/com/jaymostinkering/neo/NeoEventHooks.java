package com.jaymostinkering.neo;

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
import net.minecraft.world.InteractionResult;

/**
 * Posts the game events that Fabric already has callbacks for. Events Fabric has no callback for are posted from the
 * mixins in {@code com.jaymostinkering.mixin}.
 */
public final class NeoEventHooks {
  private NeoEventHooks() {}

  public static void init() {
    UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
      if (player.isSpectator() || !NeoForge.EVENT_BUS.hasListeners(PlayerInteractEvent.RightClickBlock.class)) {
        return InteractionResult.PASS;
      }
      PlayerInteractEvent.RightClickBlock event = NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, hand, hit.getBlockPos(), hit));
      return event.isCanceled() ? event.getCancellationResult() : InteractionResult.PASS;
    });
    ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !NeoForge.EVENT_BUS.post(new LivingDeathEvent(entity, source)).isCanceled());
    ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> NeoForge.EVENT_BUS.post(new PlayerEvent.Clone(newPlayer, oldPlayer, !alive)));
    CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> NeoForge.EVENT_BUS.post(new TagsUpdatedEvent(registries, client)));
    ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) -> NeoForge.EVENT_BUS.post(new OnDatapackSyncEvent(player.level().getServer().getPlayerList(), player)));
    CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> NeoForge.EVENT_BUS.post(new RegisterCommandsEvent(dispatcher, environment, context)));
    CreativeModeTabEvents.MODIFY_OUTPUT_ALL.register((tab, output) -> NeoForge.EVENT_BUS.post(new BuildCreativeModeTabContentsEvent(tab, output)));
  }
}
