package com.jaymostinkering.neo.common;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attribute;

/** The game content NeoForge itself adds that Tinkers' Construct uses, under NeoForge's ids */
public final class NeoForgeMod {
  private NeoForgeMod() {}

  /** Multiplier on how fast a living entity moves through water; every living entity has it, at 1 */
  public static final Holder<Attribute> SWIM_SPEED = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
    Identifier.fromNamespaceAndPath("neoforge", "swim_speed"), new PercentageAttribute("neoforge.swim_speed", 1.0D, 0.0D, 1024.0D).setSyncable(true));

  /** Loads this class, registering its content */
  public static void init() {}
}
