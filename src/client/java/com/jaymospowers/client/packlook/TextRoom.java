package com.jaymospowers.client.packlook;

import com.jaymospowers.client.UiStyle;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2fc;

/**
 * Andy, 2026-12-10: "the text on a lot of menus is fallen off". Many of our screens draw a line of text with no thought
 * for how long it is (a hint, a count with a long name in it), and a long one ran past the panel's edge. This catches
 * every such line on our screens at once: the panels of all three mods' styles ({@code UiStyle}, {@code Ui},
 * {@code KitchenUi}) note where they are each frame, and a line that starts in one and would run past its edge is drawn
 * sliding slowly back and forth inside it instead ({@link UiStyle#line}'s look), so all of it can be read and none spills.
 * On our screens a line with no panel round it that would run off the screen slides inside the screen the same way.
 *
 * <p>It changes nothing that fits, nothing drawn scaled or turned, nothing already clipped (a button's own scrolling label,
 * a scrolled list), and nothing on other mods' screens. Hover boxes are drawn after the screen and are left alone.
 */
public final class TextRoom {
	/** How far in from a panel's edge a slid line stops. */
	private static final int PAD = 4;
	/** A room narrower than this is left alone (a line in a sliver would only flicker). */
	private static final int LEAST = 24;

	private static final int[] ROOMS = shared();
	private static boolean drawing;

	private TextRoom() {
	}

	private static int[] shared() {
		FabricLoader.getInstance().getObjectShare().putIfAbsent("jaymos:text_rooms", new int[1 + 4 * 24]);
		return FabricLoader.getInstance().getObjectShare().get("jaymos:text_rooms") instanceof int[] rooms ? rooms : new int[1];
	}

	/** A new screen frame (or the screen's part of it is over): no panels yet. */
	public static void clear() {
		ROOMS[0] = 0;
	}

	/**
	 * Draws {@code text} sliding inside its panel if it would run past the panel's edge, and says so; false leaves it to be
	 * drawn as it was asked.
	 */
	public static boolean fit(GuiGraphicsExtractor graphics, Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
		if (drawing) {
			return false;
		}
		Screen screen = Minecraft.getInstance().gui.screen();
		if (screen == null || !ours(screen)) {
			return false;
		}
		Matrix3x2fc pose = graphics.pose();
		if (pose.m00() != 1.0F || pose.m11() != 1.0F || pose.m01() != 0.0F || pose.m10() != 0.0F) {
			return false;
		}
		int ox = Math.round(pose.m20()), oy = Math.round(pose.m21());
		int sx = x + ox, sy = y + oy;
		int w = font.width(text);
		int left, right;
		int room = room(sx, sy, w);
		if (room >= 0) {
			int x0 = ROOMS[1 + 4 * room], x1 = ROOMS[3 + 4 * room];
			if (sx >= x0 && sx + w <= x1) {
				return false;
			}
			left = Math.max(sx, x0 + PAD);
			right = x1 - PAD;
		} else {
			if (sx < 0 || sx + w <= graphics.guiWidth()) {
				return false;
			}
			left = sx;
			right = graphics.guiWidth() - PAD;
		}
		if (right - left < LEAST || left >= right || !graphics.containsPointInScissor(right, sy + 4)
			|| !graphics.containsPointInScissor(left, sy + 4)) {
			// (a sliver, or something already clips the line there: its own scroll or list does the work)
			return false;
		}
		int over = w - (right - left);
		if (over <= 0) {
			// (a centred line a touch wider than the panel's middle: set it inside, from the left)
			drawing = true;
			try {
				graphics.text(font, text, left - ox, y, color, shadow);
			} finally {
				drawing = false;
			}
			return true;
		}
		drawing = true;
		try {
			graphics.enableScissor(left - ox, y - 1, right - ox, y + font.lineHeight + 1);
			graphics.text(font, text, left - ox - UiStyle.slide(over, UiStyle.SLIDE_MS_PER_PX, UiStyle.SLIDE_PAUSE_MS), y, color, shadow);
			graphics.disableScissor();
		} finally {
			drawing = false;
		}
		return true;
	}

	/** The smallest panel this frame that holds the line's start (or, for a line wider than it, the line's middle), or -1. */
	private static int room(int sx, int sy, int w) {
		int best = -1;
		long bestArea = Long.MAX_VALUE;
		int mid = sx + w / 2;
		for (int i = 0; i < ROOMS[0]; i++) {
			int x0 = ROOMS[1 + 4 * i], y0 = ROOMS[2 + 4 * i], x1 = ROOMS[3 + 4 * i], y1 = ROOMS[4 + 4 * i];
			if (sy < y0 || sy >= y1) {
				continue;
			}
			boolean holds = sx >= x0 && sx < x1 || sx < x0 && mid >= x0 && mid < x1;
			long area = (long)(x1 - x0) * (y1 - y0);
			if (holds && area < bestArea) {
				best = i;
				bestArea = area;
			}
		}
		return best;
	}

	/** One of our three mods' screens (the H menu, talk, wheels, stations and the rest), not another mod's. */
	private static boolean ours(Screen screen) {
		String name = screen.getClass().getName();
		return name.startsWith("com.jaymospowers.") || name.startsWith("com.jaymoskingdoms.") || name.startsWith("com.jaymoskitchen.");
	}
}
