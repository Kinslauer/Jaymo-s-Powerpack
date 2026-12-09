package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.look.LandingLook;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A nanite NPC's knee landing (NpcLandingMixin): the body sinks onto the knee, as a player's does (AvatarRendererMixin). */
@Mixin(EntityRenderer.class)
public abstract class NpcLandingSinkMixin {
	@ModifyReturnValue(method = "getRenderOffset(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;)Lnet/minecraft/world/phys/Vec3;", at = @At("RETURN"))
	private Vec3 nanotech$npcLandingSink(final Vec3 original, final EntityRenderState state) {
		if (state instanceof AvatarRenderState || !(state instanceof LivingEntityRenderState living)) {
			return original;
		}
		final LandingLook.Pose landing = ((FabricRenderState) state).getData(CloudRegistry.LANDING);
		return landing != null && landing.any() ? original.add(0.0, -LandingLook.sink(landing) * living.scale, 0.0) : original;
	}
}
