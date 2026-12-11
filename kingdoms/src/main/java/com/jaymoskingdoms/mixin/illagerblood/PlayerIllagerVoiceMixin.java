package com.jaymoskingdoms.mixin.illagerblood;

import com.jaymoskingdoms.IllagerBlood;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An illager-born player cries out hurt and dying as an illager does ({@link IllagerBlood#hurtSound}). */
@Mixin(Player.class)
abstract class PlayerIllagerVoiceMixin {
	@Inject(method = "getHurtSound(Lnet/minecraft/world/damagesource/DamageSource;)Lnet/minecraft/sounds/SoundEvent;", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$illagerHurt(DamageSource source, CallbackInfoReturnable<SoundEvent> cir) {
		SoundEvent sound = IllagerBlood.hurtSound((Player)(Object)this);
		if (sound != null) {
			cir.setReturnValue(sound);
		}
	}

	@Inject(method = "getDeathSound()Lnet/minecraft/sounds/SoundEvent;", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$illagerDeath(CallbackInfoReturnable<SoundEvent> cir) {
		SoundEvent sound = IllagerBlood.deathSound((Player)(Object)this);
		if (sound != null) {
			cir.setReturnValue(sound);
		}
	}
}
