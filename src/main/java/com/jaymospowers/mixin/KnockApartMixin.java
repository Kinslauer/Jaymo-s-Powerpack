package com.jaymospowers.mixin;

import com.jaymospowers.core.Dismember;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A knock on one of the undead may take a limb off it in place of throwing it back ({@link Dismember#knockedApart});
 * and one just thrown back by a heavy blow isn't knocked back again for a while ({@code ComboClashCompat#steady}). */
@Mixin(LivingEntity.class)
abstract class KnockApartMixin {
	@Inject(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$knockApart(double power, double xd, double zd, DamageSource source, float damage, boolean comesFromEffect,
		CallbackInfo ci) {
		if (Dismember.knockedApart((LivingEntity)(Object)this, power, xd, zd, source)
			|| com.jaymospowers.compat.ComboClashCompat.steady((LivingEntity)(Object)this)) {
			ci.cancel();
		}
	}

	/** (Andy, 2026-12-08) anything knocked back that slams into a wall soon after bangs on it ({@code combat.WallBang}). */
	@Inject(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("RETURN"))
	private void jaymospowers$wallBang(double power, double xd, double zd, DamageSource source, float damage, boolean comesFromEffect,
		CallbackInfo ci) {
		if (power > 0.0 && !((LivingEntity)(Object)this).level().isClientSide()) {
			com.jaymospowers.combat.WallBang.knocked((LivingEntity)(Object)this, source == null ? null : source.getEntity());
		}
	}
}
