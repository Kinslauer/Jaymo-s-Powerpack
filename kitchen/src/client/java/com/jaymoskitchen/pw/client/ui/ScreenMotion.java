package com.jaymoskitchen.pw.client.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Screens that move on show it (Andy, 2026-12-16: "any screen that progresses should animate, either a slide or highlight so
 * players know"). A step, a page or a carousel turn {@link Slide}s its contents in (Next from the right, Back from the left)
 * while the window's frame and title stay put; a pop-up that hands over to the next one of its kind (the next key clash)
 * slides in and its edge {@link Flash}es gold once; a talk screen's new line rises and fades in ({@link Slide#rise}).
 *
 * <p>Vanilla+'s (Kitchen's) copy of Powers' class. The "Screen motion" switch on Powers' Settings page turns it all off (screens then change
 * at once); it's kept as a file in the config folder ({@link #OFF_FILE}) that every copy reads. Vanilla+ alone, without
 * Powers, has no Settings page, so {@code /screenmotion on|off} sets it there ({@link #init}).
 */
public final class ScreenMotion {
	/** How long a slide takes, and a flash. */
	public static final long SLIDE_MS = 200, FLASH_MS = 550;
	/** The file that turns screen motion off (shared by the three mods). */
	public static final String OFF_FILE = "jaymospowers-screen-motion-off";
	/** How far a slide comes from: at most this, and at most a quarter of the room it slides in. */
	private static final int SLIDE_MAX = 48;
	/** How far a talk line rises from. */
	private static final int RISE = 6;

	private static long checkedAt = Long.MIN_VALUE;
	private static boolean on = true;

	private ScreenMotion() {
	}

	/** Vanilla+ alone (no Powers, whose Settings page has the switch): {@code /screenmotion on|off}. */
	public static void init() {
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
			net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal("screenmotion")
				.executes(c -> said(c.getSource()))
				.then(net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal("on").executes(c -> {
					set(true);
					return said(c.getSource());
				}))
				.then(net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal("off").executes(c -> {
					set(false);
					return said(c.getSource());
				}))));
	}

	private static int said(net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource source) {
		source.sendFeedback(net.minecraft.network.chat.Component.translatable(on() ? "message.jaymoskitchen.screen_motion.on" : "message.jaymoskitchen.screen_motion.off"));
		return 1;
	}

	/** Whether screens move (checked against the switch's file at most once a second). */
	public static boolean on() {
		long now = Util.getMillis();
		if (now - checkedAt > 1000L) {
			checkedAt = now;
			on = !Files.exists(file());
		}
		return on;
	}

	/** The Settings page's switch. */
	public static void set(boolean moving) {
		try {
			if (moving) {
				Files.deleteIfExists(file());
			} else {
				Files.writeString(file(), "Screen motion is off: screens that move on change at once, with no slide or flash. "
					+ "Delete this file, or turn Screen motion on in Settings, to have them move again.\n");
			}
		} catch (IOException e) {
			com.jaymoskitchen.JaymosKitchen.LOGGER.warn("Couldn't save the screen motion setting", e);
		}
		on = moving;
		checkedAt = Util.getMillis();
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(OFF_FILE);
	}

	private static float eased(long start, long length) {
		float t = Math.clamp((Util.getMillis() - start) / (float) length, 0.0F, 1.0F);
		float u = 1.0F - t;
		return 1.0F - u * u * u;
	}

	/** {@code argb} with its alpha scaled by {@code share} (0 to 1). */
	public static int fade(int argb, float share) {
		int a = argb >>> 24;
		if (a == 0) {
			a = 0xFF;
		}
		return Math.round(a * Math.clamp(share, 0.0F, 1.0F)) << 24 | argb & 0xFFFFFF;
	}

	/** The contents of a window coming in sideways (or rising, for a talk line). */
	public static final class Slide {
		private long start = Long.MIN_VALUE;
		private int dir;
		private boolean rise;

		/** Starts a slide: 1 comes in from the right (Next), -1 from the left (Back). */
		public void go(int dir) {
			if (!on() || dir == 0) {
				return;
			}
			this.start = Util.getMillis();
			this.dir = dir > 0 ? 1 : -1;
			this.rise = false;
		}

		/** Starts a talk line's rise and fade. */
		public void rise() {
			if (!on()) {
				return;
			}
			this.start = Util.getMillis();
			this.dir = 1;
			this.rise = true;
		}

		/** Whether it's still moving. */
		public boolean moving() {
			return this.start != Long.MIN_VALUE && Util.getMillis() - this.start < SLIDE_MS;
		}

		/** How far along it is, 0 to 1 (1 when still). */
		public float done() {
			return moving() ? eased(this.start, SLIDE_MS) : 1.0F;
		}

		/** Where the contents are now, sideways (0 when still), for a room {@code width} wide. */
		public int dx(int width) {
			return !moving() || this.rise ? 0 : Math.round(this.dir * Math.min(SLIDE_MAX, Math.max(8, width / 4)) * (1.0F - done()));
		}

		/** How far down a rising line still is (0 when still). */
		public int dy() {
			return moving() && this.rise ? Math.round(RISE * (1.0F - done())) : 0;
		}

		/**
		 * Starts drawing the contents of the room {@code x0,y0 - x1,y1} where they are now, cut to the room. Pair with
		 * {@link #end}; anything drawn between (the screen's buttons too) moves with them.
		 */
		public void begin(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
			graphics.enableScissor(x0, y0, x1, y1);
			graphics.pose().pushMatrix();
			graphics.pose().translate(dx(x1 - x0), dy());
		}

		public void end(GuiGraphicsExtractor graphics) {
			graphics.pose().popMatrix();
			graphics.disableScissor();
		}
	}

	/** A window's edge lighting up once and fading. */
	public static final class Flash {
		private long start = Long.MIN_VALUE;

		public void go() {
			if (on()) {
				this.start = Util.getMillis();
			}
		}

		/** Draws the lit edge round {@code x,y,w,h} in {@code color} while it lasts (two pixels, just outside). */
		public void draw(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int color) {
			if (this.start == Long.MIN_VALUE) {
				return;
			}
			long age = Util.getMillis() - this.start;
			if (age >= FLASH_MS) {
				this.start = Long.MIN_VALUE;
				return;
			}
			int c = fade(color, 1.0F - eased(this.start, FLASH_MS));
			graphics.fill(x - 2, y - 2, x + w + 2, y, c);
			graphics.fill(x - 2, y + h, x + w + 2, y + h + 2, c);
			graphics.fill(x - 2, y, x, y + h, c);
			graphics.fill(x + w, y, x + w + 2, y + h, c);
		}
	}
}
