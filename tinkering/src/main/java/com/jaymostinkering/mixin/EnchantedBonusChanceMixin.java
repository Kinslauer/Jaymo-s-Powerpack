package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.event.EventHooks;
import net.minecraft.core.Holder;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceWithEnchantedBonusCondition;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Posts NeoForge's enchanted entity loot event where a loot table's drop chance reads the killer's enchantment level
 * (looting), whether or not something living made the kill.
 */
@Mixin(LootItemRandomChanceWithEnchantedBonusCondition.class)
public abstract class EnchantedBonusChanceMixin {
  @Shadow
  @Final
  private Holder<Enchantment> enchantment;

  @ModifyVariable(method = "test(Lnet/minecraft/world/level/storage/loot/LootContext;)Z", at = @At("STORE"), ordinal = 0)
  private int jaymostinkering$entityLootEvent(int level, LootContext context) {
    return EventHooks.getEntityLootEnchantmentLevel(enchantment, level, context);
  }
}
