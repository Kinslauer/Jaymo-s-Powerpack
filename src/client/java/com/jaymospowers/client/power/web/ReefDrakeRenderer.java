package com.jaymospowers.client.power.web;

import com.jaymospowers.power.web.DrakeBody;
import com.jaymospowers.power.web.ReefDrake;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** A drake of the Black Reef ({@link ReefDrake}), drawn by {@link DrakeArt}. */
public final class ReefDrakeRenderer extends DrakeArt<ReefDrake> {
	public ReefDrakeRenderer(EntityRendererProvider.Context context) {
		super(context, DrakeBody.SCALE, 1.2F);
	}
}
