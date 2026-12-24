package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.entity.living.LivingAttackEvent;
import com.jaymostinkering.neo.event.entity.living.LivingDamageEvent;
import com.jaymostinkering.neo.event.entity.living.LivingEntityUseItemEvent;
import com.jaymostinkering.neo.event.entity.living.LivingEquipmentChangeEvent;
import com.jaymostinkering.neo.event.entity.living.LivingEvent.LivingJumpEvent;
import com.jaymostinkering.neo.event.entity.living.LivingEvent.LivingTickEvent;
import com.jaymostinkering.neo.event.entity.living.LivingEvent.LivingVisibilityEvent;
import com.jaymostinkering.neo.event.entity.living.LivingFallEvent;
import com.jaymostinkering.neo.event.entity.living.LivingGetProjectileEvent;
import com.jaymostinkering.neo.event.entity.living.LivingHurtEvent;
import com.jaymostinkering.neo.event.entity.living.LivingShieldBlockEvent;
import com.jaymostinkering.neo.event.entity.living.MobEffectEvent;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalDoubleRef;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * Posts the living entity events NeoForge (and, for the damage steps Tinkers' Construct still listens to, Forge) fires
 * from LivingEntity: attacks, hurt and damage, shield blocks, ticks, jumps, falls, visibility, effects, finished item
 * use, ammunition and equipment changes. {@code PlayerEventsMixin} covers the methods players override.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityCombatEventsMixin {
  @Shadow @Final private Map<Holder<MobEffect>, MobEffectInstance> activeEffects;

  @Shadow
  public abstract ItemStack getItemBySlot(EquipmentSlot slot);

  @Shadow
  protected abstract boolean equipmentHasChanged(ItemStack previous, ItemStack current);

  @Shadow
  public abstract int getUseItemRemainingTicks();

  @Shadow
  protected ItemStack useItem;

  @Shadow
  public abstract InteractionHand getUsedItemHand();

  @Unique
  private LivingEntity jaymostinkering$self() {
    return (LivingEntity) (Object) this;
  }

  /* Damage */

  @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$attackEvent(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
    if (NeoForge.EVENT_BUS.post(new LivingAttackEvent(jaymostinkering$self(), source, damage)).isCanceled()) {
      cir.setReturnValue(false);
    }
  }

  @Inject(method = "actuallyHurt", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getDamageAfterArmorAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F"), cancellable = true)
  private void jaymostinkering$hurtEvent(ServerLevel level, DamageSource source, float original, CallbackInfo ci, @Local(argsOnly = true) LocalFloatRef damage) {
    LivingHurtEvent event = NeoForge.EVENT_BUS.post(new LivingHurtEvent(jaymostinkering$self(), source, damage.get()));
    if (event.isCanceled() || event.getAmount() <= 0) {
      ci.cancel();
    } else {
      damage.set(event.getAmount());
    }
  }

  @Inject(method = "actuallyHurt", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;setAbsorptionAmount(F)V", ordinal = 0, shift = At.Shift.AFTER))
  private void jaymostinkering$damageEvent(ServerLevel level, DamageSource source, float original, CallbackInfo ci, @Local(argsOnly = true) LocalFloatRef damage) {
    LivingDamageEvent event = NeoForge.EVENT_BUS.post(new LivingDamageEvent(jaymostinkering$self(), source, damage.get()));
    damage.set(event.isCanceled() ? 0 : event.getAmount());
  }

  /* Shields */

  @WrapOperation(method = "applyItemBlocking", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/component/BlocksAttacks;resolveBlockedDamage(Lnet/minecraft/world/damagesource/DamageSource;FD)F"))
  private float jaymostinkering$shieldBlockEvent(BlocksAttacks blocksAttacks, DamageSource source, float damage, double angle, Operation<Float> original, @Share("shieldEvent") LocalRef<LivingShieldBlockEvent> shared) {
    float blocked = original.call(blocksAttacks, source, damage, angle);
    LivingShieldBlockEvent event = NeoForge.EVENT_BUS.post(new LivingShieldBlockEvent(jaymostinkering$self(), source, damage, blocked, blocked > 0));
    shared.set(event);
    return event.isCanceled() || !event.getBlocked() ? 0 : event.getBlockedDamage();
  }

  @WrapOperation(method = "applyItemBlocking", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/component/BlocksAttacks;hurtBlockingItem(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/InteractionHand;F)V"))
  private void jaymostinkering$shieldDamage(BlocksAttacks blocksAttacks, Level level, ItemStack stack, LivingEntity entity, InteractionHand hand, float damage, Operation<Void> original, @Share("shieldEvent") LocalRef<LivingShieldBlockEvent> shared) {
    LivingShieldBlockEvent event = shared.get();
    float shieldDamage = event == null ? damage : event.isCanceled() ? 0 : event.shieldDamage();
    if (shieldDamage > 0) {
      original.call(blocksAttacks, level, stack, entity, hand, shieldDamage);
    }
  }

  /* Movement */

  @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$tickEvent(CallbackInfo ci) {
    if (NeoForge.EVENT_BUS.post(new LivingTickEvent(jaymostinkering$self())).isCanceled()) {
      ci.cancel();
    }
  }

  @Inject(method = "jumpFromGround", at = @At("RETURN"))
  private void jaymostinkering$jumpEvent(CallbackInfo ci) {
    NeoForge.EVENT_BUS.post(new LivingJumpEvent(jaymostinkering$self()));
  }

  @Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$fallEvent(double fallDistance, float damageModifier, DamageSource source, CallbackInfoReturnable<Boolean> cir, @Local(argsOnly = true) LocalDoubleRef distance, @Local(argsOnly = true) LocalFloatRef multiplier) {
    LivingFallEvent event = NeoForge.EVENT_BUS.post(new LivingFallEvent(jaymostinkering$self(), fallDistance, damageModifier));
    if (event.isCanceled()) {
      cir.setReturnValue(false);
    } else {
      distance.set(event.getDistance());
      multiplier.set(event.getDamageMultiplier());
    }
  }

  @ModifyReturnValue(method = "getVisibilityPercent", at = @At("RETURN"))
  private double jaymostinkering$visibilityEvent(double original, ServerLevel level, @Nullable Entity lookingEntity) {
    return NeoForge.EVENT_BUS.post(new LivingVisibilityEvent(jaymostinkering$self(), lookingEntity, original)).getVisibilityModifier();
  }

  /* Effects */

  @WrapOperation(method = {"addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z", "forceAddEffect"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;canBeAffected(Lnet/minecraft/world/effect/MobEffectInstance;)Z"))
  private boolean jaymostinkering$effectApplicableEvent(LivingEntity entity, MobEffectInstance effect, Operation<Boolean> original, @Local(argsOnly = true) @Nullable Entity source) {
    MobEffectEvent.Applicable event = NeoForge.EVENT_BUS.post(new MobEffectEvent.Applicable(entity, effect, source));
    boolean applies = switch (event.getResult()) {
      case APPLY -> true;
      case DO_NOT_APPLY -> false;
      case DEFAULT -> original.call(entity, effect);
    };
    if (applies) {
      NeoForge.EVENT_BUS.post(new MobEffectEvent.Added(entity, activeEffects.get(effect.getEffect()), effect, source));
    }
    return applies;
  }

  @Inject(method = "removeEffect", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$effectRemoveEvent(Holder<MobEffect> effect, CallbackInfoReturnable<Boolean> cir) {
    if (activeEffects.containsKey(effect) && NeoForge.EVENT_BUS.post(new MobEffectEvent.Remove(jaymostinkering$self(), effect, null)).isCanceled()) {
      cir.setReturnValue(false);
    }
  }

  /* Items */

  @WrapOperation(method = "completeUsingItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;finishUsingItem(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;"))
  private ItemStack jaymostinkering$finishUsingEvent(ItemStack stack, Level level, LivingEntity entity, Operation<ItemStack> original) {
    ItemStack used = stack.copy();
    int remaining = getUseItemRemainingTicks();
    ItemStack result = original.call(stack, level, entity);
    return NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(entity, used, remaining, result)).getResultStack();
  }

  @ModifyReturnValue(method = "getProjectile", at = @At("RETURN"))
  private ItemStack jaymostinkering$projectileEvent(ItemStack original, ItemStack weapon) {
    return NeoForge.EVENT_BUS.post(new LivingGetProjectileEvent(jaymostinkering$self(), weapon, original)).getProjectileItemStack();
  }

  @Inject(method = "collectEquipmentChanges", at = @At("HEAD"))
  private void jaymostinkering$equipmentChangeEvent(Map<EquipmentSlot, ItemStack> lastEquipmentItems, CallbackInfoReturnable<Map<EquipmentSlot, ItemStack>> cir) {
    for (EquipmentSlot slot : EquipmentSlot.VALUES) {
      ItemStack previous = lastEquipmentItems.get(slot);
      ItemStack current = getItemBySlot(slot);
      if (equipmentHasChanged(previous, current)) {
        NeoForge.EVENT_BUS.post(new LivingEquipmentChangeEvent(jaymostinkering$self(), slot, previous, current));
      }
    }
  }
}
