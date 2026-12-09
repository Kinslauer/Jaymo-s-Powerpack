package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.look.Dust;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A body made of nanites dying doesn't end in the game's big white puffs: the heap its cubes fell into shrinks away
 * (see CubeCloud) and its last nanites drift off into the air.
 */
@Mixin(LivingEntity.class)
public abstract class DeathPoofMixin {
	@Inject(method = "makePoofParticles", at = @At("HEAD"), cancellable = true)
	private void nanotech$nanitesDriftOff(final CallbackInfo ci) {
		final LivingEntity self = (LivingEntity) (Object) this;
		if (!(self instanceof Player player) || !self.level().isClientSide() || !NanoSettings.enabled || !NanoLook.drawsCubes(player)) {
			return;
		}
		ci.cancel();
		Dust.driftOff(self);
	}
}
