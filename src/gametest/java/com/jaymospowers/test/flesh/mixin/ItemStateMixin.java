package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Recorder;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: whatever is submitted in here is an item (its own models too). */
@Mixin(ItemStackRenderState.class)
abstract class ItemStateMixin {
	@Inject(method = "submit", at = @At("HEAD"))
	private void flesh$in(final CallbackInfo ci) {
		Recorder.item(1);
	}

	@Inject(method = "submit", at = @At("RETURN"))
	private void flesh$out(final CallbackInfo ci) {
		Recorder.item(-1);
	}
}
