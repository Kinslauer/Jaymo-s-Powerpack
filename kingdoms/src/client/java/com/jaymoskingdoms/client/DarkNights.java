package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Moons;
import com.jaymoskingdoms.astronomy.SunMoon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributeProbe;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.MoonPhase;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * (0.7.17) Total Darkness / True Darkness's idea (LGPL-3.0, grondag; remade here, none of its code): moonlight follows
 * the moon. Under a full moon a night looks as it always has; under a new moon the sky gives no light at all, and
 * whatever has no torch or fire near it is pitch black. Unlit caves already are in 26.3. Only where there's a sky
 * (the Overworld), and a lunar event's moon (Blood, Harvest, Blue...) always shines full. The Moon lights the night
 * only while it's up ({@link SunMoon#moonlight}): a first quarter's light goes when it sets at midnight, a last
 * quarter's comes when it rises. Applied to the lightmap each time it's worked out (mixin.moons.DarkNightsMixin).
 *
 * <p>Shader packs light the world themselves and would undo it. (0.7.164) So under Iris the sky light each pack is
 * handed (its lmcoord) is scaled by the same moonlight ({@link ShaderSkyLight}), and shaders stay on all night (Andy:
 * "my players want shaders"; True Darkness Compat's idea, MIT, none of its code). Any pack that reads Minecraft's
 * light levels follows it. Only if that hook didn't take (a newer Iris) does the old way come back: the shader pack is
 * switched off for a dark night and back on at dawn (Andy, 2026-10-14). Iris is reached by reflection, so it isn't a
 * compile dependency.
 *
 * <p>(Hardcore Darkness's ideas, CC0; our own code) The brightness slider no longer lifts a moonless night back to
 * grey: it keeps {@link #BRIGHTNESS_KEPT} of its pull at the darkest, eased in with the night and the waning moon (the
 * lightmap shader lifts every light level at once, so torchlit places at night lose some of the slider too). And the
 * Nether and the End are darker places: their ambient light is cut to {@link #NETHER_AMBIENT} and {@link #END_AMBIENT},
 * and their fog dimmed ({@link #NETHER_FOG}, {@link #END_FOG}; mixin.moons.DarkFogMixin), so a fortress hall is lit by
 * its lava and its fires. Shader packs light those worlds their own way and are left to it.
 */
public final class DarkNights {
	/** Moonlight left in each phase, from full (index 0) round to waxing gibbous (7). */
	static final float[] MOONLIGHT = {1.0F, 0.7F, 0.45F, 0.2F, 0.0F, 0.2F, 0.45F, 0.7F};
	/**
	 * The Sun's height (the y of its direction) where vanilla's day timeline starts dimming the sky light (tick 11270),
	 * and where the night is at its darkest (tick 13140). The night is read off the Sun, not off the sky light factor,
	 * since rain and thunder lower that factor by day too, and a rainy noon was taken for a moonless night.
	 */
	static final float DAY_SUN_Y = 0.4F, NIGHT_SUN_Y = -0.1F;

	/** Past this far into the night (0-1) on a waning moon, shader packs go off (only when {@link ShaderSkyLight} didn't take). */
	static final float SHADERS_OFF_AT = 0.3F;
	/**
	 * (0.7.49) Seconds the night has to stay dark (or light) in a row before shaders are switched. A lightning flash
	 * lights the sky for a moment, which used to flip shaders back on and off with every thunderclap (Andy: "thunder
	 * at night turns shaders on and off, can we remove that").
	 */
	static final int SHADERS_OFF_AFTER = 4, SHADERS_ON_AFTER = 15;
	/** The share of the brightness slider's lift left at a moonless midnight (all of it by day and under a full moon). */
	static final float BRIGHTNESS_KEPT = 0.25F;
	/** The share of their ambient light the Nether and the End keep. */
	static final float NETHER_AMBIENT = 0.4F, END_AMBIENT = 0.4F;
	/** The share of their fog colour the Nether and the End keep, and the least any of its parts goes to. */
	static final float NETHER_FOG = 0.5F, END_FOG = 0.6F, FOG_LEAST = 0.03F;

	/**
	 * Powers' black shell over the sky, all shut, takes this much of whatever light the sky still gives, and this much of the sky light a
	 * shader pack is handed (it goes by its own sun, which is still up there), so noon under it is as dark as midnight.
	 */
	static final float SHELL_TAKES = 0.55F, SHELL_TAKES_SHADERS = 0.93F;

	/** How much of the sky Powers' black shell has shut, as the lightmap last saw it. */
	private static volatile float lastShell;
	/** The night and moonlight the lightmap last saw. */
	private static volatile float lastNight, lastMoon = 1.0F;
	/** A client tick has passed since the lightmap was last worked out ({@link #takeTick}). */
	private static volatile boolean tickPassed;
	/** We switched a shader pack off and owe it back. */
	private static boolean shadersOff;
	/** Seconds in a row the night has disagreed with the shaders' state. */
	private static int streak;

	private DarkNights() {
	}

	/** Each client tick: shader packs off for a dark night, back on when it's over. */
	public static void tick(Minecraft minecraft) {
		tickPassed = true;
		if (minecraft.level == null || minecraft.player == null) {
			// left the world: give the shaders back
			if (shadersOff) {
				Iris.set(true);
				shadersOff = false;
			}
			streak = 0;
			return;
		}
		measure(minecraft, 1.0F);
		if (minecraft.player.tickCount % 20 != 0) {
			return;
		}
		// (0.7.164) shader packs that take our moonlight stay on
		boolean dark = minecraft.level.dimensionType().hasSkyLight() && lastNight > SHADERS_OFF_AT && lastMoon < 1.0F
				&& !ShaderSkyLight.working();
		if (dark == shadersOff || !shadersOff && !Iris.inUse()) {
			streak = 0;
			return;
		}
		if (++streak < (dark ? SHADERS_OFF_AFTER : SHADERS_ON_AFTER)) {
			return;
		}
		streak = 0;
		if (dark) {
			// (0.7.25) quietly, no message (Andy: "no shader disable message")
			if (Iris.set(false)) {
				shadersOff = true;
			}
		} else {
			Iris.set(true);
			shadersOff = false;
		}
	}

	/** Whether the lightmap is due to be worked out again (once a client tick); clears it. */
	public static boolean takeTick() {
		if (!tickPassed) {
			return false;
		}
		tickPassed = false;
		return true;
	}

	/** Whether a shader pack is drawing the world right now (Iris, by reflection; false without it). */
	public static boolean shaderPackOn() {
		return Iris.inUse();
	}

	/** Iris's public API, by reflection. */
	private static final class Iris {
		private static final boolean LOADED = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris");

		static boolean inUse() {
			if (!LOADED) {
				return false;
			}
			try {
				Object api = Class.forName("net.irisshaders.iris.api.v0.IrisApi").getMethod("getInstance").invoke(null);
				return (boolean) api.getClass().getMethod("isShaderPackInUse").invoke(api);
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				return false;
			}
		}

		static boolean set(boolean on) {
			if (!LOADED) {
				return false;
			}
			try {
				Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
				Object api = apiClass.getMethod("getInstance").invoke(null);
				Object config = apiClass.getMethod("getConfig").invoke(api);
				Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig").getMethod("setShadersEnabledAndApply", boolean.class).invoke(config, on);
				return true;
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				com.jaymoskingdoms.JaymosKingdoms.LOGGER.warn("Couldn't switch Iris shaders {}", on ? "on" : "off", e);
				return false;
			}
		}
	}

	/**
	 * (0.7.164) Moonlight for shader packs. Packs light the world from the block and sky light levels Iris hands them
	 * (gl_MultiTexCoord1, read straight or through gl_TextureMatrix[1]); the sky level is multiplied by the uniform
	 * {@code 1 - jaymo_SkyDark}, the same factor the vanilla lightmap gets. So under a new moon the open sky lights a pack's
	 * world no more than a cave roof does, whatever pack it is. Wired in by mixin.iris; all of Iris by reflection.
	 */
	public static final class ShaderSkyLight {
		/**
		 * How much of the sky light the night takes away (0 by day). Darkness rather than light, so a program the
		 * uniform never reaches reads 0 and keeps its full sky light: as light, an unset uniform blacked out the day.
		 */
		static final String UNIFORM = "jaymo_SkyDark";
		/** Iris's shaders asked for the sky light, and the uniform is there to scale it. */
		private static volatile boolean scaled, registered;

		private ShaderSkyLight() {
		}

		static boolean working() {
			return scaled && registered;
		}

		/** The moonlight multiplier this frame: 1 by day, off the Overworld and under a full or event moon. */
		public static double factor() {
			return Mth.lerp(lastNight, 1.0F, lastMoon) * (1.0F - SHELL_TAKES_SHADERS * lastShell);
		}

		/** Iris's stand-in for gl_MultiTexCoord1, with the sky level (y) scaled. */
		public static String scale(String original, String light) {
			scaled = true;
			return "vec4(" + light + " * vec2(1.0, 1.0 - " + UNIFORM + "), 0.0, 1.0)";
		}

		/** Declares the uniform in a shader Iris has just transformed. */
		public static void declare(Object parser, Object tree) {
			try {
				ClassLoader loader = tree.getClass().getClassLoader();
				Class<?> parserClass = Class.forName("io.github.douira.glsl_transformer.ast.transform.ASTParser", false, loader);
				Class<?> pointClass = Class.forName("io.github.douira.glsl_transformer.ast.transform.ASTInjectionPoint", false, loader);
				Object beforeFunctions = pointClass.getField("BEFORE_FUNCTIONS").get(null);
				tree.getClass().getMethod("parseAndInjectNode", parserClass, pointClass, String.class)
						.invoke(tree, parser, beforeFunctions, "uniform float " + UNIFORM + ";");
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				scaled = false;
				com.jaymoskingdoms.JaymosKingdoms.LOGGER.warn("Couldn't give a shader pack the moonlight; dark nights will switch shaders off", e);
			}
		}

		/** Adds the uniform to Iris's common ones, updated every frame. */
		public static void register(Object uniforms) {
			try {
				ClassLoader loader = uniforms.getClass().getClassLoader();
				Class<?> frequencyClass = Class.forName("net.irisshaders.iris.gl.uniform.UniformUpdateFrequency", false, loader);
				Object perFrame = frequencyClass.getField("PER_FRAME").get(null);
				Class.forName("net.irisshaders.iris.gl.uniform.UniformHolder", false, loader)
						.getMethod("uniform1f", frequencyClass, String.class, java.util.function.DoubleSupplier.class)
						.invoke(uniforms, perFrame, UNIFORM, (java.util.function.DoubleSupplier) () -> 1.0 - factor());
				registered = true;
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				registered = false;
				com.jaymoskingdoms.JaymosKingdoms.LOGGER.warn("Couldn't add the moonlight uniform to Iris; dark nights will switch shaders off", e);
			}
		}
	}

	public static void apply(LightmapRenderState state, float partialTicks) {
		Minecraft minecraft = Minecraft.getInstance();
		float ambient = otherworld(minecraft, NETHER_AMBIENT, END_AMBIENT);
		if (ambient < 1.0F) {
			state.ambientColor = new Vector3f(state.ambientColor).mul(ambient);
		}
		if (!measure(minecraft, partialTicks) || state.skyFactor >= 1.0F) {
			return;
		}
		if (com.jaymoskingdoms.client.films.LoreFilmClient.night()) {
			// a lore film's night is its own: bright enough under the moon to read the fight, whatever the real one is
			state.skyFactor = com.jaymoskingdoms.client.films.LoreFilmClient.MOONLIGHT;
			state.skyLightColor = com.jaymoskingdoms.client.films.LoreFilmClient.MOON;
			state.ambientColor = new Vector3f(state.ambientColor).max(com.jaymoskingdoms.client.films.LoreFilmClient.MOON_FILL);
			state.blockLightTint = com.jaymoskingdoms.client.films.LoreFilmClient.FIRELIGHT;
			return;
		}
		state.skyFactor *= Mth.lerp(lastNight, 1.0F, lastMoon) * (1.0F - SHELL_TAKES * lastShell);
		state.brightness *= Mth.lerp(Math.max(lastNight * (1.0F - lastMoon), SHELL_TAKES * lastShell), 1.0F, BRIGHTNESS_KEPT);
	}

	/** {@code nether} in the Nether, {@code end} in the End, else 1. */
	static float otherworld(Minecraft minecraft, float nether, float end) {
		if (minecraft.level == null) {
			return 1.0F;
		}
		return minecraft.level.dimension() == Level.NETHER ? nether : minecraft.level.dimension() == Level.END ? end : 1.0F;
	}

	/** (mixin.moons.DarkFogMixin) The Nether's and End's air fog, dimmed; not under water or in lava. */
	public static void dimFog(Vector4f colour, boolean inFluid) {
		float keep = inFluid ? 1.0F : otherworld(Minecraft.getInstance(), NETHER_FOG, END_FOG);
		if (keep < 1.0F) {
			colour.set(Math.max(FOG_LEAST, colour.x() * keep), Math.max(FOG_LEAST, colour.y() * keep),
				Math.max(FOG_LEAST, colour.z() * keep), colour.w());
		}
	}

	/**
	 * Works out how far into the night it is (0 by day, whatever the weather; 1 once the sky is at its darkest) and how
	 * much moonlight there is, for the lightmap and the shader packs' uniform. Run by the lightmap and every client tick,
	 * so a shader pack never keeps a stale night when the lightmap isn't being worked out. False when nothing darkens.
	 */
	static boolean measure(Minecraft minecraft, float partialTicks) {
		lastShell = minecraft.level == null ? 0.0F : com.jaymoskingdoms.PowersCompat.shell();
		if (minecraft.level == null || !minecraft.level.dimensionType().hasSkyLight()) {
			lastNight = 0.0F;
			return false;
		}
		if (com.jaymoskingdoms.client.films.LoreFilmClient.night()) {
			// the film sets its own night light (apply); shader packs are left as they are
			lastNight = 0.0F;
			return true;
		}
		if (com.jaymoskingdoms.wither.WitherNight.clientOn) {
			// a Wither lives: the sky is at its darkest, day or night, until it dies
			lastNight = 1.0F;
			lastMoon = 0.0F;
			return true;
		}
		EnvironmentAttributeProbe probe = minecraft.gameRenderer.mainCamera().attributeProbe();
		float sunY = Mth.cos(probe.getValue(EnvironmentAttributes.SUN_ANGLE, partialTicks) * Mth.DEG_TO_RAD);
		float night = Mth.clamp((DAY_SUN_Y - sunY) / (DAY_SUN_Y - NIGHT_SUN_Y), 0.0F, 1.0F);
		if (night <= 0.0F) {
			lastNight = 0.0F;
			return lastShell > 0.0F;
		}
		float moon = MOONLIGHT[0];
		if (Moons.clientShown == Moons.Moon.NONE) {
			MoonPhase phase = probe.getValue(EnvironmentAttributes.MOON_PHASE, partialTicks);
			moon = MOONLIGHT[Math.floorMod(phase.index(), MOONLIGHT.length)];
		}
		moon *= SunMoon.moonlight(probe.getValue(EnvironmentAttributes.MOON_ANGLE, partialTicks));
		lastNight = night;
		lastMoon = moon;
		return true;
	}
}
