package com.jaymospowers.client.mixin;

import com.jaymospowers.client.wounds.OutColdTwitchClient;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Out cold, every key the game takes a press of (keyboard or mouse, no screen open) goes to {@link OutColdTwitchClient}
 * first, to twitch the part of the body it moves. The press itself goes on as before ({@code DownedKeysMixin} still
 * swallows what the downed can't do).
 */
@Mixin(KeyMapping.class)
abstract class OutColdTwitchKeysMixin {
	@Inject(method = "click", at = @At("HEAD"))
	private static void jaymospowers$outColdTwitch(InputConstants.Key key, CallbackInfo ci) {
		OutColdTwitchClient.pressed(key);
	}
}
