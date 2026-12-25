package com.jaymostinkering.neo.fml;

import net.fabricmc.loader.api.FabricLoader;

/** A loaded mod, as NeoForge's ModContainer, over Fabric's */
public final class ModContainer {
  private final net.fabricmc.loader.api.ModContainer fabric;

  public ModContainer(net.fabricmc.loader.api.ModContainer fabric) {
    this.fabric = fabric;
  }

  /** This mod (Jaymo's Tinkering) */
  public static ModContainer self() {
    return new ModContainer(FabricLoader.getInstance().getModContainer("jaymostinkering").orElseThrow());
  }

  public String getModId() {
    return fabric.getMetadata().getId();
  }

  /** The namespace this mod registers under, its id */
  public String getNamespace() {
    return getModId();
  }

  /** Display name and version */
  public ModInfo getModInfo() {
    return new ModInfo(fabric.getMetadata().getName(), fabric.getMetadata().getVersion().getFriendlyString());
  }

  public net.fabricmc.loader.api.ModContainer fabric() {
    return fabric;
  }

  public record ModInfo(String getDisplayName, String version) {
    public String getVersion() {
      return version;
    }
  }
}
