package com.jaymostinkering.neo.common;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;

/** The common ("c") tags Mantle and Tinkers' Construct use, as NeoForge's Tags */
public final class Tags {
  private Tags() {}

  public static final class Fluids {
    private Fluids() {}

    public static final TagKey<Fluid> WATER = tag("water");
    public static final TagKey<Fluid> LAVA = tag("lava");
    public static final TagKey<Fluid> MILK = tag("milk");
    public static final TagKey<Fluid> HONEY = tag("honey");
    public static final TagKey<Fluid> POTION = tag("potion");
    public static final TagKey<Fluid> GASEOUS = tag("gaseous");

    private static TagKey<Fluid> tag(String name) {
      return TagKey.create(Registries.FLUID, Identifier.fromNamespaceAndPath("c", name));
    }
  }
}
