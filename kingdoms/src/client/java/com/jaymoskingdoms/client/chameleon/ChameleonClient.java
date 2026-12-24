package com.jaymoskingdoms.client.chameleon;

import com.jaymoskingdoms.chameleon.Chameleons;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.renderer.entity.EntityRenderers;

/** The chameleon's client side (Cold Sweat picks): its model and renderer, and the molt armour's shapes. */
public final class ChameleonClient {
	private ChameleonClient() {
	}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(ChameleonModel.LAYER, ChameleonModel::createBodyLayer);
		EntityRenderers.register(Chameleons.CHAMELEON, ChameleonRenderer::new);
		ChameleonArmour.register();
	}
}
