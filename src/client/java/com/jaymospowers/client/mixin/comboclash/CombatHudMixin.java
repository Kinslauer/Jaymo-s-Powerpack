package com.jaymospowers.client.mixin.comboclash;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * (2026-12-09) Combo Clash's guard gauge isn't drawn: it's folded into our posture bar ({@code combat.Poise}), and Andy
 * picked no bar of your own ("No bar for you; you feel it through the stagger", posture page b3 and n3). Its evasive bar
 * beside it stays. Combo Clash is "Combo Clash" by HanHoYoung, shipped unmodified; nothing of it is copied. Without it
 * this applies to nothing.
 */
@Pseudo
@Mixin(targets = "com.comboclash.client.CombatHud", remap = false)
abstract class CombatHudMixin {
	@WrapOperation(method = "dash", at = @At(value = "INVOKE",
		target = "Lcom/comboclash/client/CombatHud;bar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIFILjava/lang/String;I)V",
		ordinal = 1), require = 0)
	private static void jaymospowers$noGuardGauge(GuiGraphicsExtractor graphics, Font font, int x, int y, float fill, int colour, String label,
		int width, Operation<Void> original) {
		// (the guard gauge: not drawn)
	}
}
