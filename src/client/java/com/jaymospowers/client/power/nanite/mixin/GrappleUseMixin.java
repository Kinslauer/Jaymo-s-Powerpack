package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.NanoInput;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The grapple arm fires on a right-click that does nothing else: the game has already tried everything it
 * does with a right-click (open a door, eat, raise a shield...) by the time it gets to the end of this, and
 * only if none of that happened does an empty hand aimed at a far block reach out for it.
 */
@Mixin(Minecraft.class)
public abstract class GrappleUseMixin {
	/** Every press of the use button (the first call: the second is for the button held down), before it does anything. */
	@Inject(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;startUseItem()V", ordinal = 0))
	private void nanotech$usePressed(final CallbackInfo ci) {
		NanoInput.usePressed((Minecraft) (Object) this);
	}

	@Inject(method = "startUseItem", at = @At("TAIL"))
	private void nanotech$grapple(final CallbackInfo ci) {
		NanoInput.grappleClick((Minecraft) (Object) this);
	}
}
