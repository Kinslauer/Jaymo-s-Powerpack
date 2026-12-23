package com.jaymostinkering.neo.common;

import net.minecraft.world.entity.ai.attributes.RangedAttribute;

/** An attribute shown as a percent, as NeoForge's PercentageAttribute */
public class PercentageAttribute extends RangedAttribute {
  protected final double scaleFactor;

  public PercentageAttribute(String descriptionId, double defaultValue, double min, double max, double scaleFactor) {
    super(descriptionId, defaultValue, min, max);
    this.scaleFactor = scaleFactor;
  }

  public PercentageAttribute(String descriptionId, double defaultValue, double min, double max) {
    this(descriptionId, defaultValue, min, max, 100);
  }

  public double scaleFactor() {
    return scaleFactor;
  }
}
