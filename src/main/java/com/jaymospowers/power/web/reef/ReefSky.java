package com.jaymospowers.power.web.reef;

import com.jaymospowers.power.web.ReefWorld;
import net.minecraft.util.ARGB;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

/**
 * The light on the Black Reef: none but what you carry, until its heart beats ({@code ReefHeart}) and the whole land shows red for a few
 * seconds; and by the star in its belly there's always light. How much there is of each is worked out on the client for where its eye
 * is (client {@code ReefLight}), and it's laid over the world's own dark here.
 */
public final class ReefSky {
	private static final int BEAT = 0xC2402F, BEAT_FOG = 0x5A120E, BEAT_SKY = 0x2A0606, STAR = 0xD88A4C, STAR_FOG = 0x7A3410;

	private static volatile float beat, star;

	private ReefSky() {
	}

	/** How much of the beat's light and of the star's there is at the eye (0 to 1 each). */
	public static void at(float beatLight, float starLight) {
		beat = beatLight;
		star = starLight;
	}

	/** (From the environment's own layers, for every level as it's made.) */
	public static void addLayers(EnvironmentAttributeSystem.Builder builder, Level level) {
		if (!level.isClientSide() || !ReefWorld.is(level) && !com.jaymospowers.power.zfighter.dimmet.Dimmet.is(level)) {
			return;
		}
		Vector3f red = ARGB.vector3fFromRGB24(BEAT), redFog = ARGB.vector3fFromRGB24(BEAT_FOG), redSky = ARGB.vector3fFromRGB24(BEAT_SKY),
			warm = ARGB.vector3fFromRGB24(STAR), warmFog = ARGB.vector3fFromRGB24(STAR_FOG);
		builder.addTimeBasedLayer(EnvironmentAttributes.AMBIENT_LIGHT_COLOR, (light, tick) -> {
			var out = beat <= 0.0F ? light : ARGB.srgbLerp(beat, light, red);
			return star <= 0.0F ? out : ARGB.srgbLerp(star, out, warm);
		});
		builder.addTimeBasedLayer(EnvironmentAttributes.FOG_COLOR, (fog, tick) -> {
			var out = beat <= 0.0F ? fog : ARGB.srgbLerp(beat, fog, redFog);
			return star <= 0.0F ? out : ARGB.srgbLerp(star, out, warmFog);
		});
		builder.addTimeBasedLayer(EnvironmentAttributes.SKY_COLOR, (sky, tick) -> {
			var out = beat <= 0.0F ? sky : ARGB.srgbLerp(beat, sky, redSky);
			return star <= 0.0F ? out : ARGB.srgbLerp(star, out, warmFog);
		});
	}
}
