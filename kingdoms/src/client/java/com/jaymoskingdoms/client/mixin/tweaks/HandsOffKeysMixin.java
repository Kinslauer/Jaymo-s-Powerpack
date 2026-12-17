package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.HandsOff;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While a film has the hands ({@link HandsOff}), attack and use read as up and their presses are spent, so nothing that
 * reads them (vanilla, Better Combat's hold-to-attack, Powers' heavies) fires. The films read the real keys through
 * {@link HandsOff#raw}.
 */
@Mixin(KeyMapping.class)
abstract class HandsOffKeysMixin {
	@Shadow
	private int clickCount;

	@Inject(method = "isDown", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$handsOffDown(CallbackInfoReturnable<Boolean> cir) {
		if (this.jaymoskingdoms$gated()) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "consumeClick", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$handsOffClick(CallbackInfoReturnable<Boolean> cir) {
		if (this.jaymoskingdoms$gated()) {
			// (spent, not saved for after)
			this.clickCount = 0;
			cir.setReturnValue(false);
		}
	}

	private boolean jaymoskingdoms$gated() {
		KeyMapping self = (KeyMapping)(Object)this;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft == null || minecraft.options == null || self != minecraft.options.keyAttack && self != minecraft.options.keyUse) {
			return false;
		}
		return HandsOff.off();
	}
}
