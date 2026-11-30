package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.DialogueCinematic;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (Andy, 2026-11-28) A talk's line can be up with no screen open (their reply once MCA's menu has shut, their last word):
 * a left or right click then finishes it or acknowledges it ({@link DialogueCinematic#click}), and does nothing else, so
 * it never swings at the one you're talking to, digs or uses what you hold. Ahead of the default priority so Better
 * Combat doesn't take the click first.
 */
@Mixin(value = Minecraft.class, priority = 900)
abstract class TalkClickMixin {
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$talkAttack(CallbackInfoReturnable<Boolean> cir) {
		if (jaymoskingdoms$line()) {
			DialogueCinematic.click();
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$talkUse(CallbackInfo ci) {
		if (jaymoskingdoms$line()) {
			DialogueCinematic.click();
			ci.cancel();
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$talkHold(boolean down, CallbackInfo ci) {
		if (jaymoskingdoms$line()) {
			ci.cancel();
		}
	}

	/** Whether a talk's line is up waiting for a click with no screen open. */
	private boolean jaymoskingdoms$line() {
		return ((Minecraft)(Object)this).gui.screen() == null && DialogueCinematic.awaitingClick();
	}
}
