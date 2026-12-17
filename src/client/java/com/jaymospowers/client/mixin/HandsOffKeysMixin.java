package com.jaymospowers.client.mixin;

import com.jaymospowers.client.HandsOff;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a scene or someone else has the hands ({@link HandsOff}), attack and use read as up and their presses are spent,
 * so nothing that reads them (vanilla, Better Combat's hold-to-attack, our heavies, bashes and guards) fires. A key the
 * scene keeps ({@link HandsOff#keeps}) stays live.
 */
@Mixin(KeyMapping.class)
abstract class HandsOffKeysMixin {
	@Shadow
	private int clickCount;

	@Inject(method = "isDown", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$handsOffDown(CallbackInfoReturnable<Boolean> cir) {
		if (this.jaymospowers$gated()) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "consumeClick", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$handsOffClick(CallbackInfoReturnable<Boolean> cir) {
		if (this.jaymospowers$gated()) {
			// (spent, not saved for after)
			this.clickCount = 0;
			cir.setReturnValue(false);
		}
	}

	private boolean jaymospowers$gated() {
		KeyMapping self = (KeyMapping)(Object)this;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft == null || minecraft.options == null || self != minecraft.options.keyAttack && self != minecraft.options.keyUse) {
			return false;
		}
		return HandsOff.off() && !HandsOff.keeps(self);
	}
}
