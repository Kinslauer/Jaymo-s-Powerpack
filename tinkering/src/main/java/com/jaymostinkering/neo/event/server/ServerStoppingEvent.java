package com.jaymostinkering.neo.event.server;

import com.jaymostinkering.neo.bus.Event;
import net.minecraft.server.MinecraftServer;

/** Posted as the server starts to stop, as NeoForge's ServerStoppingEvent */
public class ServerStoppingEvent extends Event {
  private final MinecraftServer server;

  public ServerStoppingEvent(MinecraftServer server) {
    this.server = server;
  }

  public MinecraftServer getServer() {
    return server;
  }
}
