package com.jaymospowers.mixin.holddroptothrow;

import com.jaymospowers.armory.WeaponThrowGate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hold Drop to Throw KKP (optional, shipped unchanged): a soft thing thrown with a held Q (a slimeball, a feather, a
 * slime block) lands no blow, so it neither hurts nor angers whoever it hits (Dege, a clip, 2026-12-12: a thrown
 * slimeball aggroed a whole camp). Only {@link WeaponThrowGate#hurts} things do. A throw whose item can't be told is
 * left as KKP has it.
 */
@Mixin(LivingEntity.class)
abstract class HoldDropSoftHitMixin {
	@Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$softThrowHarmless(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
		Entity thrown = source.getDirectEntity();
		// (KKP's classes only, so WeaponThrowGate, which needs KKP, loads only where KKP is)
		if (thrown == null || !thrown.getClass().getName().startsWith("dev.kkp.")) {
			return;
		}
		ItemStack item = WeaponThrowGate.thrownItem(thrown);
		if (!item.isEmpty() && !WeaponThrowGate.hurts(item)) {
			cir.setReturnValue(false);
		}
	}
}
