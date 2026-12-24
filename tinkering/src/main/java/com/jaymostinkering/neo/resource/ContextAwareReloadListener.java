package com.jaymostinkering.neo.resource;

import com.jaymostinkering.neo.common.conditions.ICondition;
import com.jaymostinkering.neo.event.AddReloadListenerEvent;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;

/**
 * NeoForge's ContextAwareReloadListener as an interface: gives a data reload listener the condition context and
 * registry lookup of the reload in progress, as noted by {@link AddReloadListenerEvent}.
 */
public interface ContextAwareReloadListener {
  /** Condition context of the reload in progress */
  default ICondition.IContext getContext() {
    return AddReloadListenerEvent.currentConditionContext;
  }

  /** Registry lookup of the reload in progress, or the built-in registries outside a reload */
  default HolderLookup.Provider getRegistryLookup() {
    HolderLookup.Provider lookup = AddReloadListenerEvent.currentRegistryLookup;
    return lookup != null ? lookup : RegistryAccess.fromRegistryOfRegistries(net.minecraft.core.registries.BuiltInRegistries.REGISTRY);
  }
}
