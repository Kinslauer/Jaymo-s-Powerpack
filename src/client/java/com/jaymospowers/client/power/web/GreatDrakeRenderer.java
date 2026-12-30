package com.jaymospowers.client.power.web;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.GreatDrake;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** The great drake ({@link GreatDrake}): a drake's own model, skin and glow ({@link ReefDrakeRenderer}), {@link GreatDrake#SCALE} times the size. */
public final class GreatDrakeRenderer extends GeoEntityRenderer<GreatDrake, LivingEntityRenderState> {
	public GreatDrakeRenderer(EntityRendererProvider.Context context) {
		super(context, new DefaultedEntityGeoModel<GreatDrake>(JaymosPowers.id("reef_drake")));
		this.withRenderLayer(AutoGlowingGeoLayer::new);
		this.withScale(GreatDrake.SCALE);
		this.shadowRadius = 0.0F;
	}

	/** It falls as it flies, not tipped over (its own death animation lays it down). */
	@Override
	protected float getDeathMaxRotation(GeoRenderState state) {
		return 0.0F;
	}
}
