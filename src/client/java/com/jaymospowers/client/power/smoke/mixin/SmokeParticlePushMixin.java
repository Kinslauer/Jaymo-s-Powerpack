package com.jaymospowers.client.power.smoke.mixin;

import com.jaymospowers.client.power.smoke.SmokeParticlePush;
import com.jaymospowers.client.power.zfighter.incursion.RisingDrops;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleGroup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After each particle ticks: smoke near a mover is pushed aside ({@link SmokeParticlePush}), and under a falling world rain goes up ({@link RisingDrops}). */
@Mixin(ParticleGroup.class)
abstract class SmokeParticlePushMixin {
	@Inject(method = "tickParticle", at = @At("TAIL"))
	private void jaymospowers$push(Particle particle, CallbackInfo ci) {
		SmokeParticlePush.push(particle);
		RisingDrops.turn(particle);
	}
}
