package com.jaymoskingdoms.client.storm;

import com.jaymoskingdoms.storm.BallLightning;
import com.jaymoskingdoms.storm.StormEntities;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.NoopRenderer;

/**
 * The storm's client side: the renderers of the Thunderstorm's cloud and the Storm Elemental; ball lightning has no model
 * (the server draws it in particles); the storm robes are drawn by Armor Model API when it is there ({@link StormRobesClient}).
 * Called only when Spell Engine is there (the creatures are registered with it). Ported from Stormcaller (MIT, Drehverschluss).
 */
public final class StormClient {
	private StormClient() {
	}

	public static void register() {
		EntityRenderers.register(StormEntities.STORM_CLOUD, StormCloudRenderer::new);
		EntityRenderers.register(StormEntities.STORM_ELEMENTAL, StormElementalRenderer::new);
		// the storm fronts' wild elementals and the storm mages' called ones: the Storm Elemental's own body
		EntityRenderers.register(com.jaymoskingdoms.storm.WildStormElemental.TYPE, StormElementalRenderer::new);
		EntityRenderers.register(BallLightning.TYPE, NoopRenderer::new);
		if (FabricLoader.getInstance().isModLoaded("armor_model_api")) {
			StormRobesClient.register();
		}
	}
}
