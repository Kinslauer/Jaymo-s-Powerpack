package com.jaymostinkering.neo.event.enchanting;

import com.jaymostinkering.neo.bus.Event;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.enchantment.Enchantment;
import org.jetbrains.annotations.Nullable;

/** Changes the level of an enchantment used by a mob's loot table (looting), as NeoForge's EnchantedEntityLootEvent */
public class EnchantedEntityLootEvent extends Event {
  private final Holder<Enchantment> enchantment;
  @Nullable
  private final Entity attacker;
  private int level;

  public EnchantedEntityLootEvent(Holder<Enchantment> enchantment, @Nullable Entity attacker, int level) {
    this.enchantment = enchantment;
    this.attacker = attacker;
    this.level = level;
  }

  public Holder<Enchantment> getEnchantment() {
    return enchantment;
  }

  @Nullable
  public Entity getAttacker() {
    return attacker;
  }

  public int getEnchantmentLevel() {
    return level;
  }

  public void setEnchantmentLevel(int level) {
    this.level = level;
  }
}
