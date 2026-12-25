package com.jaymostinkering.mixin.client;

import com.jaymostinkering.JaymosTinkering;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * JEI names the mod an item is from by looking its namespace up as a mod ID. Tinkers' content keeps its own namespaces,
 * which are no mod's ID here, so JEI is given this mod's name for them. Does nothing without JEI, or if JEI changes this.
 */
@Pseudo
@Mixin(targets = "mezz.jei.fabric.platform.ModHelper", remap = false)
public class JeiModNameMixin {
	@Inject(method = "getModNameForModId", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymostinkering$tinkersNamespaces(String modId, CallbackInfoReturnable<String> cir) {
		if (modId.equals("tconstruct") || modId.equals("mantle")) {
			cir.setReturnValue(JaymosTinkering.NAME);
		}
	}
}
