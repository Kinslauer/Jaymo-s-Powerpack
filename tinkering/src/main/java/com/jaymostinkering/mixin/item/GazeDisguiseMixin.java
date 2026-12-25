package com.jaymostinkering.mixin.item;

import com.jaymostinkering.neo.common.extensions.IItemExtension;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Predicate;

/** Lets {@link IItemExtension} helmets hide a player's gaze from endermen, as a carved pumpkin does */
@Mixin(Enderman.class)
public abstract class GazeDisguiseMixin {
  @WrapOperation(method = "isBeingStaredBy", at = @At(value = "INVOKE", target = "Ljava/util/function/Predicate;test(Ljava/lang/Object;)Z"))
  private boolean jaymostinkering$enderMask(Predicate<Object> notDisguised, Object target, Operation<Boolean> original) {
    if (target instanceof Player player) {
      ItemStack helmet = player.getItemBySlot(EquipmentSlot.HEAD);
      if (helmet.getItem() instanceof IItemExtension extension && extension.isEnderMask(helmet, player)) {
        return false;
      }
    }
    return original.call(notDisguised, target);
  }
}
