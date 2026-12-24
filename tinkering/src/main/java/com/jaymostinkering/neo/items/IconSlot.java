package com.jaymostinkering.neo.items;

import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;

/** A slot that shows a sprite while empty, as NeoForge's {@code Slot#setBackground} */
public class IconSlot extends Slot {
  @Nullable
  private final Identifier icon;

  public IconSlot(Container container, int slot, int x, int y, @Nullable Identifier icon) {
    super(container, slot, x, y);
    this.icon = icon;
  }

  @Nullable
  @Override
  public Identifier getNoItemIcon() {
    return icon;
  }
}
