package com.jaymospowers.client.mixin;

import com.jaymospowers.client.combat.AimPull;
import com.jaymospowers.client.combat.FlickStanceClient;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/**
 * The mouse's turn of the view each frame. (Andy's KingdomCome picks, 2026-12-18) Locked on in combat mode, the mouse
 * flicks the weapon's side instead of turning the view ({@link FlickStanceClient}, switched off for now). (Andy,
 * 2026-12-20) In combat mode the view is pulled a little toward the one you fight ({@link AimPull}).
 */
@Mixin(MouseHandler.class)
abstract class FlickLookMixin {
	@ModifyArgs(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void jaymospowers$look(Args args) {
		double yaw = FlickStanceClient.yaw(args.<Double>get(0)), pitch = FlickStanceClient.pitch(args.<Double>get(1));
		args.set(0, AimPull.yaw(yaw, pitch));
		args.set(1, AimPull.pitch(pitch));
	}
}
