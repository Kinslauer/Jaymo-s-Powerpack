package com.jaymospowers.client.power.chrono;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.FilmPrefs;
import com.jaymospowers.client.HandsOff;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.MotionSettings;
import com.jaymospowers.client.UltimateCinematic;
import com.jaymospowers.power.chrono.ChronoGlimpse;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * The window in the tunnel's wall: where it is along the wall, the picture in it ({@link ChronoGlimpse}, painted once off the
 * game's thread), and the runner's steering. Lean at it with the strafe keys once it's near and you go through at once;
 * otherwise the tunnel swings you into it as the film ends. Only the trip's leader steers: those who follow land when they do. {@link ChronoWormholeArt} draws it.
 */
final class ChronoWindow {
	/** The shares of the film at which it shows in the distance and draws level, and how far along the tunnel it is then (blocks). */
	private static final float SEEN = 0.2F, LEVEL = 0.875F;
	private static final double FAR = 60.0, NEAR = 7.0;
	/** Where it stays with Reduced motion on, opening there instead of rushing up (blocks). */
	private static final double STILL = 14.0;
	/** Near enough to steer into (blocks), how far you must lean at it (of 1), and how quickly a lean builds (a tick). */
	private static final double REACH = 34.0;
	private static final float LEAN = 0.6F, LEAN_EASE = 0.28F;
	/** Going through takes this long (ticks). */
	private static final int THROUGH = 10;

	private static @Nullable Identifier picture;
	private static int trips;
	private static float side = 1.0F, lean, leanO;
	private static int length, through = -1;
	private static boolean running, leads, told;

	private ChronoWindow() {
	}

	/** A trip's film starts, {@code ticks} long; {@code leading}: it's yours to steer. */
	static void begin(Minecraft minecraft, int ticks, boolean leading) {
		end();
		running = true;
		leads = leading;
		told = false;
		length = ticks;
		side = minecraft.player != null && minecraft.player.getRandom().nextBoolean() ? 1.0F : -1.0F;
	}

	/** The film is over: the picture goes. */
	static void end() {
		trips++;
		running = false;
		through = -1;
		lean = leanO = 0.0F;
		if (picture != null) {
			Minecraft.getInstance().getTextureManager().release(picture);
			picture = null;
		}
	}

	/** The land at the far end has come: painted in the background, then shown. */
	static void show(ChronoGlimpse.View view) {
		if (!running || view.cells().length < ChronoGlimpse.SIZE * ChronoGlimpse.SIZE * ChronoGlimpse.CELL) {
			return;
		}
		int trip = trips;
		int w = LowEndMode.on() ? 96 : 192, h = w * 10 / 16;
		Minecraft minecraft = Minecraft.getInstance();
		CompletableFuture.supplyAsync(() -> ChronoGlimpsePainter.paint(view, w, h), Util.backgroundExecutor()).thenAcceptAsync(pixels -> {
			if (trip != trips) {
				return;
			}
			NativeImage image = new NativeImage(w, h, false);
			for (int i = 0; i < pixels.length; i++) {
				image.setPixel(i % w, i / w, pixels[i]);
			}
			Identifier id = JaymosPowers.id("chrono_window/" + trip);
			minecraft.getTextureManager().register(id, new DynamicTexture(id::toString, image));
			picture = id;
		}, minecraft).exceptionally(e -> {
			JaymosPowers.LOGGER.warn("The wormhole's window couldn't be painted", e);
			return null;
		});
	}

	static void tick(Minecraft minecraft) {
		if (!running) {
			return;
		}
		if (leads && !told && minecraft.player != null) {
			// said here, not as it begins: with films off a trip begins and ends at once, with nothing to steer
			told = true;
			minecraft.player.sendOverlayMessage(Component.translatable("message.jaymospowers.chrono.window",
				(side > 0 ? minecraft.options.keyRight : minecraft.options.keyLeft).getTranslatedKeyMessage()));
		}
		leanO = lean;
		float want = !leads ? 0.0F : (HandsOff.raw(minecraft.options.keyRight) ? 1.0F : 0.0F) - (HandsOff.raw(minecraft.options.keyLeft) ? 1.0F : 0.0F);
		lean += (want - lean) * LEAN_EASE;
		if (through >= 0) {
			if (++through >= THROUGH) {
				UltimateCinematic.finish();
			}
			return;
		}
		float t = UltimateCinematic.progress(0.0F);
		if (t * length >= length - THROUGH || lean * side >= LEAN && t > SEEN && along(t) <= REACH) {
			through = 0;
		}
	}

	/** Where the window is along the tunnel (blocks ahead of the camera), {@code t} through the film. */
	static double along(float t) {
		if (MotionSettings.reduced()) {
			return STILL;
		}
		// up fast out of the distance, then slower as it draws level, so there's time to see in and to lean at it
		double left = 1.0 - Mth.clamp((t - SEEN) / (LEVEL - SEEN), 0.0F, 1.0F);
		return NEAR + (FAR - NEAR) * left * left;
	}

	/** How far open it is (0-1), {@code t} through the film. */
	static float open(float t) {
		return Mth.clamp((t - SEEN) / 0.06F, 0.0F, 1.0F);
	}

	/** How far through it the runner is (0-1); with Reduced motion on, a cut from the tunnel to the view. */
	static float through(float partial) {
		return through < 0 ? 0.0F : FilmPrefs.cut(Mth.clamp((through + partial) / THROUGH, 0.0F, 1.0F));
	}

	/** How far the tunnel leans with the runner (-1 left to 1 right; not at all with Reduced motion on). */
	static float lean(float partial) {
		return MotionSettings.reduced() ? 0.0F : Mth.lerp(partial, leanO, lean);
	}

	/** Which wall it's in: 1 the right, -1 the left. */
	static float side() {
		return side;
	}

	/** The painted land, or null until it has come. */
	static @Nullable Identifier picture() {
		return picture;
	}
}
