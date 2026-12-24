package com.jaymostinkering.neo.common;

import net.minecraft.world.entity.ai.attributes.RangedAttribute;

/** An attribute that is on (above zero) or off, as NeoForge's BooleanAttribute */
public class BooleanAttribute extends RangedAttribute {
  public BooleanAttribute(String descriptionId, boolean defaultValue) {
    super(descriptionId, defaultValue ? 1 : 0, 0, 1);
  }

  @Override
  public double sanitizeValue(double value) {
    if (Double.isNaN(value)) {
      return 0;
    }
    return value > 0 ? 1 : 0;
  }
}
