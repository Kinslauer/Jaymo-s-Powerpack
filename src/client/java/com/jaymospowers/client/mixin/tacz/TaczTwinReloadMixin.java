package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TwinGunsClient;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** R with a pistol in each hand reloads both, one after the other ({@link TwinGunsClient#reloading}). */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerReload", remap = false)
abstract class TaczTwinReloadMixin {
	@Shadow(remap = false)
	@Final
	private LocalPlayer player;

	@Inject(method = "reload()V", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private void jaymospowers$bothPistols(CallbackInfo ci) {
		if (TwinGunsClient.reloading(this.player)) {
			ci.cancel();
		}
	}
}
