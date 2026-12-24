package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Asks {@link IItemExtension} items about being used, worn and glided with */
@Mixin(LivingEntity.class)
public abstract class LivingEntityItemMixin {
  @Shadow
  protected ItemStack useItem;

  @Shadow
  protected int useItemRemaining;

  @Shadow
  protected int fallFlyTicks;

  @Shadow
  public abstract boolean isUsingItem();

  @Shadow
  public abstract ItemStack getItemBySlot(EquipmentSlot slot);

  @Shadow
  protected abstract boolean canUseSlot(EquipmentSlot slot);

  /* Using */

  @WrapOperation(method = "updatingUsingItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;isSameItem(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z"))
  private boolean jaymostinkering$canContinueUsing(ItemStack held, ItemStack using, Operation<Boolean> original) {
    if (!held.isEmpty() && held.getItem() instanceof IItemExtension extension) {
      return extension.canContinueUsing(using, held);
    }
    return original.call(held, using);
  }

  @Inject(method = "stopUsingItem", at = @At("HEAD"))
  private void jaymostinkering$onStopUsing(CallbackInfo ci) {
    if (isUsingItem() && useItem.getItem() instanceof IItemExtension extension) {
      extension.onStopUsing(useItem, (LivingEntity) (Object) this, useItemRemaining);
    }
  }

  /** Attacks from such an item knock a raised shield down for as long as an axe does */
  @ModifyReturnValue(method = "getSecondsToDisableBlocking", at = @At("RETURN"))
  private float jaymostinkering$disableShield(float original) {
    LivingEntity self = (LivingEntity) (Object) this;
    ItemStack weapon = self.getWeaponItem();
    if (original == 0 && weapon.getItem() instanceof IItemExtension extension && extension.canDisableShield(weapon, self)) {
      return 5;
    }
    return original;
  }

  /* Wearing */

  @Inject(method = "getEquipmentSlotForItem", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$equipmentSlot(ItemStack stack, CallbackInfoReturnable<EquipmentSlot> cir) {
    if (stack.getItem() instanceof IItemExtension extension) {
      EquipmentSlot slot = extension.getEquipmentSlot(stack);
      if (slot != null && canUseSlot(slot)) {
        cir.setReturnValue(slot);
      }
    }
  }

  @Inject(method = "canGlideUsing", at = @At("HEAD"), cancellable = true)
  private static void jaymostinkering$canGlide(ItemStack stack, EquipmentSlot slot, CallbackInfoReturnable<Boolean> cir) {
    if (slot == EquipmentSlot.CHEST && stack.getItem() instanceof IItemExtension extension && extension.canElytraFly(stack)) {
      cir.setReturnValue(true);
    }
  }

  @WrapOperation(method = "updateFallFlying", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;canGlide()Z"))
  private boolean jaymostinkering$glideTick(LivingEntity self, Operation<Boolean> original) {
    if (!original.call(self)) {
      return false;
    }
    ItemStack chest = getItemBySlot(EquipmentSlot.CHEST);
    return !(chest.getItem() instanceof IItemExtension extension) || !extension.canElytraFly(chest) || extension.elytraFlightTick(chest, self, fallFlyTicks);
  }
}
