package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.corpse.DragLetGoClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Dragging a body, left click lets go of it ({@link DragLetGoClient}): the press throws no blow, and holding it neither
 * swings again (Better Combat's hold-to-attack runs in {@code continueAttack}) nor digs. Ahead of the default priority so
 * Better Combat doesn't take the click first.
 */
@Mixin(value = Minecraft.class, priority = 900)
abstract class DragLetGoAttackMixin {
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$letGoClick(CallbackInfoReturnable<Boolean> cir) {
		if (DragLetGoClient.holdsAttack((Minecraft) (Object) this)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskitchen$letGoHeld(boolean down, CallbackInfo ci) {
		if (down && DragLetGoClient.holdsAttack((Minecraft) (Object) this)) {
			ci.cancel();
		}
	}
}
