package com.jaymospowers.client.mixin;

import com.jaymospowers.client.wounds.DownedOrbit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Andy (2026-11-14): "Im also able to move side to side with the camera while passed out, that doesnt make sense". Out
 * cold (passed out, or knocked out) the mouse no longer turns the body lying there: it stays as it fell. (Andy,
 * 2026-12-17) The mouse swings the view round the body instead ({@link DownedOrbit}). Out of the body as a ghost
 * ({@code OutOfBodyClient}) the ghost still looks about.
 */
@Mixin(MouseHandler.class)
abstract class DownedLookMixin {
	@ModifyArg(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"), index = 0)
	private double jaymospowers$outColdYaw(double yaw) {
		if (com.jaymospowers.client.wounds.CarriedEyes.active()) {
			// (carried off out cold: the head turns a little, never the body)
			com.jaymospowers.client.wounds.CarriedEyes.turn(yaw, 0.0);
			return 0.0;
		}
		if (DownedOrbit.outCold(Minecraft.getInstance().player)) {
			DownedOrbit.turn(yaw, 0.0);
			return 0.0;
		}
		return yaw;
	}

	@ModifyArg(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"), index = 1)
	private double jaymospowers$outColdPitch(double pitch) {
		if (com.jaymospowers.client.wounds.CarriedEyes.active()) {
			com.jaymospowers.client.wounds.CarriedEyes.turn(0.0, pitch);
			return 0.0;
		}
		if (DownedOrbit.outCold(Minecraft.getInstance().player)) {
			DownedOrbit.turn(0.0, pitch);
			return 0.0;
		}
		return pitch;
	}
}
