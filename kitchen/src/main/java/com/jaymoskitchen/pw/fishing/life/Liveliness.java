package com.jaymoskitchen.pw.fishing.life;

import com.jaymoskitchen.pw.core.Solar;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.WeatherData;

/**
 * How lively the fish are now, one rule for every kind: 1 by day, less at night, most at dawn and dusk, and astir in the minutes
 * before rain, as real fish feel it coming. Gulps, grubbing and leaps come this many times as often, so the water itself says when
 * to fish. Adapted from Hands On Fishing by Pocky (MIT, licenses/hands-on-fishing).
 */
final class Liveliness {
	/** Sunrise and sunset (day ticks), and how far either side of them the fish are astir. */
	private static final int DAWN = 23500, DUSK = 12500, TWILIGHT = 1800;
	/** This much livelier at the height of dawn or dusk; by night; and while it rains. */
	private static final float TWILIGHT_GAIN = 2.0F, NIGHT = 0.7F, RAINING = 1.3F;
	/** How long before rain the fish feel it (ticks), and how much livelier they are then. */
	private static final int BEFORE_RAIN = 6000;
	private static final float RAIN_COMING = 2.0F;

	private Liveliness() {
	}

	static float of(ServerLevel level) {
		int day = (int) Solar.dayTime(level);
		float time = (day > 13500 && day < 22500 ? NIGHT : 1.0F) + TWILIGHT_GAIN * Math.max(near(day, DAWN), near(day, DUSK));
		if (level.isRaining()) {
			return time * RAINING;
		}
		WeatherData weather = level.getWeatherData();
		boolean comes = weather.getClearWeatherTime() <= 0 && weather.getRainTime() > 0 && weather.getRainTime() < BEFORE_RAIN;
		return comes ? time * RAIN_COMING : time;
	}

	/** 1 at {@code peak}, falling smoothly to 0 at {@link #TWILIGHT} either side of it (the day wraps round). */
	private static float near(int day, int peak) {
		int off = Math.abs(day - peak);
		off = Math.min(off, 24000 - off);
		if (off >= TWILIGHT) {
			return 0.0F;
		}
		float t = 1.0F - (float) off / TWILIGHT;
		return t * t * (3.0F - 2.0F * t);
	}
}
