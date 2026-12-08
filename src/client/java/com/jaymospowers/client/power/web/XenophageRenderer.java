package com.jaymospowers.client.power.web;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.Xenophage;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * GeckoLib 5 renderer for the {@link Xenophage} symbiote-hunter mob (model and texture ported from Symbiotes
 * Unleashed by Sev Champion / AiroSheanX64, with author permission).
 */
public final class XenophageRenderer extends GeoEntityRenderer<Xenophage, LivingEntityRenderState> {
	public XenophageRenderer(EntityRendererProvider.Context context) {
		super(context, new DefaultedEntityGeoModel<Xenophage>(JaymosPowers.id("xenophage")));
		this.shadowRadius = 1.1F;
	}
}
