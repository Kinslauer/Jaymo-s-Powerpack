package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.LedgeClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The local player on a ledge (or, 0.14.3, hanging from a bar): the hold moves them instead of their own travel (no
 * gravity, no steering), and a Jump press there climbs (or swings off) instead of opening an elytra. So does the prone haul
 * up a block (ProneHaulClient).
 */
@Mixin(Player.class)
abstract class LedgePlayerMixin {
	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$ledgeTravel(Vec3 input, CallbackInfo ci) {
		if (LedgeClient.active() && (Object)this == Minecraft.getInstance().player) {
			LedgeClient.travel(Minecraft.getInstance().player);
			ci.cancel();
		} else if (com.jaymoskitchen.pw.client.ProneHaulClient.active() && (Object)this == Minecraft.getInstance().player) {
			// hauling up a block while prone (ProneHaul): the haul moves the body
			com.jaymoskitchen.pw.client.ProneHaulClient.travel(Minecraft.getInstance().player);
			ci.cancel();
		} else if (com.jaymoskitchen.pw.client.freerun.FreerunClient.hanging() && (Object)this == Minecraft.getInstance().player) {
			// (0.14.3) hanging from a bar (Bar Swing): held under it the same way
			com.jaymoskitchen.pw.client.freerun.FreerunClient.travel(Minecraft.getInstance().player);
			ci.cancel();
		}
	}

	@Inject(method = "tryToStartFallFlying", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$ledgeNoGlide(CallbackInfoReturnable<Boolean> cir) {
		if ((LedgeClient.active() || com.jaymoskitchen.pw.client.freerun.FreerunClient.hanging()) && (Object)this == Minecraft.getInstance().player) {
			cir.setReturnValue(false);
		}
	}
}
