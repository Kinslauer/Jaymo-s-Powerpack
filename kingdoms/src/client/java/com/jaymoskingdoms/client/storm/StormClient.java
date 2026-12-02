package com.jaymoskingdoms.client.storm;

import com.jaymoskingdoms.storm.StormEntities;
import net.minecraft.client.renderer.entity.EntityRenderers;

/**
 * The storm's client side: the renderers of the Thunderstorm's cloud and the Storm Elemental. Called only when Spell Engine
 * is there (the creatures are registered with it). Ported from Stormcaller (MIT, Drehverschluss).
 */
public final class StormClient {
	private StormClient() {
	}

	public static void register() {
		EntityRenderers.register(StormEntities.STORM_CLOUD, StormCloudRenderer::new);
		EntityRenderers.register(StormEntities.STORM_ELEMENTAL, StormElementalRenderer::new);
	}
}
