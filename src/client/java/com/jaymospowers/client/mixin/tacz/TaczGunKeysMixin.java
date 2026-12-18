package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.GunKeys;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sneak + a power key the gun has taken is the power's ({@link GunKeys}): TaCZ's key event for that press reads as no
 * press at all, so neither TaCZ (reload, fire mode, melee, zoom, attachments) nor Overhaul's magazine picker acts on it.
 */
@Pseudo
@Mixin(targets = "cn.sh1rocu.tacz.api.event.InputEvent$Key", remap = false)
abstract class TaczGunKeysMixin {
	@Shadow(remap = false)
	private int key;
	@Shadow(remap = false)
	private int scanCode;

	@Inject(method = "getAction", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
	private void jaymospowers$powerPress(CallbackInfoReturnable<Integer> cir) {
		if (cir.getReturnValueI() == 1 && GunKeys.holdsBackTacz(this.key, this.scanCode)) {
			cir.setReturnValue(-1);
		}
	}
}
