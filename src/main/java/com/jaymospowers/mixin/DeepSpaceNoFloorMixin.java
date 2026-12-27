package com.jaymospowers.mixin;

import com.jaymospowers.power.zfighter.SpaceFlight;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Deep space has no bottom to fall out of: nothing out there is hurt or lost for being far down, but a stray shot, which would fly on for ever. */
@Mixin(Entity.class)
abstract class DeepSpaceNoFloorMixin {
	@Inject(method = "checkBelowWorld", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$noFloor(CallbackInfo ci) {
		Entity self = (Entity) (Object) this;
		if (!(self instanceof Projectile) && self.level().dimension() == SpaceFlight.DEEP_SPACE) {
			ci.cancel();
		}
	}
}
