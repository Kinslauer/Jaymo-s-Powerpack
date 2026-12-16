package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.form.BackLegs;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (Andy's nanite suit pick x3) Currents don't carry a host whose back legs are out and stabbed into the ground (or holding
 * them on a wall): the legs brace against the flow.
 */
@Mixin(Player.class)
public abstract class BackLegsCurrentMixin {
	@Inject(method = "isPushedByFluid", at = @At("HEAD"), cancellable = true)
	private void nanotech$braced(final CallbackInfoReturnable<Boolean> cir) {
		final Player self = (Player) (Object) this;
		if (BackLegs.out(self) && (self.onGround() || BackLegs.hanging(self))) {
			cir.setReturnValue(false);
		}
	}
}
