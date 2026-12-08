package com.jaymoskingdoms.client.mixin.icyhorses;

import com.jaymoskingdoms.equestrian.Equestrian;
import icy.betterhorses.net.client.render.BhHorseRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feeds Kingdoms' active riding gait (Halt/Walk/Trot/Canter/Gallop = 0..4) into Icy's horse animation state
 * so Icy's sculpted breed models animate the exact gait the rider chose on the scroll wheel.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.client.render.BhEquineGait", remap = false)
abstract class IcyGaitAnimMixin {
	@Inject(method = "sense(Lnet/minecraft/world/entity/Entity;Licy/betterhorses/net/client/render/BhHorseRenderState;)V",
		at = @At("HEAD"), require = 0)
	private void jaymoskingdoms$applyKingdomsGait(Entity entity, BhHorseRenderState state, CallbackInfo ci) {
		if (entity instanceof AbstractHorse horse && Equestrian.covered(horse)
			&& horse.getControllingPassenger() instanceof LivingEntity controller) {
			state.gear = Equestrian.gaitFor(horse, controller).ordinal();
		}
	}
}
