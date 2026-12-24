package com.jaymostinkering;

import com.jaymostinkering.dangers.SmelteryDangers;
import com.jaymostinkering.neo.NeoShim;
import com.jaymostinkering.neo.fml.ModContainer;
import com.jaymostinkering.neo.fml.common.Subscribers;
import com.jaymostinkering.world.WorldAdditions;
import net.fabricmc.api.ModInitializer;
import slimeknights.mantle.Mantle;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.Sounds;
import slimeknights.tconstruct.fluids.FluidEvents;
import slimeknights.tconstruct.library.TinkerEffects;
import slimeknights.tconstruct.shared.CommonsEvents;
import slimeknights.tconstruct.shared.effect.AntigravityEffect;
import slimeknights.tconstruct.tools.logic.DoubleJumpHandler;
import slimeknights.tconstruct.tools.logic.InteractionHandler;
import slimeknights.tconstruct.tools.logic.ModifierEvents;
import slimeknights.tconstruct.tools.logic.ToolEvents;
import slimeknights.tconstruct.world.WorldEvents;

/**
 * Starts Jaymo's Tinkering: the NeoForge stand-ins first, then Mantle, then Tinkers' Construct, then registration and
 * the start-up events.
 */
public final class JaymosTinkering implements ModInitializer {
  public static final String MOD_ID = "jaymostinkering";
  /** The mod's name as shown to players, the same as in fabric.mod.json */
  public static final String NAME = "Jaymo's Tinkering";

  private static boolean started;

  @Override
  public void onInitialize() {
    start();
  }

  /**
   * Starts the mod, once. Fabric doesn't say in what order mods start, so a mod that builds on this one calls it first
   * in its own start-up.
   */
  public static void start() {
    if (started) {
      return;
    }
    started = true;
    NeoShim.init();
    new Mantle(NeoShim.modBus());
    new TConstruct(NeoShim.modBus(), ModContainer.self());
    // Tinkers' classes NeoForge found by their @EventBusSubscriber annotation
    for (Class<?> subscriber : new Class<?>[] {
      TConstruct.class, Sounds.class, TinkerEffects.class, CommonsEvents.class, AntigravityEffect.class,
      DoubleJumpHandler.class, InteractionHandler.class, ModifierEvents.class, ToolEvents.class, WorldEvents.class
    }) {
      Subscribers.register(subscriber);
    }
    FluidEvents.register();
    SmelteryDangers.init();
    NeoShim.finishInit();
    WorldAdditions.init();
  }
}
