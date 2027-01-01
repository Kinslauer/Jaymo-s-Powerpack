package com.jaymospowers.client.power.web;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.PaleDrake;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** The {@link PaleDrake}: a drake's own model and movements ({@link ReefDrakeRenderer}) in a pale skin ({@code textures/entity/pale_drake.png}). */
public final class PaleDrakeRenderer extends GeoEntityRenderer<PaleDrake, LivingEntityRenderState> {
	public PaleDrakeRenderer(EntityRendererProvider.Context context) {
		super(context, new DefaultedEntityGeoModel<PaleDrake>(JaymosPowers.id("reef_drake")).withAltTexture(JaymosPowers.id("pale_drake")));
		this.withRenderLayer(AutoGlowingGeoLayer::new);
		this.shadowRadius = 1.2F;
	}
}
