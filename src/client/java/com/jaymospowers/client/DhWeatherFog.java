package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.fog.FogData;

/**
 * Distant Horizons (in the pack since 2026-12-01) draws its far land with its own fog and never looks at Minecraft's.
 * When our weather closes the view in (a downpour's grey few dozen blocks, a sea fog bank, a sandstorm, the Nightfall's
 * miasma, the Long Dark; Kingdoms' fog mixins), every real chunk inside the render distance goes grey while the far
 * land past it stays sharp. Andy's clip of 2026-12-03 00:01, in a storm at night: a round grey hole the size of the
 * render distance, ringed by clear far land, its cut edge hanging down in long streaks.
 * <p>
 * {@link com.jaymospowers.client.mixin.FarFogEdgeMixin} keeps the fog Minecraft settled on each frame (after every
 * mod's fog mixin has had its say). Here that becomes how closed-in the view is at the render distance's edge, where
 * Distant Horizons' land begins, and {@link DhWeatherFogEvent} thickens its far fog to match and takes the same colour.
 * Clear weather leaves its fog exactly as its settings say. Nothing happens without the mod.
 */
public final class DhWeatherFog {
	/** The fog Minecraft settled on this frame, and the render distance it was set up for (chunks). Render thread only. */
	private static FogData fog;
	private static int renderChunks;

	private DhWeatherFog() {
	}

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded("distanthorizons")) {
			return;
		}
		try {
			DhWeatherFogEvent.bind();
		} catch (RuntimeException | LinkageError e) {
			JaymosPowers.LOGGER.warn("Couldn't match Distant Horizons' far fog to the weather", e);
		}
	}

	/** From {@link com.jaymospowers.client.mixin.FarFogEdgeMixin}: this frame's fog. */
	public static void record(FogData settled, int renderDistanceInChunks) {
		fog = settled;
		renderChunks = renderDistanceInChunks;
	}

	/**
	 * How closed-in Minecraft's fog is where the far land starts, 0..1: 0 while the fog's end lies at twice the render
	 * distance or further (any ordinary day, which Distant Horizons' own fog handles), 1 once it ends inside the render
	 * distance, so nothing past it could be seen at all.
	 */
	static float closeIn() {
		FogData settled = fog;
		if (settled == null || renderChunks <= 0) {
			return 0.0F;
		}
		float edge = renderChunks * 16.0F;
		float end = settled.environmentalEnd;
		if (end >= edge * 2.0F) {
			return 0.0F;
		}
		if (end <= edge) {
			return 1.0F;
		}
		return 1.0F - (end - edge) / edge;
	}

	/** This frame's fog colour, red, green, blue 0..1 (null before the first frame). */
	static float[] colour() {
		FogData settled = fog;
		return settled == null ? null : new float[] {settled.color.x(), settled.color.y(), settled.color.z()};
	}
}
