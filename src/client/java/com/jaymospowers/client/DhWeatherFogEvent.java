package com.jaymospowers.client;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeFogRenderEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiMutableFogRenderParam;
import java.awt.Color;
import net.minecraft.util.Mth;

/**
 * Distant Horizons' fog, each frame before it is drawn ({@link DhWeatherFog}): as Minecraft's fog closes in, its far
 * fog thickens towards solid and takes Minecraft's fog colour, so the far land sinks into the same rain or sea fog as
 * the chunks in front of it. The settings it starts from are rebuilt by the mod every frame, so nothing carries over.
 * Only loaded when the mod is there.
 */
final class DhWeatherFogEvent extends DhApiBeforeFogRenderEvent {
	static void bind() {
		DhApi.events.bind(DhApiBeforeFogRenderEvent.class, new DhWeatherFogEvent());
	}

	@Override
	public void beforeRender(DhApiCancelableEventParam<EventParam> event) {
		float t = DhWeatherFog.closeIn();
		float[] colour = DhWeatherFog.colour();
		if (t <= 0.001F || colour == null) {
			return;
		}
		DhApiMutableFogRenderParam fog = event.value.getFogRenderParam();
		fog.setFarFogMinThickness(Mth.lerp(t, fog.getFarFogMinThickness(), 1.0F));
		fog.setFarFogMaxThickness(Mth.lerp(t, fog.getFarFogMaxThickness(), 1.0F));
		Color own = fog.getFogColor();
		if (own == null) {
			own = Color.GRAY;
		}
		fog.setFogColor(new Color(
			Mth.clamp(Mth.lerp(t, own.getRed() / 255.0F, colour[0]), 0.0F, 1.0F),
			Mth.clamp(Mth.lerp(t, own.getGreen() / 255.0F, colour[1]), 0.0F, 1.0F),
			Mth.clamp(Mth.lerp(t, own.getBlue() / 255.0F, colour[2]), 0.0F, 1.0F),
			own.getAlpha() / 255.0F));
	}
}
