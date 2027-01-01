package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TwinGunsClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A pistol in each hand: left click fires the left one and right click the right one ({@link TwinGunsClient#triggers}), not TaCZ's trigger. */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.input.ShootKey", remap = false)
abstract class TaczTwinTriggersMixin {
	@Inject(method = "autoShoot", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymospowers$eachHand(Minecraft minecraft, boolean now, CallbackInfo ci) {
		if (now && TwinGunsClient.triggers(minecraft)) {
			ci.cancel();
		}
	}
}
