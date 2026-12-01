package com.jaymospowers.client.mixin.interactic;

import com.jaymospowers.client.GroundTooltip;
import com.jaymospowers.client.PickupSettings;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Interactic Renewed (MIT; optional, shipped unchanged, nothing of it copied) asks this before taking a right click to
 * pick an item up, so a player who switched that off ({@link PickupSettings}) is told no and the click carries on. It
 * also asks once at start-up, to decide whether the server side answers pickups at all: that's before there is a
 * player, and is left alone, so its pickup key works in single player too. Its config screen and file don't ask here.
 */
@Pseudo
@Mixin(targets = "interactic.util.InteracticConfig", remap = false)
abstract class InteracticConfigMixin {
	@Inject(method = "rightClickPickup()Z", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$playersChoice(CallbackInfoReturnable<Boolean> cir) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft != null && minecraft.player != null && !PickupSettings.rightClick()) {
			cir.setReturnValue(false);
		}
	}

	/** Asked only as a ground item's tooltip is about to be built: see {@link GroundTooltip}. */
	@Inject(method = "renderFullTooltip()Z", at = @At("RETURN"), require = 0)
	private void jaymospowers$groundTooltip(CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			GroundTooltip.expect();
		}
	}
}
