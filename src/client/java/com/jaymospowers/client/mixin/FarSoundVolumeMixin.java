package com.jaymospowers.client.mixin;

import com.jaymospowers.client.sound.Blasts;
import com.jaymospowers.client.sound.SoundTuning;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Far blasts, trees and collapses ({@link Blasts.FarSound}) play at the "Far sounds" setting. Their volume is spent on
 * how far they carry (the engine reads volume x 16 as the reach), so their loudness is set here, after.
 */
@Mixin(SoundEngine.class)
abstract class FarSoundVolumeMixin {
	@Inject(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$farLevel(SoundInstance sound, CallbackInfoReturnable<Float> cir) {
		if (sound instanceof Blasts.FarSound) {
			cir.setReturnValue(cir.getReturnValueF() * SoundTuning.far());
		}
	}
}
