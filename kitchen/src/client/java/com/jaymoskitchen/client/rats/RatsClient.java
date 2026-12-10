package com.jaymoskitchen.client.rats;

import com.jaymoskitchen.rats.Rats;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

/** The rats' and the traps' renderers (see rats/Rats). */
public final class RatsClient {
	private RatsClient() {
	}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(RatModel.LAYER, RatModel::createLayer);
		ModelLayerRegistry.registerModelLayer(SnapTrapRenderer.LAYER, SnapTrapRenderer::createLayer);
		com.jaymoskitchen.client.ClientReg.entity(Rats.RAT, RatRenderer::new);
		com.jaymoskitchen.client.ClientReg.blockEntity(Rats.SNAP_TRAP_ENTITY, SnapTrapRenderer::new);
		com.jaymoskitchen.client.ClientReg.blockEntity(Rats.CAGE_TRAP_ENTITY, CageTrapRenderer::new);
	}
}
