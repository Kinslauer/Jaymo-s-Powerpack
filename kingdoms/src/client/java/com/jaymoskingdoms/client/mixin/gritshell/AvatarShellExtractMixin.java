package com.jaymoskingdoms.client.mixin.gritshell;

import com.jaymoskingdoms.client.gritshell.ShellLook;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Notes on the render state whether a player is hiding in their Shell ({@link ShellLook}). */
@Mixin(AvatarRenderer.class)
abstract class AvatarShellExtractMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
	private void jaymoskingdoms$shell(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		if (entity instanceof Player player) {
			ShellLook.extract(player, state);
		}
	}
}
