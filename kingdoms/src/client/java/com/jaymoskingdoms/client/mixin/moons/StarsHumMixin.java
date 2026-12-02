package com.jaymoskingdoms.client.mixin.moons;

import com.jaymoskingdoms.client.TaleBeatsClient;
import net.minecraft.client.renderer.SkyRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** While a tale's stone hums ({@link TaleBeatsClient}), the stars look closer: brighter, as on the clearest night. */
@Mixin(SkyRenderer.class)
abstract class StarsHumMixin {
	@ModifyVariable(method = "renderStars", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private float jaymoskingdoms$closerStars(float brightness) {
		return TaleBeatsClient.hum <= 0.0F ? brightness : Math.min(1.0F, brightness * (1.0F + 0.8F * TaleBeatsClient.hum) + 0.15F * TaleBeatsClient.hum);
	}
}
