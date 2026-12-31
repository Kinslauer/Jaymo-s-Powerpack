package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.armory.TwinGuns;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** With a pistol in each hand, neither is steadied by the other hand in your own view: the left arm holds its own. */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.model.functional.LeftHandRender", remap = false)
abstract class TaczTwinLeftArmMixin {
	@Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private void jaymospowers$ownPistol(CallbackInfo ci) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player != null && TwinGuns.brace(minecraft.player)) {
			ci.cancel();
		}
	}
}
