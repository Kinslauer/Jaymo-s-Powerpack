package com.jaymospowers.client.tinkering;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.tinkering.coke.CokeAndSteel;
import com.jaymospowers.tinkering.smeltery.Melting;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.resources.model.sprite.Material;

/** What our additions to Tinkers' look like: kilns, the chopping block, smithing, handcrafting and the coke oven's creosote. */
public final class TinkeringClient {
	private TinkeringClient() {
	}

	public static void init() {
		BlockEntityRenderers.register(com.jaymospowers.tinkering.kiln.Kiln.KILN_LOAD_ENTITY, KilnLoadRenderer::new);
		BlockEntityRenderers.register(com.jaymospowers.ground.Chopping.ENTITY, com.jaymospowers.client.ground.ChoppingBlockRenderer::new);
		BlockEntityRenderers.register(net.minecraft.world.level.block.entity.BlockEntityTypes.CAMPFIRE, com.jaymospowers.client.ground.KindledCampfireRenderer::new);
		// (0.13) what melts by recipe, data file or forged weapon, as the server worked it out
		ClientPlayNetworking.registerGlobalReceiver(Melting.Sync.TYPE, (payload, context) -> Melting.received(payload.items()));
		com.jaymospowers.client.tinkering.smithing.SmithingClient.init();
		HandcraftClient.init();
		PackPages.init();
		// the coke oven's creosote, lying where a bucket was poured
		FluidRenderingRegistry.register(CokeAndSteel.CREOSOTE, CokeAndSteel.FLOWING_CREOSOTE, new FluidModel.Unbaked(
			new Material(JaymosPowers.id("block/coke/creosote_still")), new Material(JaymosPowers.id("block/coke/creosote_flow")), null, null));
	}
}
