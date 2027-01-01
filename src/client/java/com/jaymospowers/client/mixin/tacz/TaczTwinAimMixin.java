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

/** With a pistol in each hand TaCZ's aim key doesn't aim (it's the right one's trigger): only sneaking does ({@link TwinGunsClient#aims}). */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerAim", remap = false)
abstract class TaczTwinAimMixin {
	@Shadow(remap = false)
	@Final
	private LocalPlayer player;

	@Inject(method = "aim(Z)V", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private void jaymospowers$sneakOnly(boolean aim, CallbackInfo ci) {
		if (!TwinGunsClient.aims(this.player)) {
			ci.cancel();
		}
	}
}
