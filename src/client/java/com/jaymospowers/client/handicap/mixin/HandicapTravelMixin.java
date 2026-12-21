/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb, 0.2.0), mixin/client/LivingEntityMixin.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors. LGPL-3.0-only (src/main/resources/licenses/LICENSE_limb_by_limb).
 * Changed: our package; the keys taken at the head of travel and the jump by a head and tail inject (other mods here inject
 * there too), and no crawl speed cap (our crawl is paced by an attribute).
 */
package com.jaymospowers.client.handicap.mixin;

import com.jaymospowers.client.handicap.HandicapMovement;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client side: where {@code LivingEntity.travel} takes the movement keys and where {@code jumpFromGround} jumps, the local
 * player's missing legs change what vanilla does ({@link HandicapMovement}). Other entities go through untouched.
 */
@Mixin(LivingEntity.class)
abstract class HandicapTravelMixin {
	@ModifyVariable(method = "travel(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), argsOnly = true)
	private Vec3 jaymospowers$handicapKeys(Vec3 input) {
		return HandicapMovement.input((LivingEntity) (Object) this, input);
	}

	@Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$handicapJump(CallbackInfo ci) {
		if (HandicapMovement.refusesJump((LivingEntity) (Object) this)) {
			ci.cancel();
		}
	}

	@Inject(method = "jumpFromGround", at = @At("TAIL"))
	private void jaymospowers$handicapJumpAfter(CallbackInfo ci) {
		HandicapMovement.afterJump((LivingEntity) (Object) this);
	}
}
