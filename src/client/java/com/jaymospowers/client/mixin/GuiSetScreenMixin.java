package com.jaymospowers.client.mixin;

import com.jaymospowers.client.compat.OneDimensionAsk;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** One Dimension's settings screen is asked about first ({@link OneDimensionAsk}). */
@Mixin(Gui.class)
abstract class GuiSetScreenMixin {
	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	private Screen jaymospowers$askAboutOneDimension(Screen screen) {
		return OneDimensionAsk.instead(screen);
	}
}
