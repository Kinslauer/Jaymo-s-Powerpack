package com.jaymoskingdoms.client.soulslike;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.inhabitants.InhabitantRenderer;
import com.jaymoskingdoms.soulslike.DecayingKing;
import com.jaymoskingdoms.soulslike.ShadowOrb;
import com.jaymoskingdoms.soulslike.Souls;
import com.jaymoskingdoms.soulslike.WitheredDemon;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.state.EntityRenderState;

/** Soulslike Weaponry's Decaying King, Withered Demon and shadow orb, drawn from their own GeckoLib models. */
public final class SoulsClient {
	private SoulsClient() {
	}

	public static void register() {
		// (the king's head moves only with his moves: his animations hold it)
		EntityRenderers.register(Souls.DECAYING_KING, ctx -> new InhabitantRenderer<DecayingKing>(ctx, "decaying_king", 1.0F, 1.5F, null));
		EntityRenderers.register(Souls.WITHERED_DEMON, ctx -> new InhabitantRenderer<WitheredDemon>(ctx, "withered_demon", 1.0F, 0.6F, "head"));
		EntityRenderers.register(Souls.SHADOW_ORB, OrbRenderer::new);
	}

	static final class OrbRenderer extends GeoEntityRenderer<ShadowOrb, EntityRenderState> {
		OrbRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<ShadowOrb>(JaymosKingdoms.id("shadow_orb")));
		}
	}
}
