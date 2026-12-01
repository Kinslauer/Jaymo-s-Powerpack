package com.jaymospowers.client.aether.halcyon;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.aether.halcyon.Gloamling;
import com.jaymospowers.aether.halcyon.HalcyonNet;
import com.jaymospowers.aether.halcyon.HalcyonRegistry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

/** Client side of Halcyon's fight: her renderer (which also draws Malgrin), the Gloamlings, the shards and the strike rings. */
public final class HalcyonClient {
	static final Identifier GLOAMLING_TEX = JaymosPowers.id("textures/entity/halcyon/gloamling.png");
	static final Identifier GLOAMLING_GLOW = JaymosPowers.id("textures/entity/halcyon/gloamling_glow.png");

	private HalcyonClient() {
	}

	public static void init() {
		ModelLayerRegistry.registerModelLayer(GloamlingModel.LAYER, GloamlingModel::layer);
		EntityRendererRegistry.register(HalcyonRegistry.HALCYON, HalcyonRenderer::new);
		EntityRendererRegistry.register(HalcyonRegistry.MALGRIN, NoopRenderer::new);
		EntityRendererRegistry.register(HalcyonRegistry.SHARD, ctx -> new ThrownItemRenderer<>(ctx, 1.2F, true));
		EntityRendererRegistry.register(HalcyonRegistry.GLOAMLING, GloamlingRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(HalcyonNet.Telegraph.TYPE, (payload, context) -> HalcyonRenderer.onTelegraph(payload));
	}

	static final class GloamlingRenderer extends MobRenderer<Gloamling, GloamlingModel.State, GloamlingModel> {
		GloamlingRenderer(Context ctx) {
			super(ctx, new GloamlingModel(ctx.bakeLayer(GloamlingModel.LAYER)), 0.35F);
			this.addLayer(new EyesLayer<GloamlingModel.State, GloamlingModel>(this) {
				@Override
				public RenderType renderType() {
					return RenderTypes.eyes(GLOAMLING_GLOW);
				}
			});
		}

		@Override
		public Identifier getTextureLocation(GloamlingModel.State s) {
			return GLOAMLING_TEX;
		}

		@Override
		public GloamlingModel.State createRenderState() {
			return new GloamlingModel.State();
		}
	}
}
