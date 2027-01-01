package com.jaymospowers.client.power.web;

import com.jaymospowers.power.web.DrakeBody;
import com.jaymospowers.power.web.GreatDrake;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** The great drake ({@link GreatDrake}): a drake's own body ({@link DrakeArt}) at {@link DrakeBody#GREAT_SCALE}. */
public final class GreatDrakeRenderer extends DrakeArt<GreatDrake> {
	public GreatDrakeRenderer(EntityRendererProvider.Context context) {
		super(context, DrakeBody.GREAT_SCALE, 0.0F);
	}
}
