package com.jaymoskingdoms.client.mixin.ihg;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * No key opens Immersive Hair Growth's menu (Andy: it opens only in the creator and a tailor's chair; H is our Character
 * menu): its key is left unbound and off the Controls list.
 */
@Mixin(targets = "de.immersivehairgrowth.client.ClientSetup")
abstract class IhgKeyMixin {
	@Redirect(method = "init", at = @At(value = "INVOKE",
		target = "Lnet/fabricmc/fabric/api/client/keymapping/v1/KeyMappingHelper;registerKeyMapping(Lnet/minecraft/client/KeyMapping;)Lnet/minecraft/client/KeyMapping;"))
	private static KeyMapping jaymoskingdoms$noKey(KeyMapping key) {
		key.setKey(InputConstants.UNKNOWN);
		KeyMapping.resetMapping();
		return key;
	}
}
