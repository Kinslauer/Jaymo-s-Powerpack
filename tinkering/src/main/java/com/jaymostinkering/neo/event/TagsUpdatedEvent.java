package com.jaymostinkering.neo.event;

import com.jaymostinkering.neo.bus.Event;
import net.minecraft.core.RegistryAccess;

/** Posted when tags finish loading, on either side, as NeoForge's TagsUpdatedEvent */
public class TagsUpdatedEvent extends Event {
  public enum UpdateCause { SERVER_DATA_LOAD, CLIENT_PACKET_RECEIVED }

  private final RegistryAccess registryAccess;
  private final UpdateCause cause;

  public TagsUpdatedEvent(RegistryAccess registryAccess, boolean fromClientPacket) {
    this.registryAccess = registryAccess;
    this.cause = fromClientPacket ? UpdateCause.CLIENT_PACKET_RECEIVED : UpdateCause.SERVER_DATA_LOAD;
  }

  public RegistryAccess getLookupProvider() {
    return registryAccess;
  }

  public RegistryAccess getRegistryAccess() {
    return registryAccess;
  }

  public UpdateCause getUpdateCause() {
    return cause;
  }

  public boolean shouldUpdateStaticData() {
    return cause == UpdateCause.SERVER_DATA_LOAD;
  }
}
