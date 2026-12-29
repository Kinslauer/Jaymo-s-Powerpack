package com.jaymoskingdoms.client.starlight;

import com.jaymoskingdoms.starlight.boss.GatekeeperTalk;
import com.jaymoskingdoms.starlight.boss.StarlightBosses;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;

/** The client side of Eternal Starlight's bosses: their renderers and the Gatekeeper's talk screen. */
public final class StarlightBossesClient {
	private StarlightBossesClient() {
	}

	static void register() {
		GatekeeperOutfits.init();
		EntityRenderers.register(StarlightBosses.THE_GATEKEEPER, TheGatekeeperRenderer::new);
		EntityRenderers.register(StarlightBosses.FALSE_GATEKEEPER, TheGatekeeperRenderer::new);
		EntityRenderers.register(StarlightBosses.GATEKEEPER_IMAGE, TheGatekeeperRenderer::new);
		EntityRenderers.register(StarlightBosses.GAUNTLET_MISSILE, context -> new ThrownItemRenderer<>(context, 0.55F, true));
		EntityRenderers.register(StarlightBosses.MYSTIC_BOLT, context -> new ThrownItemRenderer<>(context, 0.7F, true));
		EntityRenderers.register(StarlightBosses.GATEKEEPER_FIREBALL, context -> new ThrownItemRenderer<>(context, 2.0F, true));
		ClientPlayNetworking.registerGlobalReceiver(GatekeeperTalk.Open.TYPE, (payload, context) ->
			context.client().gui.setScreen(new GatekeeperScreen(payload)));
	}
}
