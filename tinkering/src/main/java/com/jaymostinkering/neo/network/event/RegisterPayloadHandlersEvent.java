package com.jaymostinkering.neo.network.event;

import com.jaymostinkering.neo.network.registration.PayloadRegistrar;

/** Where packets are registered, as NeoForge's RegisterPayloadHandlersEvent */
public final class RegisterPayloadHandlersEvent {
  public PayloadRegistrar registrar(String version) {
    return new PayloadRegistrar(version);
  }
}
