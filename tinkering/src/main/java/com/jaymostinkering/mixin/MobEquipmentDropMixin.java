package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.entity.living.GetEquipmentDropChanceEvent;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.DropChances;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Posts NeoForge's equipment drop chance event for each slot of a dying mob */
@Mixin(Mob.class)
public abstract class MobEquipmentDropMixin {
  /** Slots set never to drop (chance 0) stay that way, so gear a mod keeps from dropping is never boosted out */
  @WrapOperation(method = "dropCustomDeathLoot", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/DropChances;byEquipment(Lnet/minecraft/world/entity/EquipmentSlot;)F"))
  private float jaymostinkering$dropChanceEvent(DropChances chances, EquipmentSlot slot, Operation<Float> original, @Local(argsOnly = true) DamageSource source) {
    float chance = original.call(chances, slot);
    if (chance == 0.0F) {
      return chance;
    }
    return NeoForge.EVENT_BUS.post(new GetEquipmentDropChanceEvent((Mob) (Object) this, source, slot, chance)).getChance();
  }
}
