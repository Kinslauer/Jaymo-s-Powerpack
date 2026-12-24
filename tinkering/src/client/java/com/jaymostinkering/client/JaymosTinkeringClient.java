package com.jaymostinkering.client;

import net.fabricmc.api.ClientModInitializer;
import slimeknights.mantle.client.ClientEvents;

/** Client start-up of Jaymo's Tinkering: Mantle's client side, after the common start-up has registered everything */
public final class JaymosTinkeringClient implements ClientModInitializer {
  @Override
  public void onInitializeClient() {
    ClientEvents.init();
  }
}
