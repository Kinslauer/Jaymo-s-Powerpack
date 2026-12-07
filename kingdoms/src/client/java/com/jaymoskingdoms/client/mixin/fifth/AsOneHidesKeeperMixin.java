package com.jaymoskingdoms.client.mixin.fifth;

import com.jaymoskingdoms.client.spirits.AsOneFigure;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * In Two as One, while the spirit takes its keeper's body for a blow ({@link AsOneFigure}), the keeper isn't drawn for those who
 * see the spirit: it stands in their place. Everyone else sees the keeper as ever.
 */
@Mixin(EntityRenderDispatcher.class)
abstract class AsOneHidesKeeperMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private <E extends Entity> void jaymoskingdoms$asOneHidesKeeper(E entity, Frustum frustum, double camX, double camY, double camZ, float partialTicks,
		CallbackInfoReturnable<Boolean> cir) {
		if (AsOneFigure.hidden(entity)) {
			cir.setReturnValue(false);
		}
	}
}
