package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Force;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: our Blockbench models play the clip a case asks for. */
@Pseudo
@Mixin(targets = {"com.jaymospowers.client.bb.BbModel", "com.jaymoskingdoms.client.bb.BbModel", "com.jaymoskitchen.client.bb.BbModel"}, remap = false)
abstract class ForcedBlockbenchMixin {
	@Inject(method = "play(Ljava/lang/String;FF)V", at = @At("HEAD"), cancellable = true, require = 0)
	private void flesh$play(final String anim, final float seconds, final float weight, final CallbackInfo ci) {
		if (Force.blockbench(this)) {
			ci.cancel();
		}
	}
}
