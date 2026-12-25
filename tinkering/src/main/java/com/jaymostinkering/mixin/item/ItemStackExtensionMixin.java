package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Asks an {@link IItemExtension} item about its stack's size, durability, rarity, attributes and loading */
@Mixin(ItemStack.class)
public abstract class ItemStackExtensionMixin implements ItemInstance {
  @Shadow
  public abstract Item getItem();

  @Shadow
  public abstract int getMaxDamage();

  @Unique
  private ItemStack jaymostinkering$self() {
    return (ItemStack) (Object) this;
  }

  @Unique
  @Nullable
  private IItemExtension jaymostinkering$extension() {
    return getItem() instanceof IItemExtension extension ? extension : null;
  }

  /** Vanilla leaves this to ItemInstance, which only reads the component */
  @Override
  public int getMaxStackSize() {
    IItemExtension extension = jaymostinkering$extension();
    return extension != null ? extension.getMaxStackSize(jaymostinkering$self()) : ItemInstance.super.getMaxStackSize();
  }

  /* Durability */

  @Inject(method = "isDamageableItem", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$isDamageable(CallbackInfoReturnable<Boolean> cir) {
    IItemExtension extension = jaymostinkering$extension();
    if (extension != null) {
      cir.setReturnValue(extension.canBeDepleted() && !jaymostinkering$self().has(DataComponents.UNBREAKABLE));
    }
  }

  @Inject(method = "getDamageValue", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$getDamage(CallbackInfoReturnable<Integer> cir) {
    IItemExtension extension = jaymostinkering$extension();
    if (extension != null) {
      cir.setReturnValue(Mth.clamp(extension.getDamage(jaymostinkering$self()), 0, getMaxDamage()));
    }
  }

  @Inject(method = "setDamageValue", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$setDamage(int value, CallbackInfo ci) {
    IItemExtension extension = jaymostinkering$extension();
    if (extension != null) {
      extension.setDamage(jaymostinkering$self(), Mth.clamp(value, 0, getMaxDamage()));
      ci.cancel();
    }
  }

  @Inject(method = "getMaxDamage", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$getMaxDamage(CallbackInfoReturnable<Integer> cir) {
    IItemExtension extension = jaymostinkering$extension();
    if (extension != null) {
      cir.setReturnValue(extension.getMaxDamage(jaymostinkering$self()));
    }
  }

  @Inject(method = "hurtAndBreak(ILnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;)V", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$hurtByHolder(int amount, LivingEntity owner, EquipmentSlot slot, CallbackInfo ci) {
    IItemExtension extension = jaymostinkering$extension();
    if (extension != null && !owner.level().isClientSide()) {
      ItemStack self = jaymostinkering$self();
      if (extension.damageItem(self, amount, owner, () -> owner.onEquippedItemBroken(self, slot))) {
        ci.cancel();
      }
    }
  }

  @Inject(method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/server/level/ServerPlayer;Ljava/util/function/Consumer;)V", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$hurt(int amount, ServerLevel level, @Nullable ServerPlayer player, Consumer<ItemStack> onBreak, CallbackInfo ci) {
    IItemExtension extension = jaymostinkering$extension();
    if (extension != null) {
      ItemStack self = jaymostinkering$self();
      if (extension.damageItem(self, amount, player, () -> onBreak.accept(self))) {
        ci.cancel();
      }
    }
  }

  @Inject(method = "hurtWithoutBreaking", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$hurtWithoutBreaking(int amount, Player player, CallbackInfo ci) {
    IItemExtension extension = jaymostinkering$extension();
    if (extension != null && player instanceof ServerPlayer && extension.damageItem(jaymostinkering$self(), amount, player, () -> {})) {
      ci.cancel();
    }
  }

  @ModifyReturnValue(method = "canBeHurtBy", at = @At("RETURN"))
  private boolean jaymostinkering$canBeHurtBy(boolean original, DamageSource source) {
    IItemExtension extension = jaymostinkering$extension();
    return original && (extension == null || extension.canBeHurtBy(jaymostinkering$self(), source));
  }

  /* Attributes */

  @Inject(method = "forEachModifier(Lnet/minecraft/world/entity/EquipmentSlot;Ljava/util/function/BiConsumer;)V", at = @At("TAIL"))
  private void jaymostinkering$attributes(EquipmentSlot slot, BiConsumer<Holder<Attribute>, AttributeModifier> consumer, CallbackInfo ci) {
    IItemExtension extension = jaymostinkering$extension();
    if (extension != null) {
      extension.getAttributeModifiers(slot, jaymostinkering$self()).forEach(consumer);
    }
  }

  // The tooltip's version, by slot group, is left alone: TC writes its own attribute lines

  /* Display */

  @Inject(method = "getRarity", at = @At("HEAD"), cancellable = true)
  private void jaymostinkering$rarity(CallbackInfoReturnable<Rarity> cir) {
    IItemExtension extension = jaymostinkering$extension();
    Rarity rarity = extension == null ? null : extension.getRarity(jaymostinkering$self());
    if (rarity != null) {
      cir.setReturnValue(rarity);
    }
  }

  /* Loading */

  /** Only codecs, and copies of templates they made, build stacks with a patch */
  @Inject(method = "<init>(Lnet/minecraft/core/Holder;ILnet/minecraft/core/component/DataComponentPatch;)V", at = @At("TAIL"))
  private void jaymostinkering$verifyAfterLoad(Holder<Item> item, int count, DataComponentPatch components, CallbackInfo ci) {
    if (item.value() instanceof IItemExtension extension) {
      extension.verifyComponentsAfterLoad(jaymostinkering$self());
    }
  }
}
