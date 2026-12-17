package com.jaymoskingdoms.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A talk's answers as a numbered list low in the middle of the screen (Andy's pick l2, 2026-12-17, after his clip of a
 * talk by a campfire: "the box and list allows for greater, readable detail. we can revert if i dont like it"; the hail
 * wheel stays a wheel). It stands in for {@link TreeWheel} on every talk screen: the same entries in the same order, each
 * whole and readable on its own row, numbered 1 to 9 (then 0), with the hub's Leave or Back last.
 * <ul>
 * <li>A tree (Reply, Ask, Relations...) is a row in its colour with an arrow: picking it opens its own list, as a slice
 * opened its ring. A row that stands for one option shows that option's whole label.</li>
 * <li>The row under the mouse lights; a click, or its number key, picks it. Rows that can't be picked now are greyed.</li>
 * <li>A new list rises into place row by row ({@link TreeWheel#STAGGER_MS}); a pick sinks its row for a moment.</li>
 * </ul>
 * Who they are and how they feel ({@link WheelCentre}) sits above the rows when the screen gives it.
 */
public final class TalkList {
	/** A row's height, the list's padding, its widest and narrowest, and its gap over the bottom letterbox bar (GUI pixels). */
	public static final int ROW = 13, PAD = 6, WIDE = 360, NARROW = 160, GAP = 8;
	/** How far a row's words start in, after its number. */
	static final int NUMBER_ROOM = 16;
	/** The arrow a tree's row ends with. */
	static final String OPENS = " \u203A";

	/** Where the list was last drawn: {x0, y0, x1, y1} (for scrolling over it). */
	private static int[] last = new int[4];

	private TalkList() {
	}

	/** One row: its words, its colour (0: plain), whether it opens a list of its own, whether it can't be picked now. */
	public record Entry(String label, int accent, boolean opens, boolean dim) {
		public static Entry plain(String label) {
			return new Entry(label, 0, false, false);
		}
	}

	/** The top of the bottom letterbox bar while a talk is on (GUI pixels). */
	public static int floor(int height) {
		return height - Math.round(height * DialogueCinematic.BAR_SHARE);
	}

	/**
	 * Lays out and draws {@code entries} and the {@code hub} (Leave, Back; null for none) as the list's last row, its foot
	 * {@link #GAP} over the bottom bar, centred; {@code centre} (who they are) above the rows if given. Returns the row under
	 * the mouse: its index, {@link TreeWheel#HUB}, or {@link TreeWheel#NONE}. {@code lit} lights a row when nothing is under
	 * the mouse (-1 none); {@code pressed}/{@code pickedAt}: the moment after a click; {@code openedAt}: when this list came up.
	 */
	public static int draw(GuiGraphicsExtractor g, Font font, int width, int height, List<Entry> entries, @Nullable Component hub, int hubAccent,
		@Nullable List<WheelCentre.Line> centre, int mouseX, int mouseY, int lit, long openedAt, boolean pressed) {
		int n = entries.size() + (hub != null ? 1 : 0);
		int wide = NARROW;
		for (Entry e : entries) {
			wide = Math.max(wide, font.width(e.label() + (e.opens() ? OPENS : "")) + NUMBER_ROOM + PAD * 2 + 4);
		}
		if (hub != null) {
			wide = Math.max(wide, font.width(hub) + NUMBER_ROOM + PAD * 2 + 4);
		}
		wide = Math.min(Math.min(WIDE, width - 20), wide);
		int head = centre == null || centre.isEmpty() ? 0 : centre.size() * (font.lineHeight + 1) + 6;
		int high = PAD * 2 + head + n * ROW;
		int x0 = (width - wide) / 2, x1 = x0 + wide;
		int y1 = floor(height) - GAP, y0 = y1 - high;
		last = new int[] {x0, y0, x1, y1};
		TalkLook.box(g, x0, y0, x1, y1);
		if (head > 0) {
			WheelCentre.draw(g, font, centre, (x0 + x1) / 2, y0 + PAD + head / 2 - 3, wide - PAD * 2);
		}
		int at = TreeWheel.NONE;
		int rows = y0 + PAD + head;
		if (mouseX >= x0 && mouseX < x1 && mouseY >= rows && mouseY < rows + n * ROW) {
			int i = (mouseY - rows) / ROW;
			at = i < entries.size() ? i : TreeWheel.HUB;
		}
		int shown = at != TreeWheel.NONE ? at : lit;
		for (int i = 0; i < n; i++) {
			boolean isHub = i >= entries.size();
			Entry e = isHub ? new Entry(hub.getString(), hubAccent, false, false) : entries.get(i);
			int key = isHub ? TreeWheel.HUB : i;
			boolean on = key == shown;
			// (a new list rises in row by row)
			float pop = Ui.spring(Ui.progress(openedAt, i * TreeWheel.STAGGER_MS, TreeWheel.OPEN_MS));
			int y = rows + i * ROW + Math.round((1.0F - pop) * 4.0F) + (on && pressed ? 1 : 0);
			if (on) {
				int accent = e.accent() != 0 ? e.accent() : TreeWheel.REPLY;
				g.fill(x0 + 2, y, x1 - 2, y + ROW - 1, Ui.fade(accent, pressed ? 0.45F : 0.25F));
				g.fill(x0 + 2, y, x0 + 3, y + ROW - 1, TalkLook.ink(accent));
			}
			String number = (i < 9 ? String.valueOf(i + 1) : i == 9 ? "0" : " ") + ".";
			int ink = e.dim() || pressed && !on ? TalkLook.FAINT : TalkLook.TEXT;
			TalkLook.text(g, font, number, x0 + PAD, y + 2, TalkLook.FAINT);
			String words = Ui.cut(font, e.label(), x1 - x0 - PAD * 2 - NUMBER_ROOM - (e.opens() ? font.width(OPENS) : 0));
			int colour = e.accent() != 0 && !e.dim() ? TalkLook.ink(on ? Ui.mix(e.accent(), 0xFFFFFFFF, 0.35F) : e.accent()) : ink;
			TalkLook.text(g, font, words + (e.opens() ? OPENS : ""), x0 + PAD + NUMBER_ROOM, y + 2, colour);
		}
		return at;
	}

	/**
	 * The row a number key stands for in a list of {@code entries} rows and a hub (if {@code hub}): 1 to 9, then 0 for the
	 * tenth; the hub is the last number. {@link TreeWheel#NONE} for any other key.
	 */
	public static int key(int keyCode, int entries, boolean hub) {
		int digit;
		if (keyCode >= InputConstants.KEY_1 && keyCode <= InputConstants.KEY_9) {
			digit = keyCode - InputConstants.KEY_1;
		} else if (keyCode == InputConstants.KEY_0) {
			digit = 9;
		} else if (keyCode >= InputConstants.KEY_NUMPAD1 && keyCode <= InputConstants.KEY_NUMPAD9) {
			digit = keyCode - InputConstants.KEY_NUMPAD1;
		} else if (keyCode == InputConstants.KEY_NUMPAD0) {
			digit = 9;
		} else {
			return TreeWheel.NONE;
		}
		if (digit < entries) {
			return digit;
		}
		return hub && digit == entries ? TreeWheel.HUB : TreeWheel.NONE;
	}

	/** Whether ({@code x}, {@code y}) is over the list as last drawn. */
	public static boolean over(double x, double y) {
		return x >= last[0] && x < last[2] && y >= last[1] && y < last[3];
	}

	/** The list's width as last drawn (GUI pixels). */
	public static int lastWidth() {
		return last[2] - last[0];
	}

	/** The top of the list as last drawn (GUI pixels): what sits above it goes over this. */
	public static int top() {
		return last[1];
	}
}
