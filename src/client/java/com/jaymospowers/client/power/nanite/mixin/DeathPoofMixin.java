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
	@Inject(method = "tick", at = @At("TAIL"))
	private void nanotech$tagCubes(CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (self.tickCount % 8 != 0 || !self.level().isClientSide()) return;
		Long until = self.getAttached(com.jaymospowers.power.nanite.form.NanoAttachments.DART_MARK);
		if (until == null || until <= self.level().getGameTime() || !NanoSettings.enabled) return;
		if (com.jaymospowers.client.LowEndMode.on() && self.tickCount % 24 != 0) return;
		self.level().addParticle(new net.minecraft.core.particles.ItemParticleOption(net.minecraft.core.particles.ParticleTypes.ITEM,
			net.minecraft.world.item.Items.AMETHYST_SHARD), self.getX(), self.getY(0.75), self.getZ(), 0, 0.01, 0);
	}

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
