package com.jaymospowers.client.mixin;

import com.jaymospowers.client.UnboundKeyAsk;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Whenever anything in the pack names a key mapping's key (a hint on the screen saying which key to press) and that
 * mapping has no key, {@link UnboundKeyAsk} asks the player to pick one.
 */
@Mixin(KeyMapping.class)
abstract class UnboundKeyAskMixin {
	@Inject(method = "getTranslatedKeyMessage", at = @At("HEAD"))
	private void jaymospowers$askIfUnbound(CallbackInfoReturnable<Component> cir) {
		KeyMapping self = (KeyMapping) (Object) this;
		if (self.isUnbound()) {
			UnboundKeyAsk.named(self);
		}
	}
}
