package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.server.BackLegsServer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (Andy's nanite suit pick x3) With the back legs out, a knockback is held: the points stab into the ground and you stay
 * put (BackLegsServer#holds). Also where the legs first burst out of a host about to be knocked off an edge (pick x9).
 */
@Mixin(LivingEntity.class)
public abstract class BackLegsBraceMixin {
	@Inject(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("HEAD"), cancellable = true)
	private void nanotech$brace(final double strength, final double x, final double z, final DamageSource source, final float power, final boolean extra,
		final CallbackInfo ci) {
		if (BackLegsServer.holds((LivingEntity) (Object) this, strength, x, z)) {
			ci.cancel();
		}
	}
}
