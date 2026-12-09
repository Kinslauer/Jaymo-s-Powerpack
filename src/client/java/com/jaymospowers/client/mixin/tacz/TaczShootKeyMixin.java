package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.BayonetClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An empty bayonet musket's click stabs, not dry-fires ({@link BayonetClient}): TaCZ's shoot key is left out while one is
 * in hand.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.input.ShootKey", remap = false)
abstract class TaczShootKeyMixin {
	@Inject(method = "autoShoot", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymospowers$bayonetStabs(Minecraft minecraft, boolean down, CallbackInfo ci) {
		if (BayonetClient.holdsFire()) {
			ci.cancel();
		}
	}
}
