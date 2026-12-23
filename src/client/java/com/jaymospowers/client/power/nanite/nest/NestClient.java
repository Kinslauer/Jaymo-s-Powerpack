package com.jaymospowers.client.power.nanite.nest;

import com.jaymospowers.power.nanite.nest.NestMobs;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

/** How a nanite nest's creatures are drawn. */
public final class NestClient {
	private NestClient() {
	}

	public static void init() {
		NestModels.init();
		EntityRendererRegistry.register(NestMobs.SHARDLING, ShardlingRenderer::new);
		EntityRendererRegistry.register(NestMobs.SHARD, ShardRenderer::new);
		EntityRendererRegistry.register(NestMobs.SHARD_ARROW, ShardArrowRenderer::new);
		EntityRendererRegistry.register(NestMobs.SENTRY, SentryRenderer::new);
		EntityRendererRegistry.register(NestMobs.GLIMMER, GlimmerRenderer::new);
		EntityRendererRegistry.register(NestMobs.TUMBLER, TumblerRenderer::new);
		EntityRendererRegistry.register(NestMobs.LURKER, LurkerRenderer::new);
	}
}
