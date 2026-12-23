package com.jaymostinkering.neo.event;

import com.jaymostinkering.neo.bus.Event;
import com.jaymostinkering.neo.common.conditions.ICondition;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;

/**
 * Adds server data reload listeners, as NeoForge's AddReloadListenerEvent. Fabric registers reload listeners once, so
 * this is posted once at start-up; the condition context for a reload is read from {@link #currentConditionContext}.
 */
public class AddReloadListenerEvent extends Event {
  private static int count;
  /** Tag context of the reload in progress, set by the tag loading hook */
  public static volatile ICondition.IContext currentConditionContext = ICondition.IContext.EMPTY;

  public void addListener(PreparableReloadListener listener) {
    String name = listener.getClass().getName().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
    ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(Identifier.fromNamespaceAndPath("jaymostinkering", "reload/" + (count++) + "_" + name), listener);
  }

  public ICondition.IContext getConditionContext() {
    return currentConditionContext;
  }
}
