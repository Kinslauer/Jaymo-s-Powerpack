package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TaczReloadPaceClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** One of our old guns reloaded lying down, or with a pistol in the other hand, has a drill of its own ({@link TaczReloadPaceClient#clip}). */
@Pseudo
@Mixin(targets = "com.tacz.guns.api.client.animation.AnimationController", remap = false)
abstract class TaczReloadClipMixin {
	@Shadow(remap = false)
	public abstract boolean containPrototype(String name);

	@ModifyVariable(method = "runAnimation", at = @At("HEAD"), argsOnly = true, require = 0, remap = false)
	private String jaymospowers$drill(String name) {
		String own = TaczReloadPaceClient.clip(name);
		return own != null && this.containPrototype(own) ? own : name;
	}
}
