package com.jaymoskingdoms.client.disasters;

import com.jaymoskingdoms.Soundscape;
import com.jaymoskingdoms.client.WorldLoop;
import com.jaymoskingdoms.disasters.SnowSounds;
import com.jaymoskingdoms.disasters.Snowfall;
import com.jaymoskingdoms.disasters.Storms;
import com.jaymoskingdoms.sailing.Winds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * What the snow sounds like (Hoarfrost by Pocky, MIT; its CC0 recordings, {@link SnowSounds}), on this side only, in
 * cold land where it can snow:
 * <ul>
 * <li><b>The hush</b>: a soft hiss under falling snow that grows with the grade ({@link Snowfall}).</li>
 * <li><b>The wind</b>: a cold wind that swells with the gusts and the wind's strength (less in the lee), a storm's roar
 * from a light blizzard up, and a howl in a blizzard or a gale. Gusts come as their own rushes past you.</li>
 * <li><b>Indoors</b>: all of it muffled, quieter and lower.</li>
 * </ul>
 * Footsteps are the server's ({@code SnowStepMixin}).
 */
public final class SnowSoundsClient {
	/** The beds' loudest: the hush, the cold wind, the storm and the howl. */
	static final float HUSH = 0.14F, WIND = 0.35F, STORM = 0.45F, HOWL = 0.5F;
	/** The cold wind starts at this wind (after shelter) and is full at this one; the howl comes in from this one. */
	static final float WIND_FROM = 0.5F, WIND_FULL = 1.1F, HOWL_WIND = 1.1F;
	/** Indoors the beds are this loud and this much lower. */
	static final float MUFFLED = 0.25F, MUFFLED_PITCH = 0.8F;
	/** A gust's rush plays when the gust rises past this, from this much wind. */
	static final float GUST_AT = 1.22F, GUST_WIND = 0.7F, GUST_VOLUME = 0.5F;

	private static float hush, wind, storm, howl, pitch = 1.0F, lastGust = 1.0F;

	private SnowSoundsClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(SnowSoundsClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused() || SnowSounds.BREEZE == null) {
			return;
		}
		hush = wind = storm = howl = 0.0F;
		if (level.dimension() != Level.OVERWORLD) {
			return;
		}
		Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		BlockPos at = BlockPos.containing(eye);
		if (!level.getBiome(at).value().coldEnoughToSnow(at, level.getSeaLevel())) {
			lastGust = 1.0F;
			return;
		}
		boolean enclosed = Soundscape.enclosed(level, eye);
		float muffle = enclosed ? MUFFLED : 1.0F;
		pitch = enclosed ? MUFFLED_PITCH : 1.0F;
		float grade = SnowfallClient.grade;
		float blow = Winds.clientStrength(level, eye.x, eye.z) * Math.min(1.0F, Winds.shelter(level, eye.x, eye.y, eye.z));
		hush = HUSH * Mth.clamp(grade / Snowfall.HEAVY, 0.0F, 1.0F) * muffle;
		wind = WIND * Mth.clamp((blow - WIND_FROM) / (WIND_FULL - WIND_FROM), 0.0F, 1.0F) * muffle;
		storm = STORM * Mth.clamp((grade - 4.5F) / 1.5F, 0.0F, 1.0F) * muffle;
		howl = HOWL * Math.max(Mth.clamp((grade - 5.5F) / 1.5F, 0.0F, 1.0F), Mth.clamp((blow - HOWL_WIND) / 0.3F, 0.0F, 1.0F)) * muffle;
		WorldLoop.keep("snow_hush", SnowSounds.BREEZE.value(), SoundSource.WEATHER, () -> hush, () -> 0.8F * pitch);
		WorldLoop.keep("snow_wind", SnowSounds.WIND.value(), SoundSource.WEATHER, () -> wind, () -> pitch);
		WorldLoop.keep("snow_storm", SnowSounds.STORM.value(), SoundSource.WEATHER, () -> storm, () -> pitch);
		WorldLoop.keep("snow_howl", SnowSounds.HOWL.value(), SoundSource.WEATHER, () -> howl, () -> pitch);
		// a gust rushes past from upwind
		float gust = Winds.gust(level, eye.x, eye.z, Storms.clientWindAngle);
		if (lastGust < GUST_AT && gust >= GUST_AT && blow >= GUST_WIND) {
			double ux = -Math.cos(Storms.clientWindAngle) * 10.0, uz = -Math.sin(Storms.clientWindAngle) * 10.0;
			level.playLocalSound(eye.x + ux, eye.y + 2.0, eye.z + uz, SnowSounds.GUST.value(), SoundSource.WEATHER, GUST_VOLUME * muffle,
				pitch * (0.9F + level.getRandom().nextFloat() * 0.2F), false);
		}
		lastGust = gust;
	}
}
