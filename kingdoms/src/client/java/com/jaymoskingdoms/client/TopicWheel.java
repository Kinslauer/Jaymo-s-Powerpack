package com.jaymoskingdoms.client;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * A talk wheel drawn on the HUD in the talk's look ({@link TalkLook}, as {@code McaDialogueBoxMixin}'s): a disc with a
 * rim, an arm out to each spoke's label (up to four on the four arms, more spaced evenly from the top),
 * the lit one brighter, and {@link WheelCentre}'s lines in the middle. Used by the lock-on's wheel ({@link HailsClient}).
 * Pressed (the moment after a click), the lit spoke's label stays lit and sinks a pixel while the others dim; a flash
 * brightens the rim.
 */
final class TopicWheel {
	static final int LABEL_PAD = 4, LABEL_HIGH = 12, LABEL_MAX = 110, DEAD = 7;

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
		// the disc and its rim (in the talk look, TalkLook), and an arm to each spoke
		int rimColor = pressed ? TalkLook.ARM_LIT : flash > 0.0F ? HailsClient.lerp(TalkLook.RIM, TalkLook.VANILLA ? 0xFFFFFFFF : Ui.GOLD, flash) : 0;
		int rimThick = pressed || flash > 0.5F ? 2 : 1;
		TalkLook.disc(g, cx, cy, radius, rimColor, rimThick);
		int inner = Math.max(DEAD, radius - 10);
		for (int i = 0; i < n; i++) {
			double s = Math.sin(i * step), c = Math.cos(i * step);
			int thick = i == lit ? pressed ? 3 : 2 : 1, color = i == lit ? TalkLook.ARM_LIT : pressed ? TalkLook.ARM_DIM : TalkLook.ARM;
			for (int r = inner; r <= radius - 2; r++) {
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
			TalkLook.option(g, font, x0, y0, x0 + lw, y0 + LABEL_HIGH, labels[i], LABEL_PAD, i == lit && !pressed, pressed && i == lit,
				pressed && i != lit);
		}
		WheelCentre.draw(g, font, centre, cx, cy, radius * 2 - 14);
	}
}
