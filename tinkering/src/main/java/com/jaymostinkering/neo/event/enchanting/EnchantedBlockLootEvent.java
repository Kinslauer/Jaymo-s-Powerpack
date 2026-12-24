package com.jaymostinkering.neo.event.enchanting;

import com.jaymostinkering.neo.bus.Event;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.enchantment.Enchantment;
import org.jetbrains.annotations.Nullable;

/**
 * Changes the level of an enchantment used by a block's loot table (fortune, silk touch), as NeoForge's
 * EnchantedBlockLootEvent (named for what it does, not NeoForge's GetEnchantmentLevelEvent wording).
 */
public class EnchantedBlockLootEvent extends Event {
  private final Holder<Enchantment> enchantment;
  @Nullable
  private final Entity entity;
  private int level;

  public EnchantedBlockLootEvent(Holder<Enchantment> enchantment, @Nullable Entity entity, int level) {
    this.enchantment = enchantment;
    this.entity = entity;
    this.level = level;
  }

  public Holder<Enchantment> getEnchantment() {
    return enchantment;
  }

  /** The entity breaking the block, if any */
  @Nullable
  public Entity getEntity() {
    return entity;
  }

  public int getEnchantmentLevel() {
    return level;
  }

  public void setEnchantmentLevel(int level) {
    this.level = level;
  }
}
