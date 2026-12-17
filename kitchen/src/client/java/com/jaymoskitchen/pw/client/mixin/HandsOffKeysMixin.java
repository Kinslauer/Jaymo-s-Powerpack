package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.HandsOff;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While the execution camera has the hands ({@link HandsOff}), attack and use read as up and their presses are spent, so
 * nothing that reads them (vanilla, Better Combat's hold-to-attack, the heavies) fires. The latch reads the real keys
 * through {@link HandsOff#raw}.
 */
@Mixin(KeyMapping.class)
abstract class HandsOffKeysMixin {
	@Shadow
	private int clickCount;

	@Inject(method = "isDown", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$handsOffDown(CallbackInfoReturnable<Boolean> cir) {
		if (this.jaymoskitchen$gated()) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "consumeClick", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$handsOffClick(CallbackInfoReturnable<Boolean> cir) {
		if (this.jaymoskitchen$gated()) {
			// (spent, not saved for after)
			this.clickCount = 0;
			cir.setReturnValue(false);
		}
	}

	private boolean jaymoskitchen$gated() {
		KeyMapping self = (KeyMapping)(Object)this;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft == null || minecraft.options == null || self != minecraft.options.keyAttack && self != minecraft.options.keyUse) {
			return false;
		}
		return HandsOff.off();
	}
}
