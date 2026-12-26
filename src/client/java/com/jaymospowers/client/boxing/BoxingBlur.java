package com.jaymospowers.client.boxing;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.fight.Counters;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * (Jung) The blur a boxer's counter leaves on the one it hits ({@link Counters#BLUR}): a pale haze over the world, drawn
 * under the whole HUD so the crosshair and the bars stay sharp, fading out over its last {@link #FADE_TICKS}. Players who get
 * motion sick can swap it for a dark frame round the edges (the "Boxing: blur or vignette" key, unbound by default, or the
 * Settings page; the choice is kept in {@code config/jaymospowers-boxing.properties}).
 */
public final class BoxingBlur {
	/** The haze: its colour, and how opaque at full (0-255). */
	static final int HAZE_COLOR = 0xD4D6DC, HAZE_ALPHA = 150;
	/** The vignette: its colour, how opaque at the very edge (0-255), and how far in it reaches (a share of the screen's height). */
	static final int VIGNETTE_COLOR = 0x000000, VIGNETTE_ALPHA = 215;
	static final float VIGNETTE_REACH = 0.38F;
	/** The steps the vignette's sides are drawn in. */
	static final int VIGNETTE_BANDS = 10;
	/** The blur fades out over its last ticks. */
	static final float FADE_TICKS = 10.0F;

	private static final String FILE = "jaymospowers-boxing.properties";
	private static final String VIGNETTE = "vignette";

	/** A dark frame in place of the haze. */
	private static boolean vignette;

	private BoxingBlur() {
	}

	public static void init() {
		vignette = Boolean.parseBoolean(load().getProperty(VIGNETTE, "false"));
		KeyMapping key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.boxing_blur", InputConstants.UNKNOWN.getType(),
			InputConstants.UNKNOWN.getValue(), JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			boolean pressed = false;
			while (key.consumeClick()) {
				pressed = true;
			}
			if (pressed) {
				setVignette(!vignette);
			}
		});
		HudElementRegistry.addFirst(JaymosPowers.id("boxing_blur"), BoxingBlur::draw);
	}

	/** Whether a counter leaves the dark vignette instead of the blur. */
	public static boolean vignette() {
		return vignette;
	}

	/** Swaps the blur for the vignette or back, and keeps the pick. */
	public static void setVignette(boolean on) {
		vignette = on;
		Properties state = load();
		state.setProperty(VIGNETTE, Boolean.toString(on));
		save(state);
	}

	/** The blur: a haze over the world, or the vignette. */
	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		Long until = player.getAttached(Counters.BLUR);
		if (until == null) {
			return;
		}
		float left = until - player.level().getGameTime() - delta.getGameTimeDeltaPartialTick(false);
		if (left <= 0.0F) {
			return;
		}
		float strength = Mth.clamp(left / FADE_TICKS, 0.0F, 1.0F);
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		if (!vignette) {
			// the haze follows the game's Distortion Effects slider (Andy's accessibility picks, 2026-12-19)
			graphics.fill(0, 0, w, h, Math.round(HAZE_ALPHA * strength * com.jaymospowers.client.MotionSettings.distortion()) << 24 | HAZE_COLOR);
			return;
		}
		int alpha = Math.round(VIGNETTE_ALPHA * strength);
		if (alpha <= 0) {
			return;
		}
		int edge = Math.round(h * VIGNETTE_REACH);
		int solid = alpha << 24 | VIGNETTE_COLOR;
		graphics.fillGradient(0, 0, w, edge, solid, VIGNETTE_COLOR);
		graphics.fillGradient(0, h - edge, w, h, VIGNETTE_COLOR, solid);
		// the sides, in steps (a gradient only runs top to bottom)
		int band = Mth.ceil(edge / (float)VIGNETTE_BANDS);
		for (int i = 0; i < VIGNETTE_BANDS; i++) {
			int shade = Math.round(alpha * (1.0F - i / (float)VIGNETTE_BANDS)) << 24 | VIGNETTE_COLOR;
			graphics.fill(i * band, 0, (i + 1) * band, h, shade);
			graphics.fill(w - (i + 1) * band, 0, w - i * band, h, shade);
		}
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}

	private static Properties load() {
		Properties state = new Properties();
		if (Files.exists(path())) {
			try (InputStream in = Files.newInputStream(path())) {
				state.load(in);
			} catch (IOException e) {
				JaymosPowers.LOGGER.warn("Couldn't read {}", path(), e);
			}
		}
		return state;
	}

	private static void save(Properties state) {
		try (OutputStream out = Files.newOutputStream(path())) {
			state.store(out, "Jaymo's Powers: boxing (vignette=true swaps the blur for a dark frame)");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't write {}", path(), e);
		}
	}
}
