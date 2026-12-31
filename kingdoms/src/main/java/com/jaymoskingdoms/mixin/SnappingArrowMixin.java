package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.tactics.MobAmmo;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An arrow from a skeleton's quiver, stuck in the ground, breaks when a player goes to pick it up ({@link MobAmmo#snaps}). */
@Mixin(AbstractArrow.class)
abstract class SnappingArrowMixin {
	@Inject(method = "tryPickup", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$snapInHand(Player player, CallbackInfoReturnable<Boolean> cir) {
		AbstractArrow self = (AbstractArrow) (Object) this;
		if (MobAmmo.snaps(self)) {
			MobAmmo.snap(self);
			cir.setReturnValue(false);
		}
	}
}
