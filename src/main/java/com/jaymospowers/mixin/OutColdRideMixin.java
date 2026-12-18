package com.jaymospowers.mixin;

import com.jaymospowers.core.wounds.Downed;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Out cold over a carrier's shoulder ({@code WakeUp}'s carry in rides the carrier), sneak gets nobody off: it's the hidden
 * way of coming round sooner ({@code CarriedOut}), not a climb down. Both sides, so the client doesn't step off alone.
 */
@Mixin(Player.class)
abstract class OutColdRideMixin {
	@Inject(method = "wantsToStopRiding", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$outColdStays(CallbackInfoReturnable<Boolean> cir) {
		Player self = (Player) (Object) this;
		if (self.isPassenger() && self.hasAttached(Downed.KNOCKED)) {
			cir.setReturnValue(false);
		}
	}
}
