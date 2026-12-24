package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.enchanting.EnchantedEntityLootEvent;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.functions.EnchantedCountIncreaseFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceWithEnchantedBonusCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Posts NeoForge's enchanted entity loot event where loot tables read the killer's enchantment level (looting) */
@Mixin({EnchantedCountIncreaseFunction.class, LootItemRandomChanceWithEnchantedBonusCondition.class})
public abstract class EntityEnchantedLootMixin {
  @WrapOperation(method = {"run", "test"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;getEnchantmentLevel(Lnet/minecraft/core/Holder;Lnet/minecraft/world/entity/LivingEntity;)I"))
  private int jaymostinkering$entityLootEvent(Holder<Enchantment> enchantment, LivingEntity attacker, Operation<Integer> original) {
    int level = original.call(enchantment, attacker);
    return NeoForge.EVENT_BUS.post(new EnchantedEntityLootEvent(enchantment, attacker, level)).getEnchantmentLevel();
  }
}
