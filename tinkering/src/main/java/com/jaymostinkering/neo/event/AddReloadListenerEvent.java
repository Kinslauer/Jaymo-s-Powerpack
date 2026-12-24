package com.jaymostinkering.neo.event;

import com.jaymostinkering.neo.bus.Event;
import com.jaymostinkering.neo.common.conditions.ICondition;
import com.jaymostinkering.neo.common.conditions.LookupConditionContext;
import net.minecraft.core.HolderLookup;
import net.minecraft.util.Unit;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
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
  private static boolean contextListener;
  /** Tag context of the reload in progress, noted before any data listener runs */
  public static volatile ICondition.IContext currentConditionContext = ICondition.IContext.EMPTY;
  /** Registry lookup of the reload in progress, holding its tags; null before the first reload */
  public static volatile HolderLookup.@Nullable Provider currentRegistryLookup;

  /** Registers the listener that notes each reload's registry lookup and tag context, once */
  public static synchronized void registerContextListener() {
    if (contextListener) {
      return;
    }
    contextListener = true;
    // shared state is prepared for every listener before any of them starts loading, so the order doesn't matter
    ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(Identifier.fromNamespaceAndPath("jaymostinkering", "reload_context"), new PreparableReloadListener() {
      @Override
      public void prepareSharedState(SharedState state) {
        HolderLookup.Provider lookup = state.get(ResourceLoader.REGISTRY_LOOKUP_KEY);
        currentRegistryLookup = lookup;
        currentConditionContext = lookup != null ? new LookupConditionContext(lookup) : ICondition.IContext.EMPTY;
      }

      @Override
      public CompletableFuture<Void> reload(SharedState state, Executor prepare, PreparationBarrier barrier, Executor apply) {
        return barrier.wait(Unit.INSTANCE).thenRun(() -> {});
      }
    });
  }

  public void addListener(PreparableReloadListener listener) {
    registerContextListener();
    String name = listener.getClass().getName().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_");
    ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(Identifier.fromNamespaceAndPath("jaymostinkering", "reload/" + (count++) + "_" + name), listener);
  }

  public ICondition.IContext getConditionContext() {
    return currentConditionContext;
  }
}
