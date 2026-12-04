package com.jaymoskingdoms.client.mixin.ihg;

import de.immersivehairgrowth.client.HairScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Natural colours only (Andy's pick: no hair spray, natural dyes only; no rainbow hair): Immersive Hair Growth's editor
 * offers its natural swatches even where everything is open (the creator), without its fashion colours or colour picker.
 */
@Mixin(HairScreen.class)
abstract class IhgScreenMixin {
	@Shadow
	@Final
	private static int[] NATURAL;
	@Shadow
	private boolean showPicker;

	@Redirect(method = "init", at = @At(value = "FIELD", target = "Lde/immersivehairgrowth/client/HairScreen;PRESETS:[I"))
	private int[] jaymoskingdoms$natural() {
		return NATURAL;
	}

	@Inject(method = "init", at = @At(value = "FIELD", target = "Lde/immersivehairgrowth/client/HairScreen;showPicker:Z", opcode = 181,
		ordinal = 0, shift = At.Shift.AFTER))
	private void jaymoskingdoms$noPicker(CallbackInfo ci) {
		this.showPicker = false;
	}
}
