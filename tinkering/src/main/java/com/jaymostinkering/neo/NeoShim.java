package com.jaymostinkering.neo;

import com.jaymostinkering.neo.common.util.TagBridge;
import com.jaymostinkering.neo.event.BlockEntityTypeAddBlocksEvent;
import com.jaymostinkering.neo.event.entity.EntityAttributeCreationEvent;
import com.jaymostinkering.neo.event.entity.RegisterSpawnPlacementsEvent;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import com.jaymostinkering.neo.bus.IEventBus;
import com.jaymostinkering.neo.capabilities.RegisterCapabilitiesEvent;
import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.common.NeoForgeMod;
import com.jaymostinkering.neo.common.conditions.ConditionCodecs;
import com.jaymostinkering.neo.common.crafting.Ingredients;
import com.jaymostinkering.neo.event.AddReloadListenerEvent;
import com.jaymostinkering.neo.event.entity.EntityAttributeModificationEvent;
import com.jaymostinkering.neo.fluids.RegisterCauldronFluidContentEvent;
import com.jaymostinkering.neo.common.loot.LootModifierManager;
import com.jaymostinkering.neo.fluids.crafting.FluidIngredientTypes;
import com.jaymostinkering.neo.fml.event.lifecycle.FMLCommonSetupEvent;
import com.jaymostinkering.neo.network.event.RegisterPayloadHandlersEvent;
import com.jaymostinkering.neo.registries.DeferredRegister;
import com.jaymostinkering.neo.registries.RegisterEvent;
import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import com.jaymostinkering.neo.transfer.FluidTransfer;
import com.jaymostinkering.neo.transfer.ItemTransfer;

/**
 * Sets up the NeoForge stand-ins and runs the start-up the way NeoForge would: mods are built (adding listeners and
 * deferred registers), then everything is registered, then the start-up events go out in NeoForge's order.
 */
public final class NeoShim {
  private NeoShim() {}

  /** Makes the stand-in registries and their built-in entries; before any mod code */
  public static void init() {
    NeoForgeRegistries.init();
    NeoForgeMod.init();
    ConditionCodecs.register();
    Ingredients.init();
    FluidIngredientTypes.register();
    FluidTransfer.init();
    ItemTransfer.init();
    LootModifierManager.init();
    NeoEventHooks.init();
    TagBridge.init();
  }

  /** The start-up bus handed to mod constructors */
  public static IEventBus modBus() {
    return IEventBus.MOD;
  }

  /** Registers everything queued, then posts the start-up events */
  public static void finishInit() {
    IEventBus bus = IEventBus.MOD;
    DeferredRegister.registerAll();
    RegisterEvent.postAll(bus);
    bus.runAfterRegistration();
    bus.post(new BlockEntityTypeAddBlocksEvent());
    bus.post(new EntityAttributeCreationEvent());
    bus.post(new RegisterSpawnPlacementsEvent());
    bus.post(new RegisterCapabilitiesEvent());
    bus.post(new RegisterPayloadHandlersEvent());
    // attribute additions go out when the game freezes its registries, once every mod has registered its entities
    FabricDefaultAttributeRegistry.MODIFY.register(context -> {
      bus.post(new EntityAttributeModificationEvent());
      EntityAttributeModificationEvent.ADDITIONS.forEach((type, additions) -> context.modify(type, (entity, builder) -> {
        for (EntityAttributeModificationEvent.Addition addition : additions) {
          builder.add(addition.attribute(), addition.value());
        }
      }));
    });
    bus.post(new RegisterCauldronFluidContentEvent());
    bus.post(new FMLCommonSetupEvent());
    NeoForge.EVENT_BUS.post(new AddReloadListenerEvent());
  }
}
