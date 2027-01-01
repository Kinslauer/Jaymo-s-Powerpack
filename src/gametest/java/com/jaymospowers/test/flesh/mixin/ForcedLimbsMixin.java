package com.jaymospowers.test.flesh.mixin;

import com.jaymospowers.test.flesh.Force;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: a clip of our own laid on the player's limbs once every pose of the packs is on them. */
@Mixin(value = PlayerModel.class, priority = 5000)
abstract class ForcedLimbsMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("RETURN"))
	private void flesh$limbs(final CallbackInfo ci) {
		Force.limbs((HumanoidModel<?>) (Object) this);
	}
}
