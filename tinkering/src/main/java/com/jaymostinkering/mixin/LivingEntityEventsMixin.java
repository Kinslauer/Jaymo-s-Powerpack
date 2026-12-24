package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.DropCapture;
import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.entity.living.LivingDropsEvent;
import com.jaymostinkering.neo.event.entity.living.LivingExperienceDropEvent;
import com.jaymostinkering.neo.event.entity.living.LivingKnockBackEvent;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Posts the knockback, death drop and death experience events that NeoForge fires from LivingEntity */
@Mixin(LivingEntity.class)
public abstract class LivingEntityEventsMixin {
  @Shadow protected int lastHurtByPlayerMemoryTime;

  @Shadow
  public abstract Player getLastHurtByPlayer();

  /** Lets listeners change or cancel knockback before knockback resistance applies */
  @WrapMethod(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V")
  private void jaymostinkering$knockbackEvent(double power, double xd, double zd, DamageSource source, float damage, boolean comesFromEffect, Operation<Void> original) {
    LivingKnockBackEvent event = NeoForge.EVENT_BUS.post(new LivingKnockBackEvent((LivingEntity) (Object) this, (float) power, xd, zd));
    if (!event.isCanceled()) {
      original.call((double) event.getStrength(), event.getRatioX(), event.getRatioZ(), source, damage, comesFromEffect);
    }
  }

  /** Holds back every item the death drops, lets listeners change the list, then adds what is left */
  @WrapMethod(method = "dropAllDeathLoot")
  private void jaymostinkering$deathDropsEvent(ServerLevel level, DamageSource source, Operation<Void> original) {
    boolean recentlyHit = lastHurtByPlayerMemoryTime > 0;
    DropCapture.Frame frame = DropCapture.push(false);
    try {
      original.call(level, source);
    } finally {
      DropCapture.pop(frame);
    }
    LivingDropsEvent event = NeoForge.EVENT_BUS.post(new LivingDropsEvent((LivingEntity) (Object) this, source, frame.items, recentlyHit));
    if (!event.isCanceled()) {
      for (ItemEntity item : event.getDrops()) {
        level.addFreshEntity(item);
      }
    }
  }

  /** Lets listeners change the experience a death drops */
  @ModifyArg(method = "dropExperience", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ExperienceOrb;award(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;I)V"), index = 2)
  private int jaymostinkering$experienceDropEvent(int amount) {
    LivingExperienceDropEvent event = NeoForge.EVENT_BUS.post(new LivingExperienceDropEvent((LivingEntity) (Object) this, getLastHurtByPlayer(), amount));
    return event.isCanceled() ? 0 : event.getDroppedExperience();
  }
}
