package com.jaymospowers.client.mixin;

import com.jaymospowers.client.combat.FlickStanceClient;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * (Andy's KingdomCome picks, 2026-12-18) Locked on in combat mode, the mouse flicks the weapon's side instead of turning
 * the view ({@link FlickStanceClient}); the lock holds the view on the foe.
 */
@Mixin(MouseHandler.class)
abstract class FlickLookMixin {
	@ModifyArg(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"), index = 0)
	private double jaymospowers$flickYaw(double yaw) {
		return FlickStanceClient.yaw(yaw);
	}

	@ModifyArg(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"), index = 1)
	private double jaymospowers$flickPitch(double pitch) {
		return FlickStanceClient.pitch(pitch);
	}
}
