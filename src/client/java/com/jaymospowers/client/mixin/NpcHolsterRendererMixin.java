package com.jaymospowers.client.mixin;

import com.jaymospowers.client.armory.NpcHolsterClient;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An NPC's holstered weapon: its hand drawn empty and the weapon hung on the body, or the draw under way (NpcHolsterClient),
 * once the renderer has put its hands' items and arm poses in the render state.
 */
@Mixin(HumanoidMobRenderer.class)
abstract class NpcHolsterRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Mob;Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;F)V",
		at = @At("TAIL"))
	private void jaymospowers$holster(Mob entity, HumanoidRenderState state, float partialTicks, CallbackInfo ci) {
		NpcHolsterClient.extract(entity, state, partialTicks);
		// a katana's scabbard at the hip, and in Iai the hand empty while the blade is home
		com.jaymospowers.client.armory.KatanaSheathLayer.extract(entity, state);
	}
}
