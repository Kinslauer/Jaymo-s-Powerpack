package com.jaymostinkering.client;

import net.fabricmc.api.ClientModInitializer;
import slimeknights.mantle.client.ClientEvents;
import slimeknights.tconstruct.common.client.TinkerClientHooksImpl;
import slimeknights.tconstruct.shared.TinkerClient;

/** Client start-up of Jaymo's Tinkering: Mantle's client side and then Tinkers', after the common start-up has registered everything */
public final class JaymosTinkeringClient implements ClientModInitializer {
  @Override
  public void onInitializeClient() {
    ClientEvents.init();
    TinkerClientHooksImpl.init();
    TinkerClient.init();
  }
}
