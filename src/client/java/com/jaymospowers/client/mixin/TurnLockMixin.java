package com.jaymospowers.client.mixin;

import com.jaymospowers.client.combat.TurnLockClient;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** From the hammer slam's hop to its blow, the mouse can't turn you (TurnLockClient). */
@Mixin(Entity.class)
abstract class TurnLockMixin {
	@Inject(method = "turn", at = @At("HEAD"))
	private void jaymospowers$keepFacing(double xo, double yo, CallbackInfo ci) {
		TurnLockClient.before((Entity)(Object)this);
	}

	@Inject(method = "turn", at = @At("TAIL"))
	private void jaymospowers$putFacingBack(double xo, double yo, CallbackInfo ci) {
		TurnLockClient.after((Entity)(Object)this);
	}
}
