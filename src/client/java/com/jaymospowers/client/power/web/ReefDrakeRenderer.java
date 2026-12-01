package com.jaymospowers.client.power.web;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.ReefDrake;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * A drake of the Black Reef ({@link ReefDrake}) drawn by GeckoLib: the Black Panther Mod's symbiote dragon (CC0 1.0,
 * {@code licenses/black-panther-mod/}), its model, animations, skin and the glow of its white eyes unchanged
 * ({@code geckolib/models/entity/reef_drake.geo.json}, {@code geckolib/animations/entity/reef_drake.animation.json},
 * {@code textures/entity/reef_drake.png} and {@code reef_drake_glowmask.png}).
 */
public final class ReefDrakeRenderer extends GeoEntityRenderer<ReefDrake, LivingEntityRenderState> {
	public ReefDrakeRenderer(EntityRendererProvider.Context context) {
		super(context, new DefaultedEntityGeoModel<ReefDrake>(JaymosPowers.id("reef_drake")));
		this.withRenderLayer(AutoGlowingGeoLayer::new);
		this.shadowRadius = 1.2F;
	}

	/** It falls as it flies, not tipped over (its own death animation lays it down). */
	@Override
	protected float getDeathMaxRotation(GeoRenderState state) {
		return 0.0F;
	}
}
