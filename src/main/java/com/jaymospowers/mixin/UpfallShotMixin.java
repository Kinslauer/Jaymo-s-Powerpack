package com.jaymospowers.mixin;

import com.jaymospowers.power.zfighter.incursion.Upfall;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Under a falling world, arrows and thrown things fly flatter ({@link Upfall#shotDrop}). */
@Mixin(Entity.class)
abstract class UpfallShotMixin {
	@Inject(method = "getGravity", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$flatter(CallbackInfoReturnable<Double> cir) {
		if ((Object) this instanceof Projectile shot && cir.getReturnValueD() > 0.0) {
			double share = Upfall.shotDrop(shot.level(), shot.getY());
			if (share < 1.0) {
				cir.setReturnValue(cir.getReturnValueD() * share);
			}
		}
	}
}
