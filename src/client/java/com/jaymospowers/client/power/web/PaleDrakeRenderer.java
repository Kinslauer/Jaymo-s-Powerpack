package com.jaymospowers.client.power.web;

import com.jaymospowers.power.web.DrakeBody;
import com.jaymospowers.power.web.PaleDrake;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** The {@link PaleDrake}: a drake's own body ({@link DrakeArt}), gone pale. */
public final class PaleDrakeRenderer extends DrakeArt<PaleDrake> {
	public PaleDrakeRenderer(EntityRendererProvider.Context context) {
		super(context, DrakeBody.SCALE, 1.2F, true);
	}
}
