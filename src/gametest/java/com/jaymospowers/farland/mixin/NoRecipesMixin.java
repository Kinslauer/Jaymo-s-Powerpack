package com.jaymospowers.farland.mixin;

import net.minecraft.world.item.crafting.RecipeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Scratch: the bare dev server has recipes with empty tags. */
@Mixin(RecipeManager.class)
abstract class NoRecipesMixin {
	@Inject(method = "finalizeRecipeLoading", at = @At("HEAD"), cancellable = true)
	private void far$none(CallbackInfo ci) {
		ci.cancel();
	}
}
