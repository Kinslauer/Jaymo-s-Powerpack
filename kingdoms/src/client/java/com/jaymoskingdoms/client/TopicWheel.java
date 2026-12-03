package com.jaymoskingdoms.client;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * A talk wheel drawn on the HUD in the talk's look ({@link DialogueCinematic}'s purple, as {@code McaDialogueBoxMixin}'s):
 * a dark disc with a rim, an arm out to each spoke's label (up to four on the four arms, more spaced evenly from the top),
 * the lit one brighter, and {@link WheelCentre}'s lines in the middle. Used by the lock-on's wheel ({@link HailsClient}).
 * Pressed (the moment after a click), the lit spoke's label fills solid and sinks a pixel while the others dim; a flash
 * brightens the rim.
 */
final class TopicWheel {
	static final int LABEL_PAD = 4, LABEL_HIGH = 12, LABEL_MAX = 110, DEAD = 7;
	static final int ANSWER = 0xDDFFFFFF, HOVER = 0xFFD7D7C4, DISC = 0x90100010, ARM = 0x905000FF, ARM_LIT = 0xFFB98CFF;
	/** Pressed: the taken label's fill and words, and the others' words and arms. */
	static final int PRESSED_FILL = 0xFFB98CFF, PRESSED_TEXT = 0xFF1A0626, DIMMED = 0x66FFFFFF, ARM_DIM = 0x403000A0;

	private TopicWheel() {
	}

	/** The angle step between spokes for {@code n} of them. */
	static double step(int n) {
		return Math.PI * 2.0 / Math.max(n, 4);
	}

	/** How far right of the middle the labels reach past the rim (to keep the wheel clear of what's beside it). */
	static int rightRoom(Font font, String[] labels) {
		double step = step(labels.length);
		int room = 0;
		for (int i = 0; i < labels.length; i++) {
			if (Math.sin(i * step) > 0.3) {
				room = Math.max(room, font.width(labels[i]) + LABEL_PAD * 2 + 2);
			} else if (Math.abs(Math.sin(i * step)) <= 0.3) {
				room = Math.max(room, (font.width(labels[i]) + LABEL_PAD * 2) / 2);
			}
		}
		return room;
	}

	/** The wheel, the lit spoke {@code pressed} in or not, and the rim lit by {@code flash} (0 none, 1 full). */
	static void draw(GuiGraphicsExtractor g, Font font, int cx, int cy, int radius, String[] labels, int lit, List<WheelCentre.Line> centre,
		boolean pressed, float flash) {
		int n = labels.length;
		double step = step(n);
		// the disc, its rim, and an arm to each spoke
		for (int y = -radius; y <= radius; y++) {
			int half = (int)Math.sqrt((double)radius * radius - y * y);
			g.fill(cx - half, cy + y, cx + half + 1, cy + y + 1, DISC);
		}
		int rim = (int)Math.ceil(Math.PI * 2.0 * radius);
		int rimColor = pressed ? ARM_LIT : flash > 0.0F ? HailsClient.lerp(DialogueCinematic.BORDER_TOP, 0xFFFFFFFF, flash) : DialogueCinematic.BORDER_TOP;
		int rimThick = pressed || flash > 0.5F ? 2 : 1;
		for (int k = 0; k < rim; k++) {
			double a = Math.PI * 2.0 * k / rim;
			int px = cx + (int)Math.round(radius * Math.sin(a)), py = cy - (int)Math.round(radius * Math.cos(a));
			g.fill(px, py, px + rimThick, py + rimThick, rimColor);
		}
		int inner = Math.max(DEAD, radius - 10);
		for (int i = 0; i < n; i++) {
			double s = Math.sin(i * step), c = Math.cos(i * step);
			int thick = i == lit ? pressed ? 3 : 2 : 1, color = i == lit ? ARM_LIT : pressed ? ARM_DIM : ARM;
			for (int r = inner; r <= radius; r++) {
				int px = cx + (int)Math.round(r * s), py = cy - (int)Math.round(r * c);
				g.fill(px, py, px + thick, py + thick, color);
			}
		}
		// the labels at the arms' ends
		for (int i = 0; i < n; i++) {
			double s = Math.sin(i * step), c = Math.cos(i * step);
			int tx = cx + (int)Math.round((radius + 2) * s), ty = cy - (int)Math.round((radius + 2) * c);
			int lw = font.width(labels[i]) + LABEL_PAD * 2;
			int x0 = s > 0.3 ? tx + 2 : s < -0.3 ? tx - 2 - lw : tx - lw / 2;
			int y0 = Math.abs(s) > 0.3 ? ty - LABEL_HIGH / 2 : c > 0.0 ? ty - LABEL_HIGH - 1 : ty + 1;
			if (pressed && i == lit) {
				// pressed in: solid, a pixel lower, dark words
				frame(g, x0, y0 + 1, x0 + lw, y0 + LABEL_HIGH + 1);
				g.fill(x0 + 1, y0 + 2, x0 + lw - 1, y0 + LABEL_HIGH, PRESSED_FILL);
				g.text(font, labels[i], x0 + LABEL_PAD, y0 + (LABEL_HIGH - font.lineHeight) / 2 + 2, PRESSED_TEXT);
				continue;
			}
			frame(g, x0, y0, x0 + lw, y0 + LABEL_HIGH);
			if (i == lit) {
				g.fill(x0 + 1, y0 + 1, x0 + lw - 1, y0 + LABEL_HIGH - 1, 0x30FFFFFF);
			}
			g.text(font, labels[i], x0 + LABEL_PAD, y0 + (LABEL_HIGH - font.lineHeight) / 2 + 1, pressed ? DIMMED : i == lit ? HOVER : ANSWER);
		}
		WheelCentre.draw(g, font, centre, cx, cy, radius * 2 - 14);
	}

	/** A box in the talk's dark purple. */
	static void frame(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		g.fill(x0, y0, x1, y1, DialogueCinematic.BOX_FILL);
		g.fillGradient(x0, y0, x0 + 1, y1, DialogueCinematic.BORDER_TOP, DialogueCinematic.BORDER_BOTTOM);
		g.fillGradient(x1 - 1, y0, x1, y1, DialogueCinematic.BORDER_TOP, DialogueCinematic.BORDER_BOTTOM);
		g.fill(x0, y0, x1, y0 + 1, DialogueCinematic.BORDER_TOP);
		g.fill(x0, y1 - 1, x1, y1, DialogueCinematic.BORDER_BOTTOM);
	}
}
