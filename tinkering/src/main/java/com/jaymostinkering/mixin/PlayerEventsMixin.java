package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.NeoForge;
import com.jaymostinkering.neo.event.entity.living.LivingDamageEvent;
import com.jaymostinkering.neo.event.entity.living.LivingGetProjectileEvent;
import com.jaymostinkering.neo.event.entity.living.LivingHurtEvent;
import com.jaymostinkering.neo.event.entity.player.PlayerEvent;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Posts, for players, the events from methods players override: hurt and damage, ammunition and break speed */
@Mixin(Player.class)
public abstract class PlayerEventsMixin {
  @Inject(method = "actuallyHurt", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;getDamageAfterArmorAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F"), cancellable = true)
  private void jaymostinkering$hurtEvent(ServerLevel level, DamageSource source, float original, CallbackInfo ci, @Local(argsOnly = true) LocalFloatRef damage) {
    LivingHurtEvent event = NeoForge.EVENT_BUS.post(new LivingHurtEvent((Player) (Object) this, source, damage.get()));
    if (event.isCanceled() || event.getAmount() <= 0) {
      ci.cancel();
    } else {
      damage.set(event.getAmount());
    }
  }

  @Inject(method = "actuallyHurt", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;setAbsorptionAmount(F)V", ordinal = 0, shift = At.Shift.AFTER))
  private void jaymostinkering$damageEvent(ServerLevel level, DamageSource source, float original, CallbackInfo ci, @Local(argsOnly = true) LocalFloatRef damage) {
    LivingDamageEvent event = NeoForge.EVENT_BUS.post(new LivingDamageEvent((Player) (Object) this, source, damage.get()));
    damage.set(event.isCanceled() ? 0 : event.getAmount());
  }

  @ModifyReturnValue(method = "getProjectile", at = @At("RETURN"))
  private ItemStack jaymostinkering$projectileEvent(ItemStack original, ItemStack weapon) {
    return NeoForge.EVENT_BUS.post(new LivingGetProjectileEvent((Player) (Object) this, weapon, original)).getProjectileItemStack();
  }

  /** NeoForge's break speed event; cancelling makes the block unbreakable for now */
  @ModifyReturnValue(method = "getDestroySpeed", at = @At("RETURN"))
  private float jaymostinkering$breakSpeedEvent(float original, BlockState state) {
    PlayerEvent.BreakSpeed event = NeoForge.EVENT_BUS.post(new PlayerEvent.BreakSpeed((Player) (Object) this, state, original, null));
    return event.isCanceled() ? -1 : event.getNewSpeed();
  }
}
