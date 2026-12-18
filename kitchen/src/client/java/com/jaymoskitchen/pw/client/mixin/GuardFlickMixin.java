package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.combat.GuardFlick;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Watches the mouse turn the view, so a quick flick up or down with the guard key held steps the guard's line ({@link GuardFlick}); the turn itself is left as it is. */
@Mixin(MouseHandler.class)
abstract class GuardFlickMixin {
	@ModifyArgs(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void jaymoskitchen$guardFlick(Args args) {
		GuardFlick.turned(args.<Double>get(0), args.<Double>get(1));
	}
}
