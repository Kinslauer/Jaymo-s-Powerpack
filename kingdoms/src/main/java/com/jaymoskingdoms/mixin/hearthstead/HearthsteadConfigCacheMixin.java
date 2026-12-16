package com.jaymoskingdoms.mixin.hearthstead;

import com.jaymoskingdoms.HearthsteadOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hearthstead (all rights reserved, never edited) opens and parses its options file every time it reads an option,
 * and its village life reads one every tick. Answers from {@link HearthsteadOptions}' kept copy instead, with the same
 * result: the default when the file or the option is missing, else the trimmed value.
 */
@Pseudo
@Mixin(targets = "com.hearthstead.HearthsteadConfig", remap = false)
abstract class HearthsteadConfigCacheMixin {
	@Inject(method = "flag(Ljava/lang/String;Z)Z", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$keptFlag(String key, boolean fallback, CallbackInfoReturnable<Boolean> cir) {
		String v = HearthsteadOptions.get(key);
		cir.setReturnValue(v == null ? fallback : Boolean.parseBoolean(v));
	}

	@Inject(method = "value(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$keptValue(String key, String fallback, CallbackInfoReturnable<String> cir) {
		String v = HearthsteadOptions.get(key);
		cir.setReturnValue(v == null ? fallback : v);
	}
}
