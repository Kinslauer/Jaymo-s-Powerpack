package com.jaymospowers.test.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.jaymospowers.test.nanite.FixedCamera;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Test-only: the test window never has the mouse, so holding attack wouldn't keep digging. Pretend it does when asked. */
@Mixin(MouseHandler.class)
public abstract class MouseGrabMixin {
	@ModifyReturnValue(method = "isMouseGrabbed", at = @At("RETURN"))
	private boolean nanotech$grabbed(final boolean original) {
		return original || FixedCamera.holdAttack;
	}
}
