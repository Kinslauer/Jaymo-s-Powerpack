package com.jaymostinkering.neo.common;

import java.util.List;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import java.util.Set;

/** The cures vanilla effects have, as NeoForge's EffectCures. Drinking milk and a totem saving a life both use {@link #MILK}. */
public final class EffectCures {
  private EffectCures() {}

  public static final EffectCure MILK = EffectCure.get("milk");
  public static final EffectCure HONEY = EffectCure.get("honey");
  public static final EffectCure PROTECTED_BY_TOTEM = EffectCure.get("protected_by_totem");
  public static final Set<EffectCure> DEFAULT_CURES = Set.of(MILK, PROTECTED_BY_TOTEM);

  /** The cure an item stands for: milk and honey have their own, any other item is a cure named after it */
  public static EffectCure forItem(ItemStack stack) {
    if (stack.is(Items.MILK_BUCKET)) {
      return MILK;
    }
    if (stack.is(Items.HONEY_BOTTLE)) {
      return HONEY;
    }
    return EffectCure.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
  }

  /** Whether the entity has an effect this cure ends */
  public static boolean canCure(LivingEntity entity, EffectCure cure) {
    return entity.getActiveEffects().stream().anyMatch(effect -> effect.getCures().contains(cure));
  }

  /** Ends every effect on the entity that this cure ends, true if any ended */
  public static boolean cure(LivingEntity entity, EffectCure cure) {
    List<MobEffectInstance> curable = entity.getActiveEffects().stream().filter(effect -> effect.getCures().contains(cure)).toList();
    boolean removed = false;
    for (MobEffectInstance effect : curable) {
      removed |= entity.removeEffect(effect.getEffect());
    }
    return removed;
  }
}
