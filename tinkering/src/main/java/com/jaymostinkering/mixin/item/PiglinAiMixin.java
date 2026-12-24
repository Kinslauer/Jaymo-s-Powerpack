package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lets {@link IItemExtension} armour calm piglins without being in vanilla's tag */
@Mixin(PiglinAi.class)
public abstract class PiglinAiMixin {
  @ModifyReturnValue(method = "isWearingSafeArmor", at = @At("RETURN"))
  private static boolean jaymostinkering$safeArmor(boolean original, LivingEntity wearer) {
    if (!original) {
      for (EquipmentSlot slot : EquipmentSlotGroup.ARMOR) {
        ItemStack stack = wearer.getItemBySlot(slot);
        if (stack.getItem() instanceof IItemExtension extension && extension.makesPiglinsNeutral(stack, wearer)) {
          return true;
        }
      }
    }
    return original;
  }
}
