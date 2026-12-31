package com.jaymospowers.client.mixin;

import com.jaymospowers.client.LockOnClient;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy (2026-12-31): the hail's dot "stays toggled until you use mmb again or escape". Esc with someone hailed lets them go
 * ({@link LockOnClient#escape}) instead of opening the pause menu; Esc again pauses. Only the Esc key's own pause: losing the
 * window's focus still pauses as before. After Kingdoms' {@code TalkEscapeMixin} at the same place (it goes in first), so Esc
 * in a talk ends the talk, and the hail with it.
 */
@Mixin(value = KeyboardHandler.class, priority = 1100)
abstract class HailEscapeMixin {
	@Inject(method = "keyPress", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;pauseGame(Z)V"), cancellable = true)
	private void jaymospowers$letGoOfHail(long window, int action, KeyEvent event, CallbackInfo ci) {
		if (LockOnClient.escape()) {
			ci.cancel();
		}
	}
}
