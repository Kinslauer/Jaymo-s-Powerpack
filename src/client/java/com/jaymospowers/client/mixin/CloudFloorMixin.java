package com.jaymospowers.client.mixin;

import com.jaymospowers.client.aether.CloudFloor;
import net.minecraft.client.renderer.CloudRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Above the Cloud Sea's overcast, the game's cloud layer is drawn down inside it, so it carries on past the overcast's edge ({@link CloudFloor}). */
@Mixin(CloudRenderer.class)
abstract class CloudFloorMixin {
	@ModifyVariable(method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private float jaymospowers$cloudFloor(float height) {
		return CloudFloor.height(height);
	}
}
