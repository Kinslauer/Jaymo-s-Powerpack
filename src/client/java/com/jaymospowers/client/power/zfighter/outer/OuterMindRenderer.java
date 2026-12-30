package com.jaymospowers.client.power.zfighter.outer;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.outer.OuterMind;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** The face the living world puts up (its model, movements and skin: {@code tools/gen_outer_mind.py}). */
public final class OuterMindRenderer extends GeoEntityRenderer<OuterMind, LivingEntityRenderState> {
	private static final float SCALE = 1.35F;

	private OuterMindRenderer(EntityRendererProvider.Context context) {
		super(context, new DefaultedEntityGeoModel<OuterMind>(JaymosPowers.id("ommer_mind")));
		this.withRenderLayer(AutoGlowingGeoLayer::new);
		this.withScale(SCALE);
		this.shadowRadius = 0.0F;
	}

	public static void init() {
		EntityRendererRegistry.register(OuterMind.TYPE, OuterMindRenderer::new);
	}
}
