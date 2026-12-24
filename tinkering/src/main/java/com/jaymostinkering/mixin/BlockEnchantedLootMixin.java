package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.event.EventHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.ApplyBonusCount;
import net.minecraft.world.level.storage.loot.predicates.BonusLevelTableCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Posts NeoForge's enchanted block loot event where loot tables read the tool's enchantment level (fortune) */
@Mixin({ApplyBonusCount.class, BonusLevelTableCondition.class})
public abstract class BlockEnchantedLootMixin {
  @WrapOperation(method = {"run", "test"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;getItemEnchantmentLevel(Lnet/minecraft/core/Holder;Lnet/minecraft/world/item/ItemInstance;)I"))
  private int jaymostinkering$blockLootEvent(Holder<Enchantment> enchantment, ItemInstance tool, Operation<Integer> original, @Local(argsOnly = true) LootContext context) {
    return EventHooks.getBlockLootEnchantmentLevel(tool, enchantment, original.call(enchantment, tool), context);
  }
}
