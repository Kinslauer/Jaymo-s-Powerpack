package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.DialogueCinematic;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy (2026-12-09, after accepting a quest: "I also couldnt leave that conversation"; his pick: "Esc or Leave always ends
 * the talk at once and gives the camera back"). While a talk's camera runs with no screen up (their reply after the menu
 * shut, their last word), Esc ends the talk there and then ({@link DialogueCinematic#escape}) instead of opening the pause
 * menu. Only the Esc key's own pause: losing the window's focus still pauses as before.
 */
@Mixin(KeyboardHandler.class)
abstract class TalkEscapeMixin {
	@Inject(method = "keyPress", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;pauseGame(Z)V"), cancellable = true)
	private void jaymoskingdoms$leaveTalk(long window, int action, KeyEvent event, CallbackInfo ci) {
		if (DialogueCinematic.escape()) {
			ci.cancel();
		}
	}
}
