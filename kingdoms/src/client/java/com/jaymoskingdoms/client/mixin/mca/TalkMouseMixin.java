package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.DialogueCinematic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy (2026-11-30): no striking while a talk is on, and the mouse turns your head within limits, your body held on the
 * one you talk to. With no screen up, a press of any button goes to the talk before any key is told of it (powers and
 * combat mods that read the attack key get nothing; letting go still reaches them), and the mouse's turn goes to the head
 * ({@link DialogueCinematic#look}), ahead of Shoulder Surfing's.
 */
@Mixin(value = MouseHandler.class, priority = 500)
abstract class TalkMouseMixin {
	@Shadow
	@Final
	private Minecraft minecraft;
	@Shadow
	private double accumulatedDX;
	@Shadow
	private double accumulatedDY;

	@Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$talkPress(long window, MouseButtonInfo button, int action, CallbackInfo ci) {
		if (action == 1 && this.minecraft.level != null && DialogueCinematic.holdsClicks()) {
			DialogueCinematic.click();
			ci.cancel();
		}
	}

	@Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$talkLook(double seconds, CallbackInfo ci) {
		if (DialogueCinematic.on()) {
			double s = this.minecraft.options.sensitivity().get() * 0.6 + 0.2;
			double scale = s * s * s * 8.0 * 0.15;
			DialogueCinematic.look(this.accumulatedDX * scale * (this.minecraft.options.invertMouseX().get() ? -1.0 : 1.0),
				this.accumulatedDY * scale * (this.minecraft.options.invertMouseY().get() ? -1.0 : 1.0));
			ci.cancel();
		}
	}
}
