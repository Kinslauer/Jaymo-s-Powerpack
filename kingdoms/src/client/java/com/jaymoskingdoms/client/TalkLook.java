package com.jaymoskingdoms.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;

/**
 * The look every talk window shares: the talk wheels (the lock-on's {@link TopicWheel}, MCA's talk in
 * {@code McaDialogueBoxMixin}), the speaker's box ({@link TypedLine}, the line you'd say), MCA's answer column, the
 * illager talk screen and story scenes. Andy (2026-12-09): "our talk windows should also follow the vanilla theme"; they
 * were all in the dark purple of vanilla's tooltips. Now they follow the texture look as the screens do ({@link Ui#GREY}):
 * <ul>
 * <li>the vanilla look: vanilla's window ({@link Ui#vanillaWindow}, rounded rim and hard shadow) with dark words, a light
 * grey wheel with vanilla's black rim and white bevel ring, and each option one of vanilla's buttons, the pointed-at one
 * with vanilla's white rim and yellow-white words;</li>
 * <li>the dark UI ({@code /uilook dark} on the vanilla look, {@link Ui#NIGHT}; Andy, 2026-12-10): the same vanilla shapes in
 * charcoal, the words white with vanilla's shadow, the lit arm white;</li>
 * <li>the Reason look: our dark panel with its gold stripe, a dark wheel, dark option plates with a gold rim when lit.</li>
 * </ul>
 * Nothing here marks the frame for Jaymo's Powers' grey-panel inking: these boxes are drawn on the HUD too, and the rest of
 * the HUD must keep its own colours. The words are given their colours here instead ({@link #ink}).
 */
public final class TalkLook {
	/** True on the vanilla look (vanilla's shapes: its window, buttons and bevelled disc), light or dark. */
	public static final boolean VANILLA = Ui.GREY;
	/** True on the light grey vanilla look, where the words are drawn dark; false on the dark UI and the Reason look. */
	public static final boolean LIGHT = Ui.LIGHT;
	/** The words in a box, a speaker's name, and the faint words (the click prompt, a page count). */
	public static final int TEXT = LIGHT ? 0xFF404040 : 0xFFFFFFFF, NAME = LIGHT ? 0xFF6B4A00 : 0xFFFFD27A,
		FAINT = LIGHT ? 0xFF707070 : 0xFFA8A8A8;
	/** The wheel: its disc, rim and inner ring; an arm, and the lit one; the dot in the middle. */
	public static final int DISC = Ui.NIGHT ? 0xE82C2C2C : VANILLA ? 0xE8C6C6C6 : 0xC0101018, RIM = VANILLA ? 0xFF000000 : 0xFF4A4A52,
		RING = Ui.NIGHT ? 0xFF4A4A4A : VANILLA ? 0xFFFFFFFF : 0x30FFFFFF, ARM = LIGHT ? 0xFF8B8B8B : 0x70FFFFFF,
		ARM_LIT = LIGHT ? 0xFF404040 : Ui.NIGHT ? 0xFFFFFFFF : Ui.GOLD, ARM_DIM = LIGHT ? 0x608B8B8B : 0x30FFFFFF;
	/** An option on the Reason look: its plate, rim, lit rim, words, lit words and dimmed words. */
	private static final int PLATE = 0xC0101018, PLATE_RIM = 0xFF4A4A52, PLATE_TEXT = 0xFFE0E0E0, PLATE_TEXT_DIM = 0x66FFFFFF;
	/** Text at least this bright (0..255, perceived) is darkened on the vanilla look, as Powers' GreyInk does on our screens. */
	private static final int BRIGHT = 120;

	private TalkLook() {
	}

	/** Whether words get vanilla's text shadow: on the dark looks only (vanilla's labels on grey have none). */
	public static boolean shadow() {
		return !LIGHT;
	}

	/**
	 * A colour for words on a talk box: as given on the dark looks; on the light vanilla look a pale grey becomes vanilla's
	 * label grey and a bright colour is darkened until it reads on the grey (a name's gold, a mood's colour, a heart's red).
	 */
	public static int ink(int color) {
		if (!LIGHT) {
			return color;
		}
		int r = color >> 16 & 0xFF, g = color >> 8 & 0xFF, b = color & 0xFF;
		float luma = 0.299F * r + 0.587F * g + 0.114F * b;
		if (luma < BRIGHT) {
			return color | 0xFF000000;
		}
		int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
		if (max - min < 40) {
			int v = 0x40 + (255 - max) / 2;
			return 0xFF000000 | v << 16 | v << 8 | v;
		}
		float k = 88.0F / luma;
		return 0xFF000000 | Math.round(r * k) << 16 | Math.round(g * k) << 8 | Math.round(b * k);
	}

	/** Words in a talk box, coloured by {@link #ink}, with a shadow on the dark look only. */
	public static void text(GuiGraphicsExtractor g, Font font, String s, int x, int y, int color) {
		g.text(font, s, x, y, ink(color), shadow());
	}

	public static void text(GuiGraphicsExtractor g, Font font, FormattedCharSequence s, int x, int y, int color) {
		g.text(font, inked(s), x, y, ink(color), shadow());
	}

	public static void text(GuiGraphicsExtractor g, Font font, Component s, int x, int y, int color) {
		g.text(font, inked(s.getVisualOrderText()), x, y, ink(color), shadow());
	}

	/**
	 * {@code s} with the colours its own words carry put through {@link #ink} too, as the box's colour is. (Dege, 2026-12-12:
	 * an illager's line showed only "Bring me" in the talk box: the words not yet known, in their pale grey glyphs
	 * ({@code IllagerWords}), all but vanished on the light grey vanilla window.) Unchanged on the dark looks.
	 */
	static FormattedCharSequence inked(FormattedCharSequence s) {
		if (!LIGHT) {
			return s;
		}
		return sink -> s.accept((index, style, codePoint) -> {
			TextColor own = style.getColor();
			return sink.accept(index, own == null ? style : style.withColor(TextColor.fromRgb(ink(own.getValue()) & 0xFFFFFF)), codePoint);
		});
	}

	/** A talk box from {@code x0, y0} to {@code x1, y1}: vanilla's window, or our dark panel with its gold stripe. */
	public static void box(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		if (VANILLA) {
			Ui.vanillaWindow(g, x0, y0, x1 - x0, y1 - y0);
			return;
		}
		g.fill(x0, y0, x1, y1, PLATE);
		g.fill(x0, y0, x1, y0 + 2, Ui.GOLD);
	}

	/**
	 * One option (a spoke's label, an answer): vanilla's button, or a dark plate with a thin rim, gold when {@code lit}.
	 * {@code pressed}: the moment after a click, the taken option drawn lit and a pixel lower. {@code dimmed}: the others
	 * while one is pressed. The words start {@code pad} in from the left.
	 */
	public static void option(GuiGraphicsExtractor g, Font font, int x0, int y0, int x1, int y1, String label, int pad, boolean lit, boolean pressed,
		boolean dimmed) {
		int sink = pressed ? 1 : 0;
		if (VANILLA) {
			Ui.vanillaButton(g, font, x0, y0 + sink, x1 - x0, y1 - y0, Component.literal(label), x0 + pad, lit || pressed, !dimmed);
			return;
		}
		int rim = lit || pressed ? Ui.GOLD : PLATE_RIM;
		g.fill(x0, y0 + sink, x1, y1 + sink, PLATE);
		if (lit || pressed) {
			g.fill(x0 + 1, y0 + 1 + sink, x1 - 1, y1 - 1 + sink, 0x30FFFFFF);
		}
		g.fill(x0, y0 + sink, x1, y0 + 1 + sink, rim);
		g.fill(x0, y1 - 1 + sink, x1, y1 + sink, rim);
		g.fill(x0, y0 + 1 + sink, x0 + 1, y1 - 1 + sink, rim);
		g.fill(x1 - 1, y0 + 1 + sink, x1, y1 - 1 + sink, rim);
		int color = dimmed ? PLATE_TEXT_DIM : lit || pressed ? Ui.GOLD : PLATE_TEXT;
		g.text(font, label, x0 + pad, y0 + sink + (y1 - y0 - 8) / 2, color, true);
	}

	/**
	 * A wheel's disc of {@code radius} round {@code cx, cy}: on the vanilla look a hard shadow under it, a light grey disc,
	 * a black rim and a white ring inside it (vanilla's bevel, round); on the dark look a dark disc and a grey rim. {@code rim}
	 * other than 0 replaces the rim's colour (a flash), {@code thick} its width.
	 */
	public static void disc(GuiGraphicsExtractor g, int cx, int cy, int radius, int rim, int thick) {
		if (VANILLA) {
			fillDisc(g, cx + Ui.DROP, cy + Ui.DROP, radius, Ui.DROP_SHADOW);
		}
		fillDisc(g, cx, cy, radius, DISC);
		if (VANILLA) {
			ring(g, cx, cy, radius - 1, RING, 1);
		}
		ring(g, cx, cy, radius, rim != 0 ? rim : RIM, thick);
	}

	/** A filled disc, row by row. */
	private static void fillDisc(GuiGraphicsExtractor g, int cx, int cy, int radius, int color) {
		for (int y = -radius; y <= radius; y++) {
			int half = (int)Math.sqrt((double)radius * radius - y * y);
			g.fill(cx - half, cy + y, cx + half + 1, cy + y + 1, color);
		}
	}

	/** A ring of dots round {@code cx, cy}. */
	private static void ring(GuiGraphicsExtractor g, int cx, int cy, int radius, int color, int thick) {
		int n = (int)Math.ceil(Math.PI * 2.0 * radius) * 2;
		for (int k = 0; k < n; k++) {
			double a = Math.PI * 2.0 * k / n;
			int px = cx + (int)Math.round(radius * Math.sin(a)), py = cy - (int)Math.round(radius * Math.cos(a));
			g.fill(px, py, px + thick, py + thick, color);
		}
	}
}
