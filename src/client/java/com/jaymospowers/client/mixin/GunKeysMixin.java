package com.jaymospowers.client.mixin;

import com.jaymospowers.client.armory.GunKeys;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * With a gun out and a power ({@link GunKeys}): a power key the gun has taken reads as up unless Sneak went down with it,
 * and Sneak reads as up while such a key is held through it, so the player doesn't crouch and the power hears the plain
 * key. Everything that reads the keys (the power key loop, the Rig, held-key checks, the input sent to the server) agrees.
 */
@Mixin(KeyMapping.class)
abstract class GunKeysMixin {
	@Inject(method = "isDown", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$gunHasKey(CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValueZ() || !GunKeys.active()) {
			return;
		}
		KeyMapping self = (KeyMapping)(Object)this;
		if (GunKeys.heldBack(self)) {
			cir.setReturnValue(false);
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (GunKeys.unsneak() && minecraft.options != null && self == minecraft.options.keyShift) {
			cir.setReturnValue(false);
		}
	}
}
