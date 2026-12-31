package com.jaymoskingdoms.client.mixin.vampires;

import com.jaymoskingdoms.night.vampires.NpcVampires;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Andy, on the Night Bleeder's being unseen through a spyglass not carried over to the villagers who replace it: "give it to
 * them". A Bleeder villager ({@link NpcVampires#SCOPE_UNSEEN}) isn't there while you look through a spyglass, as the
 * Bleeder wasn't (NightBleederRenderer).
 */
@Mixin(EntityRenderDispatcher.class)
abstract class BleederScopeMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private <E extends Entity> void jaymoskingdoms$bleederScope(E entity, Frustum frustum, double camX, double camY, double camZ, float partialTicks,
		CallbackInfoReturnable<Boolean> cir) {
		if (Boolean.TRUE.equals(entity.getAttached(NpcVampires.SCOPE_UNSEEN))) {
			var player = Minecraft.getInstance().player;
			if (player != null && player.isScoping()) {
				cir.setReturnValue(false);
			}
		}
	}
}
