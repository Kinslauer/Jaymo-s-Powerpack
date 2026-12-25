package com.jaymostinkering.neo.client.event;

import com.jaymostinkering.neo.bus.Event;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;

import java.util.Locale;

/** Adds resource pack reload listeners on the client, as NeoForge's RegisterClientReloadListenersEvent. Posted once at client start-up. */
public class RegisterClientReloadListenersEvent extends Event {
  private static int count;

  public void registerReloadListener(PreparableReloadListener listener) {
    String name = listener.getClass().getName().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
    ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(Identifier.fromNamespaceAndPath("jaymostinkering", "client_reload/" + (count++) + "_" + name), listener);
  }
}
