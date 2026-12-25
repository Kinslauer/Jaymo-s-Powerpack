package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.CommonHooks;
import com.jaymostinkering.neo.common.extensions.IItemExtension;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets {@link IItemExtension} items have enchantments for gameplay that aren't on the stack */
@Mixin(EnchantmentHelper.class)
public abstract class EnchantmentHelperMixin {
  @Inject(method = "getItemEnchantmentLevel", at = @At("HEAD"), cancellable = true)
  private static void jaymostinkering$level(Holder<Enchantment> enchantment, ItemInstance piece, CallbackInfoReturnable<Integer> cir) {
    if (piece instanceof ItemStack stack && stack.getItem() instanceof IItemExtension extension) {
      cir.setReturnValue(extension.getEnchantmentLevel(stack, enchantment));
    }
  }

  @WrapOperation(method = "runIterationOnItem(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/enchantment/EnchantmentHelper$EnchantmentVisitor;)V",
    at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getOrDefault(Lnet/minecraft/core/component/DataComponentType;Ljava/lang/Object;)Ljava/lang/Object;"))
  private static Object jaymostinkering$iterate(ItemStack stack, DataComponentType<?> type, Object fallback, Operation<Object> original) {
    ItemEnchantments all = jaymostinkering$all(stack);
    return all != null ? all : original.call(stack, type, fallback);
  }

  @WrapOperation(method = "runIterationOnItem(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/enchantment/EnchantmentHelper$EnchantmentInSlotVisitor;)V",
    at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;"))
  private static Object jaymostinkering$iterateInSlot(ItemStack stack, DataComponentType<?> type, Operation<Object> original) {
    ItemEnchantments all = jaymostinkering$all(stack);
    return all != null ? all : original.call(stack, type);
  }

  /** Enchantments from the item, or null if it is an ordinary one or no world is loaded to look them up in */
  @Nullable
  @Unique
  private static ItemEnchantments jaymostinkering$all(ItemStack stack) {
    if (stack.getItem() instanceof IItemExtension extension) {
      HolderLookup.RegistryLookup<Enchantment> lookup = CommonHooks.enchantments();
      if (lookup != null) {
        return extension.getAllEnchantments(stack, lookup);
      }
    }
    return null;
  }
}
