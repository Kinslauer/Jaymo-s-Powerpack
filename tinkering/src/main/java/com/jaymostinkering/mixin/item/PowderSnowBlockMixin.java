package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.PowderSnowBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lets {@link IItemExtension} boots walk on powder snow */
@Mixin(PowderSnowBlock.class)
public abstract class PowderSnowBlockMixin {
  @ModifyReturnValue(method = "canEntityWalkOnPowderSnow", at = @At("RETURN"))
  private static boolean jaymostinkering$walkOnSnow(boolean original, Entity entity) {
    if (!original && entity instanceof LivingEntity living) {
      ItemStack boots = living.getItemBySlot(EquipmentSlot.FEET);
      return boots.getItem() instanceof IItemExtension extension && extension.canWalkOnPowderedSnow(boots, living);
    }
    return original;
  }
}
