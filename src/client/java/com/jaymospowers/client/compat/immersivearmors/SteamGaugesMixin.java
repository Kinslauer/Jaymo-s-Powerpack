package com.jaymospowers.client.compat.immersivearmors;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Immersive Armors' steampunk clock and compass are drawn inside Auto HUD's hotbar move and fade ({@link SteamGauges}).
 * Skipped cleanly when Immersive Armors is not installed.
 */
@Pseudo
@Mixin(targets = "immersive_armors.client.OverlayRenderer", remap = false)
abstract class SteamGaugesMixin {
	@WrapMethod(method = "renderSteampunkHud", require = 0)
	private static void jaymospowers$withHotbar(GuiGraphicsExtractor context, Operation<Void> original) {
		SteamGauges.draw(context, () -> original.call(context));
	}
}
