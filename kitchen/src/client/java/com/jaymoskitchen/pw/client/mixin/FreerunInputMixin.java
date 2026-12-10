package com.jaymoskitchen.pw.client.mixin;

import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While Sneak is held toward a sprint slide (the hold, {@code FreerunClient.slideWindup}), the Sneak bit is kept off so the run goes on. */
@Mixin(KeyboardInput.class)
abstract class FreerunInputMixin extends ClientInput {
	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskitchen$slideWindup(CallbackInfo ci) {
		if (com.jaymoskitchen.pw.client.freerun.FreerunClient.slideWindup()) {
			Input k = this.keyPresses;
			if (k.shift()) {
				this.keyPresses = new Input(k.forward(), k.backward(), k.left(), k.right(), k.jump(), false, k.sprint());
			}
		}
	}
}
