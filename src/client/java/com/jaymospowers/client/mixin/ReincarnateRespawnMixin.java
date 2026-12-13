package com.jaymospowers.client.mixin;

import com.jaymospowers.client.wounds.DownedHud;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The death screen's Reincarnate (a death that ends the character) respawns the player: the screen goes black from that
 * click ({@link DownedHud#respawning}), not a moment after the new body is in the world. Andy's clip showed his body in
 * the last spot before the black came.
 */
@Mixin(LocalPlayer.class)
abstract class ReincarnateRespawnMixin {
	@Inject(method = "respawn", at = @At("HEAD"))
	private void jaymospowers$reincarnating(CallbackInfo ci) {
		DownedHud.respawning((LocalPlayer) (Object) this);
	}
}
