package com.jaymoskingdoms.client.primal;

import com.jaymoskingdoms.primal.AntlerBlock;
import com.jaymoskingdoms.primal.DeerBreed;
import com.jaymoskingdoms.primal.EagleBreed;
import com.jaymoskingdoms.primal.HelmetAntlers;
import com.jaymoskingdoms.primal.PrimalCassowary;
import com.jaymoskingdoms.primal.PrimalDeer;
import com.jaymoskingdoms.primal.PrimalEagles;
import com.jaymoskingdoms.primal.PrimalSnake;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;

/** The client side of what Kingdoms ported from Primal (MIT, see licenses/primal-MIT.txt). */
public final class PrimalClient {
	private PrimalClient() {
	}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(BreedDeerRenderer.GROWN, DeerGeometry::grown);
		ModelLayerRegistry.registerModelLayer(BreedDeerRenderer.YOUNG, DeerGeometry::young);
		ModelLayerRegistry.registerModelLayer(DreamcatcherRenderer.LAYER, DreamcatcherRenderer::layer);
		for (DeerBreed breed : DeerBreed.values()) {
			EntityRenderers.register(PrimalDeer.type(breed), BreedDeerRenderer::new);
		}
		ModelLayerRegistry.registerModelLayer(WildEagleRenderer.GROWN, EagleGeometry::grown);
		ModelLayerRegistry.registerModelLayer(WildEagleRenderer.YOUNG, EagleGeometry::young);
		for (EagleBreed breed : EagleBreed.values()) {
			if (breed.ours()) {
				EntityRenderers.register(PrimalEagles.type(breed), WildEagleRenderer::new);
			}
		}
		BlockEntityRenderers.register(PrimalDeer.DREAMCATCHER_ENTITY, DreamcatcherRenderer::new);
		ModelLayerRegistry.registerModelLayer(CassowaryRenderer.GROWN, CassowaryGeometry::grown);
		ModelLayerRegistry.registerModelLayer(CassowaryRenderer.YOUNG, CassowaryGeometry::young);
		EntityRenderers.register(PrimalCassowary.CASSOWARY, CassowaryRenderer::new);
		ModelLayerRegistry.registerModelLayer(LogSnakeRenderer.GROWN, SnakeGeometry::grown);
		ModelLayerRegistry.registerModelLayer(LogSnakeRenderer.YOUNG, SnakeGeometry::young);
		EntityRenderers.register(PrimalSnake.SNAKE, LogSnakeRenderer::new);
		NeckSnakeLayer.register();
		EagleBandLayer.register();
		HelmetAntlersLayer.register();
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			HelmetAntlers antlers = stack.get(PrimalDeer.HELMET_ANTLERS);
			if (antlers != null) {
				boolean both = !antlers.left().isEmpty() && !antlers.right().isEmpty();
				lines.add(Component.translatable("tooltip.jaymoskingdoms.helmet_antlers" + (both ? "" : ".one")).withStyle(ChatFormatting.GRAY));
			} else if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof AntlerBlock) {
				lines.add(Component.translatable("tooltip.jaymoskingdoms.antler_helmet").withStyle(ChatFormatting.GRAY));
			}
		});
	}
}
