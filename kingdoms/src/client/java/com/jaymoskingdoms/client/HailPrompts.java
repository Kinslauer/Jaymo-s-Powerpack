package com.jaymoskingdoms.client;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * The hail drawn as prompts beside the dot (Andy's picks h1, h4, h5, h7 and h8, 2026-12-25, after "the talk and hails
 * screen are too large and distracting ... how does crimson desert do it?"; Crimson Desert shows a few one-key prompts by
 * whoever you look at, and how they feel about you as a small mark, not a card). A small column just right of the dot:
 * <ul>
 * <li>one line on top for who they are: a dot in their mood's colour, their name, your hearts and the latest change in them
 * ({@link WheelCentre#brief});</li>
 * <li>under it the choices, one row each: the lit one brightens behind a marker, a tree or topic ends in an arrow and is in its
 * colour, More and Back are faint;</li>
 * <li>folded, the name line alone; after a pick, your words in one faded line where the choices were.</li>
 * </ul>
 * It fades in quickly when the choices change, with no spring and no stagger, and the row taken lights for a moment. Drawn at
 * the Talk size picked ({@link TalkSettings}).
 */
public final class HailPrompts {
	/** Gap from the dot (gui pixels, before the Talk size's scale). */
	static final int GAP = 10;
	/** The name line's height, a row's, the padding inside, the marker's room, and the narrowest and widest the column is. */
	static final int NAME_H = 12, ROW = 10, PAD = 3, MARK = 8, NARROW = 64, WIDE = 160;
	/** The arrow a tree's or topic's row ends with (it opens), as {@link TalkList}'s rows do. */
	static final String OPENS = TalkList.OPENS;
	/** The plate and its rim on our dark look; the lit row's light; the taken row's. */
	private static final int PLATE = 0xC014100C, RIM = 0xFF4A4A52, LIT = TalkLook.LIGHT ? 0x30000000 : 0x2CFFFFFF, TAKEN = (com.jaymoskingdoms.client.Ui.GOLD & 0xFFFFFF | 0x60000000);
	private static final int HEART = 0xFFFF6A80;

	private HailPrompts() {
	}

	/** One choice: its words, its colour (0: plain), whether it opens a list of its own, whether it's faint (More, Back). */
	public record Row(String label, int accent, boolean opens, boolean faint) {
	}

	/** Your words, or what you chose while they're on their way: the line, its colour and how faded it is (1 full). */
	public record Own(FormattedCharSequence line, int colour, float alpha) {
	}

	/**
	 * Draws the column beside the dot at {@code dotX, dotY}: {@code who}'s line, then {@code rows} (none: folded) with
	 * {@code lit} lit and {@code taken} lit as taken (-1 none), or {@code own} in their place; all of it at {@code fade}
	 * (0 to 1) of its full strength.
	 */
	static void draw(GuiGraphicsExtractor g, Font font, int dotX, int dotY, WheelCentre.Brief who, List<Row> rows, int lit, int taken,
		@Nullable Own own, float fade) {
		float scale = TalkSettings.scale();
		String name = Ui.cut(font, who.name().getString(), WIDE - PAD * 2 - 40);
		String hearts = who.hearts() == null ? "" : Component.translatable("gui.jaymoskingdoms.wheel.hearts", who.hearts()).getString();
		String change = who.recent() == 0 ? "" : HeartPopsClient.label(who.recent()).getString();
		int nameW = PAD + 6 + font.width(name) + (hearts.isEmpty() ? 0 : 6 + font.width(hearts)) + (change.isEmpty() ? 0 : 3 + font.width(change)) + PAD;
		String[] labels = new String[rows.size()];
		int w = Math.max(NARROW, nameW);
		for (int i = 0; i < labels.length; i++) {
			Row r = rows.get(i);
			labels[i] = Ui.cut(font, r.label(), WIDE - PAD * 2 - MARK - font.width(OPENS)) + (r.opens() ? OPENS : "");
			w = Math.max(w, PAD + MARK + font.width(labels[i]) + PAD);
		}
		if (own != null) {
			// (as wide as the line under it, so the line never hangs out past the plate nor off the screen)
			w = Math.max(w, PAD + font.width(own.line()) + PAD);
		}
		w = Math.min(WIDE, w);
		int plateH = NAME_H + (rows.isEmpty() ? 0 : rows.size() * ROW + 2);
		int h = plateH + (own != null ? ROW + 2 : 0);
		int left = Math.round(dotX + GAP * scale);
		if (left + w * scale > g.guiWidth() - 2) {
			// (no room right of the dot: the left of it)
			left = Math.round(dotX - GAP * scale - w * scale);
		}
		// (the first choice level with the dot; folded, the name line is)
		int top = Math.round(dotY - (rows.isEmpty() ? NAME_H / 2.0F : NAME_H + ROW / 2.0F) * scale);
		top = Math.clamp(top, 2, Math.max(2, Math.round(g.guiHeight() - h * scale - 2)));
		g.pose().pushMatrix();
		g.pose().translate(left, top);
		g.pose().scale(scale, scale);
		plate(g, w, plateH, fade);
		// who they are
		g.fill(PAD, 4, PAD + 4, 8, alpha(who.mood(), fade));
		int x = PAD + 7;
		TalkLook.text(g, font, name, x, 2, alpha(TalkLook.NAME, fade));
		if (!hearts.isEmpty() || !change.isEmpty()) {
			int right = w - PAD;
			if (!change.isEmpty()) {
				TalkLook.text(g, font, change, right - font.width(change), 2, alpha(0xFF000000 | HeartPopsClient.colour(who.recent()), fade));
				right -= font.width(change) + 3;
			}
			if (!hearts.isEmpty()) {
				TalkLook.text(g, font, hearts, right - font.width(hearts), 2, alpha(HEART, fade));
			}
		}
		if (!rows.isEmpty()) {
			g.fill(2, NAME_H - 1, w - 2, NAME_H, alpha(RIM, fade));
		}
		// the choices
		for (int i = 0; i < labels.length; i++) {
			Row r = rows.get(i);
			int y = NAME_H + 1 + i * ROW;
			boolean on = i == lit;
			if (i == taken) {
				g.fill(1, y, w - 1, y + ROW, alpha(TAKEN, fade));
			} else if (on) {
				g.fill(1, y, w - 1, y + ROW, alpha(LIT, fade));
			}
			if (on || i == taken) {
				TalkLook.text(g, font, "\u25B8", PAD, y + 1, alpha(i == taken ? Ui.GOLD : TalkLook.TEXT, fade));
			}
			int colour = r.faint() ? TalkLook.FAINT : r.accent() != 0 ? r.accent() : on || i == taken ? TalkLook.TEXT : 0xFFE0E0E0;
			TalkLook.text(g, font, labels[i], PAD + MARK, y + 1, alpha(colour, fade * (on || i == taken || r.faint() ? 1.0F : 0.9F)));
		}
		// your words, one faded line where the choices were, no box
		if (own != null) {
			FormattedCharSequence line = own.line();
			g.text(font, line, PAD, plateH + 2, alpha(TalkLook.ink(own.colour()), fade * own.alpha()), true);
		}
		g.pose().popMatrix();
	}

	/** The column's plate: vanilla's window on the vanilla look, our dark plate with a thin rim otherwise. */
	private static void plate(GuiGraphicsExtractor g, int w, int h, float fade) {
		if (TalkLook.VANILLA) {
			Ui.vanillaWindow(g, -2, -2, w + 4, h + 4);
			return;
		}
		g.fill(0, 0, w, h, alpha(PLATE, fade));
		int rim = alpha(RIM, fade);
		g.fill(0, 0, w, 1, rim);
		g.fill(0, h - 1, w, h, rim);
		g.fill(0, 1, 1, h - 1, rim);
		g.fill(w - 1, 1, w, h - 1, rim);
	}

	/** {@code argb} with its alpha times {@code f}. */
	static int alpha(int argb, float f) {
		if (f >= 1.0F) {
			return argb;
		}
		int a = Math.round((argb >>> 24) * Math.max(0.0F, f));
		return Math.max(a, 0) << 24 | argb & 0xFFFFFF;
	}
}
