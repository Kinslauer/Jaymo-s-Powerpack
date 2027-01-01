package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Force;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only: the player's arms, slim or wide, and a cape, as a case asks. */
@Mixin(AbstractClientPlayer.class)
abstract class ForcedSkinMixin {
	@Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
	private void flesh$arms(final CallbackInfoReturnable<PlayerSkin> cir) {
		PlayerSkin skin = cir.getReturnValue();
		if (Force.cape && skin != null) {
			// (any picture will do for the cloth's shape)
			skin = new PlayerSkin(skin.body(), skin.body(), skin.elytra(), skin.model(), skin.secure());
			cir.setReturnValue(skin);
		}
		if (Force.arms != null && skin != null && skin.model() != Force.arms) {
			cir.setReturnValue(new PlayerSkin(skin.body(), skin.cape(), skin.elytra(), Force.arms, skin.secure()));
		}
	}
}
