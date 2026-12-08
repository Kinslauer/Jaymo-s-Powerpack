package com.jaymoskingdoms.mixin.ihg;

import de.immersivehairgrowth.registry.ModCreativeTabs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Immersive Hair Growth's items stay out of the creative menu (Andy's pick: one tool set, ours). Its recipes are
 * switched off by data ({@code data/immersivehairgrowth/recipe}) and its items kept off JEI ({@code tier_hidden/never}).
 */
@Mixin(ModCreativeTabs.class)
abstract class IhgTabsMixin {
	@Inject(method = "init", at = @At("HEAD"), cancellable = true)
	private static void jaymoskingdoms$none(CallbackInfo ci) {
		ci.cancel();
	}
}
