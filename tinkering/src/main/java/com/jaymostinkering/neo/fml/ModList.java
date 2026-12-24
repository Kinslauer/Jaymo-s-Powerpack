package com.jaymostinkering.neo.fml;

import net.fabricmc.loader.api.FabricLoader;

import java.util.Optional;

/** Which mods are loaded, as NeoForge's ModList, over Fabric loader */
public final class ModList {
  private static final ModList INSTANCE = new ModList();

  private ModList() {}

  public static ModList get() {
    return INSTANCE;
  }

  public boolean isLoaded(String modId) {
    return FabricLoader.getInstance().isModLoaded(modId);
  }

  /** The mod of an ID. Tinkers' and Mantle's namespaces belong to this mod, though neither is its ID. */
  public Optional<ModContainer> getModContainerById(String modId) {
    if (modId.equals("tconstruct") || modId.equals("mantle")) {
      return Optional.of(ModContainer.self());
    }
    return FabricLoader.getInstance().getModContainer(modId).map(ModContainer::new);
  }
}
