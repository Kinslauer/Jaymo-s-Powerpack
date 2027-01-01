package com.jaymospowers.client.power.web;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.PaleDrake;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** The {@link PaleDrake}: the Black Panther Mod's symbiote dragon (CC0 1.0, {@code licenses/black-panther-mod/}) in a pale skin ({@code textures/entity/pale_drake.png}). */
public final class PaleDrakeRenderer extends GeoEntityRenderer<PaleDrake, LivingEntityRenderState> {
	public PaleDrakeRenderer(EntityRendererProvider.Context context) {
		super(context, new DefaultedEntityGeoModel<PaleDrake>(JaymosPowers.id("reef_drake")).withAltTexture(JaymosPowers.id("pale_drake")));
		this.withRenderLayer(AutoGlowingGeoLayer::new);
		this.shadowRadius = 1.2F;
	}
}
