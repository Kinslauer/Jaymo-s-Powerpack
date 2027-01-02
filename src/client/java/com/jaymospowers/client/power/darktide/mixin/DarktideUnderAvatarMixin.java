package com.jaymospowers.client.power.darktide.mixin;

import com.jaymospowers.client.power.darktide.DarktideUnderClient;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Someone under the water or in a bucket shows nothing of themselves ({@link DarktideUnderClient}). */
@Mixin(AvatarRenderer.class)
abstract class DarktideUnderAvatarMixin {
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
		at = @At("TAIL"))
	private void jaymospowers$under(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		DarktideUnderClient.extract(entity, state);
	}
}
