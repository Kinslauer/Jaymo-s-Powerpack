package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.event.EventHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.EnchantedCountIncreaseFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Posts NeoForge's enchanted entity loot event where a loot table adds drops by the killer's enchantment level
 * (looting). Vanilla only looks when something living made the kill; the event is also posted with a level of 0 when
 * nothing did, so a kill by a lasting effect can still count as looted.
 */
@Mixin(EnchantedCountIncreaseFunction.class)
public abstract class EnchantedCountIncreaseMixin {
  @Shadow
  @Final
  private Holder<Enchantment> enchantment;
  @Shadow
  @Final
  private Holder<ContextFloatProvider> count;
  @Shadow
  @Final
  private int limit;

  @WrapOperation(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;getEnchantmentLevel(Lnet/minecraft/core/Holder;Lnet/minecraft/world/entity/LivingEntity;)I"))
  private int jaymostinkering$entityLootEvent(Holder<Enchantment> enchantment, LivingEntity attacker, Operation<Integer> original, @Local(argsOnly = true) LootContext context) {
    return EventHooks.getEntityLootEnchantmentLevel(enchantment, original.call(enchantment, attacker), context);
  }

  @Inject(method = "run", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$noLivingKiller(ItemStack stack, LootContext context, CallbackInfoReturnable<ItemStack> cir) {
    if (!(context.getOptional(LootContextParams.ATTACKING_ENTITY) instanceof LivingEntity)) {
      int level = EventHooks.getEntityLootEnchantmentLevel(enchantment, 0, context);
      if (level > 0) {
        stack.grow(Math.round(level * count.value().getFloat(context)));
        if (limit > 0) {
          stack.limitSize(limit);
        }
        cir.setReturnValue(stack);
      }
    }
  }
}
