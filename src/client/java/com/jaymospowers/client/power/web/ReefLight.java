package com.jaymospowers.client.power.web;

import com.jaymospowers.power.web.ReefHeart;
import com.jaymospowers.power.web.ReefWorld;
import com.jaymospowers.power.web.reef.ReefLand;
import com.jaymospowers.power.web.reef.ReefShape;
import com.jaymospowers.power.web.reef.ReefSky;
import com.jaymospowers.power.zfighter.dimmet.Dimmet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** How light it is on the Black Reef where your eye is: its heart's beat as it climbs past you, and the star's own light down in the belly. */
public final class ReefLight {
	// ---- tuning ----
	/** The beat reaches the top of the world here (blocks high). */
	private static final double TOP = 170.0;
	/** The star's light is full this near its middle and gone this far off (blocks), and it's never more than this. */
	private static final double NEAR = 40.0, FAR = 135.0;
	private static final float MOST = 0.62F;
	/** What a shader pack is told of it: this much of the beat, and of the star's. */
	private static final float SIGHT = 0.8F;

	/** How much of the beat there is to see on Dimmet. */
	private static final float ACROSS = 0.3F;

	private static float sight;

	private ReefLight() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(ReefLight::tick);
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level != null && Dimmet.is(minecraft.level)) {
			// (the Reef hangs half over the edge of its sky, and lights it a little when it beats)
			float beat = ReefHeart.glow(minecraft.level.getGameTime(), 0.5) * ACROSS;
			ReefSky.at(beat, 0.0F);
			sight = beat * SIGHT;
			return;
		}
		if (minecraft.level == null || !ReefWorld.is(minecraft.level)) {
			if (sight != 0.0F) {
				sight = 0.0F;
				ReefSky.at(0.0F, 0.0F);
			}
			return;
		}
		Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		float beat = ReefHeart.glow(minecraft.level.getGameTime(), (eye.y - ReefShape.BOTTOM) / (TOP - ReefShape.BOTTOM));
		float star = 0.0F;
		if (eye.y < ReefShape.BELLY_Y + ReefShape.BELLY_HIGH + 12.0) {
			double off = eye.distanceTo(ReefLand.STAR);
			star = MOST * (float) Mth.clamp((FAR - off) / (FAR - NEAR), 0.0, 1.0);
		}
		ReefSky.at(beat, star);
		sight = Math.max(beat, star) * SIGHT;
	}

	/** How well you'd have to see in the dark for it to look as light as it is there (0 to 1): what a shader pack is told. */
	public static float sight() {
		return sight;
	}
}
