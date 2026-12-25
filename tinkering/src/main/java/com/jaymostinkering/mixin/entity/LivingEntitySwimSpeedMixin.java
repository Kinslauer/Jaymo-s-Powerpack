package com.jaymostinkering.mixin.entity;

import com.jaymostinkering.neo.common.NeoForgeMod;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** NeoForge's swim speed attribute: every living entity has it and it scales the push of swimming in water */
@Mixin(LivingEntity.class)
public abstract class LivingEntitySwimSpeedMixin {
  @Inject(method = "createLivingAttributes", at = @At("RETURN"))
  private static void jaymostinkering$addSwimSpeed(CallbackInfoReturnable<AttributeSupplier.Builder> cir) {
    cir.getReturnValue().add(NeoForgeMod.SWIM_SPEED);
  }

  @ModifyArg(method = "travelInWater", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;moveRelative(FLnet/minecraft/world/phys/Vec3;)V"), index = 0)
  private float jaymostinkering$swimSpeed(float speed) {
    return speed * (float) ((LivingEntity) (Object) this).getAttributeValue(NeoForgeMod.SWIM_SPEED);
  }
}
