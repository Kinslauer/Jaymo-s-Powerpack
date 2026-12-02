package com.jaymoskingdoms.client.mixin.disasters;

import com.jaymoskingdoms.client.blast.BlastSmokeParticle;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A blast's smoke is drawn in lumps tens of blocks across ({@link BlastSmokeParticle}): one is still seen while its middle
 * is off the edge of the view, so it is culled by its whole size, not only its middle as vanilla culls every particle.
 */
@Mixin(QuadParticleGroup.class)
abstract class BigParticleCullMixin {
	@WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/culling/Frustum;pointInFrustum(DDD)Z"))
	private boolean jaymoskingdoms$wholeLump(Frustum frustum, double x, double y, double z, Operation<Boolean> original,
		@Local SingleQuadParticle particle) {
		if (particle instanceof BlastSmokeParticle lump && lump.reach() > 1.0F) {
			double r = lump.reach();
			return frustum.isVisible(new AABB(x - r, y - r, z - r, x + r, y + r, z + r));
		}
		return original.call(frustum, x, y, z);
	}
}
