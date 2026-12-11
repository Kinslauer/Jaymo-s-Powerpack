package com.jaymoskingdoms.client;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The talk wheels drawn like the ] wheel (Andy, 2026-12-09: "rework the hail and talk wheel, similar to the ] wheel, it
 * should start with main trees, like replies, questions, relations, and the existing options branch from there"; his pick
 * t8: "the ] wheel's: coloured slices with names only on the first ring, each tree in its colour, and the same pop-open and
 * pick feel; the hail wheel is a smaller copy beside the dot").
 * <ul>
 * <li>The first ring ({@link #slices}): a disc cut into coloured slices, one a tree (Reply, Ask, Relations, Favours,
 * Quests...), its name inside it; the slice pointed at lights in its colour and its name lifts. A hub in the middle holds
 * Leave (MCA's talk) or Back.</li>
 * <li>A tree's ring ({@link #arms}): the disc in the tree's colour, an arm out to each option's label (labels are whole
 * lines, too long to sit inside a slice), the lit one's wedge filled in that colour; the hub is Back.</li>
 * <li>Both spring open when a ring opens ({@link Ui#spring}), and a pick sinks the lit spoke and ripples out from it.</li>
 * </ul>
 * Andy (2026-12-11): "talk options get cut off in the wheel, they should show a single word topic for the section, then
 * extend out with a vanilla button like the later windows". A first-ring slice holds one word (its tree: Reply, Ask,
 * Relations...), shrunk to fit rather than cut; a slice that stands for a single option (a tree with one thing in it) has
 * an arm out of its rim to that option's whole label on a vanilla button ({@link #sliceBoxes}), as a tree's ring does.
 * And "you should not be shown your exact wording ... before your character says it, just a short summary": what's
 * pointed at is summed up under the wheel ({@link #gistBox}), never the line you'll say.
 * The look follows the talk look ({@link TalkLook}): vanilla grey on the vanilla look, the dark wheel on ours.
 */
public final class TreeWheel {
	/** The trees' colours, as the ] wheel's slices: Reply sky blue, Ask gold, Relations green, Favours violet, Quests yellow, a pet's rose. */
	public static final int REPLY = 0xFF6CB8E8, ASK = 0xFFD8A040, RELATIONS = 0xFF7CC46A, FAVOURS = 0xFFB38CFF, QUESTS = 0xFFFFD24A,
		PET = 0xFFE89AC0, LEAVE = 0xFFD86A4A, PLAIN = 0xFFB8B8B8;
	/** What {@link #pointed} gives for the hub, and for nothing. */
	public static final int HUB = -2, NONE = -1;
	/** A label's padding and height, and the widest one, at the end of an arm (GUI pixels). */
	public static final int LABEL_PAD = 4, LABEL_HIGH = 12, LABEL_MAX = 110;
	/** How long a ring takes to spring open, the stagger between its spokes, and a pick's ripple (ms). */
	public static final long OPEN_MS = 220L, STAGGER_MS = 18L, PICK_MS = 160L;
	/** How far a slice's button sits out from the rim, and the smallest a slice's word is shrunk to before it's cut. */
	public static final int SLICE_ARM = 6;
	public static final float WORD_MIN_SCALE = 0.7F;

	private TreeWheel() {
	}

	/** The hub's radius for a wheel of {@code radius}. */
	public static int hubRadius(int radius) {
		return Math.max(8, Math.round(radius * 0.3F));
	}

	/** The radius a ring springing open is drawn at, {@code openedAt} when it began (ms). */
	static int sprung(int radius, long openedAt) {
		return Math.round(radius * (0.86F + 0.14F * Ui.spring(Ui.progress(openedAt, 0L, OPEN_MS))));
	}

	// ---- the first ring: slices --------------------------------------------------------------------------------------

	/** The slice under the pointer at {@code dx, dy} from the middle of a first ring of {@code n}: {@link #HUB}, a slice, or {@link #NONE}. */
	public static int sliceAt(double dx, double dy, int radius, int n, boolean hub) {
		double far = Math.sqrt(dx * dx + dy * dy);
		if (far <= hubRadius(radius)) {
			return hub ? HUB : NONE;
		}
		if (far > radius + 8 || n <= 0) {
			return NONE;
		}
		double slice = Math.PI * 2.0 / n;
		return Math.floorMod((int)Math.round((Math.atan2(dy, dx) + Math.PI / 2.0) / slice), n);
	}

	/**
	 * The first ring: {@code names} as slices clockwise from the top, each in its {@code accents} colour; {@code lit} (a
	 * slice, {@link #HUB} or {@link #NONE}) lights; {@code hub} the words in the middle, or null for none. {@code pressed}: the
	 * lit one sinks and the rest dim (the moment after a click); {@code pickedAt} the click's time for its ripple (0: none).
	 */
	public static void slices(GuiGraphicsExtractor g, Font font, int cx, int cy, int radius, List<Component> names, int[] accents,
		@Nullable Component hub, int lit, long openedAt, boolean pressed, long pickedAt) {
		slices(g, font, cx, cy, radius, names, accents, null, null, hub, lit, openedAt, pressed, pickedAt);
	}

	/**
	 * {@link #slices}, with {@code buttons}: the whole label of the one option a slice stands for (null for a slice that
	 * opens a tree), drawn on a vanilla button at the end of an arm out of the slice's rim, at {@code boxes}
	 * ({@link #sliceBoxes}).
	 */
	public static void slices(GuiGraphicsExtractor g, Font font, int cx, int cy, int radius, List<Component> names, int[] accents,
		@Nullable String @Nullable [] buttons, int @Nullable [] @Nullable [] boxes, @Nullable Component hub, int lit, long openedAt, boolean pressed,
		long pickedAt) {
		int n = names.size();
		int r = sprung(radius, openedAt);
		Ui.shadowDisc(g, cx, cy, r, 1.0F);
		TalkLook.disc(g, cx, cy, r, 0, 1);
		int inner = hubRadius(r);
		double slice = Math.PI * 2.0 / Math.max(1, n);
		// each slice tinted its colour, the lit one strongly
		int[] fills = new int[n];
		for (int i = 0; i < n; i++) {
			float a = i == lit ? pressed ? 0.6F : 0.42F : pressed ? 0.06F : 0.14F;
			fills[i] = Ui.fade(accents[i], a);
		}
		fillSlices(g, cx, cy, inner + 1, r - 1, n, fills);
		// the dividers between them
		if (n > 1) {
			int line = TalkLook.LIGHT ? 0xFF555555 : 0x70FFFFFF;
			for (int i = 0; i < n; i++) {
				double t = -Math.PI / 2.0 + (i + 0.5) * slice;
				for (int d = inner + 2; d < r - 1; d += 2) {
					int x = cx + (int)Math.round(Math.cos(t) * d), y = cy + (int)Math.round(Math.sin(t) * d);
					g.fill(x, y, x + 1, y + 1, line);
				}
			}
		}
		if (lit >= 0 && lit < n) {
			// the lit slice's rim in its colour
			arc(g, cx, cy, r - 1, -Math.PI / 2.0 + lit * slice, slice, accents[lit]);
			arc(g, cx, cy, r - 2, -Math.PI / 2.0 + lit * slice, slice, Ui.fade(accents[lit], 0.5F));
		}
		// each slice's name, popping in one after another, lifted outward while lit
		for (int i = 0; i < n; i++) {
			float pop = Ui.spring(Ui.progress(openedAt, i * STAGGER_MS * 2, OPEN_MS));
			double t = -Math.PI / 2.0 + i * slice;
			boolean on = i == lit;
			double d = inner + (r - inner) * 0.52 + (on && !pressed ? 2.0 : 0.0) + (on && pressed ? -1.0 : 0.0);
			int lx = cx + (int)Math.round(Math.cos(t) * d), ly = cy + (int)Math.round(Math.sin(t) * d);
			int room = wordRoom(r, inner, d, t, slice);
			String word = names.get(i).getString();
			// (a word too wide for its slice is shrunk to fit; only past the smallest size is it cut)
			float fit = Math.max(WORD_MIN_SCALE, Math.min(1.0F, (float)room / Math.max(1, font.width(word))));
			String text = Ui.cut(font, word, Math.round(room / fit));
			g.pose().pushMatrix();
			g.pose().translate(lx, ly);
			g.pose().scale(Math.max(0.01F, pop * fit * (on && !pressed ? 1.08F : 1.0F)));
			int color = TalkLook.ink(on ? Ui.mix(accents[i], 0xFFFFFFFF, 0.35F) : pressed ? Ui.fade(accents[i], 0.5F) : accents[i]);
			g.text(font, text, -font.width(text) / 2, -4, color, TalkLook.shadow());
			g.pose().popMatrix();
		}
		if (buttons != null && boxes != null) {
			// (Andy 2026-12-11) a slice standing for one option: an arm out of its rim to the option's whole label, on a button
			for (int i = 0; i < n && i < boxes.length; i++) {
				int[] b = boxes[i];
				if (b == null || i >= buttons.length || buttons[i] == null) {
					continue;
				}
				double t = -Math.PI / 2.0 + i * slice;
				boolean on = i == lit;
				int arm = on ? TalkLook.ink(accents[i]) : pressed ? TalkLook.ARM_DIM : TalkLook.ink(Ui.fade(accents[i], 0.8F));
				for (int d = r - 1; d <= radius + SLICE_ARM; d++) {
					int px = cx + (int)Math.round(Math.cos(t) * d), py = cy + (int)Math.round(Math.sin(t) * d);
					g.fill(px, py, px + (on ? 2 : 1), py + (on ? 2 : 1), arm);
				}
				float pop = Ui.spring(Ui.progress(openedAt, i * STAGGER_MS * 2, OPEN_MS));
				int mx = (b[0] + b[2]) / 2, my = (b[1] + b[3]) / 2;
				g.pose().pushMatrix();
				g.pose().translate(mx, my);
				g.pose().scale(Math.max(0.01F, pop));
				g.pose().translate(-mx, -my);
				TalkLook.option(g, font, b[0], b[1], b[2], b[3], buttons[i], LABEL_PAD, on && !pressed, pressed && on, pressed && !on);
				g.pose().popMatrix();
			}
		}
		hub(g, font, cx, cy, inner, hub, lit == HUB, pressed, LEAVE);
		ripple(g, cx, cy, lit >= 0 && lit < n ? -Math.PI / 2.0 + lit * slice : Double.NaN, (r + inner) / 2, pickedAt,
			lit >= 0 && lit < n ? accents[lit] : LEAVE);
	}

	/**
	 * How wide a slice's word may be, its middle {@code d} out at angle {@code t} in a slice {@code slice} wide: across the
	 * slice (the chord) where the slice stands above or below the middle; where it stands beside it the word runs along the
	 * band between hub and rim, so that band (or the chord, if narrower) holds it; and between the two on a slant.
	 */
	private static int wordRoom(int r, int inner, double d, double t, double slice) {
		double chord = 2 * d * Math.sin(Math.min(slice, Math.PI) / 2.0) - 4;
		double band = 2 * Math.min(d - inner, r - d) - 2;
		double side = Math.abs(Math.cos(t));
		return (int)Math.max(20, Math.min(r * 1.4, chord * (1.0 - side) + Math.min(chord, band) * side));
	}

	/**
	 * Where each slice's button sits, out of its rim ({@code null} for a slice with no button: {@code buttons[i]} null):
	 * {x0, y0, x1, y1}, beside the rim at the slice's middle as a tree ring's labels are ({@link #boxes}).
	 */
	public static int @Nullable [] @Nullable [] sliceBoxes(Font font, int cx, int cy, int radius, @Nullable String @Nullable [] buttons) {
		if (buttons == null) {
			return null;
		}
		int n = buttons.length;
		int[][] boxes = new int[n][];
		double slice = Math.PI * 2.0 / Math.max(1, n);
		for (int i = 0; i < n; i++) {
			if (buttons[i] == null) {
				continue;
			}
			double s = Math.sin(i * slice), c = Math.cos(i * slice);
			int tx = cx + (int)Math.round((radius + SLICE_ARM) * s), ty = cy - (int)Math.round((radius + SLICE_ARM) * c);
			int lw = font.width(buttons[i]) + LABEL_PAD * 2;
			int x0 = s > 0.3 ? tx + 1 : s < -0.3 ? tx - 1 - lw : tx - lw / 2;
			int y0 = Math.abs(s) > 0.3 ? ty - LABEL_HIGH / 2 : c > 0.0 ? ty - LABEL_HIGH : ty;
			boxes[i] = new int[] {x0, y0, x0 + lw, y0 + LABEL_HIGH};
		}
		return boxes;
	}

	/** How far right of the middle a first ring's buttons reach past the rim (0 with none on the right). */
	public static int sliceRightRoom(Font font, @Nullable String @Nullable [] buttons) {
		if (buttons == null) {
			return 0;
		}
		double slice = Math.PI * 2.0 / Math.max(1, buttons.length);
		int room = 0;
		for (int i = 0; i < buttons.length; i++) {
			if (buttons[i] == null) {
				continue;
			}
			double s = Math.sin(i * slice);
			int lw = font.width(buttons[i]) + LABEL_PAD * 2;
			if (s > 0.3) {
				room = Math.max(room, SLICE_ARM + 1 + lw);
			} else if (Math.abs(s) <= 0.3) {
				room = Math.max(room, lw / 2 - (int)Math.round(SLICE_ARM * s));
			}
		}
		return room;
	}

	/** How far below the middle the first ring and its buttons reach. */
	public static int sliceBelow(int radius, int @Nullable [] @Nullable [] boxes, int cy) {
		int below = radius;
		if (boxes != null) {
			for (int[] b : boxes) {
				if (b != null) {
					below = Math.max(below, b[3] - cy);
				}
			}
		}
		return below;
	}

	/** {@link #sliceAt}, with the slices' buttons ({@link #sliceBoxes}) taking the pointer first. */
	public static int sliceAt(int mouseX, int mouseY, int cx, int cy, int radius, int n, boolean hub, int @Nullable [] @Nullable [] boxes) {
		if (boxes != null) {
			for (int i = 0; i < boxes.length && i < n; i++) {
				int[] b = boxes[i];
				if (b != null && mouseX >= b[0] && mouseX < b[2] && mouseY >= b[1] && mouseY < b[3]) {
					return i;
				}
			}
		}
		return sliceAt(mouseX - cx, mouseY - cy, radius, n, hub);
	}

	// ---- a tree's ring: arms -------------------------------------------------------------------------------------------

	/** The angle step between {@code n} arms (four arms at least: up, right, down, left). */
	public static double step(int n) {
		return Math.PI * 2.0 / Math.max(n, 4);
	}

	/** Where each of {@code labels} sits at the end of its arm: {x0, y0, x1, y1}. */
	public static int[][] boxes(Font font, int cx, int cy, int radius, String[] labels) {
		int n = labels.length;
		double step = step(n);
		int[][] boxes = new int[n][4];
		for (int i = 0; i < n; i++) {
			double s = Math.sin(i * step), c = Math.cos(i * step);
			int tx = cx + (int)Math.round((radius + 2) * s), ty = cy - (int)Math.round((radius + 2) * c);
			int lw = font.width(labels[i]) + LABEL_PAD * 2;
			int x0 = s > 0.3 ? tx + 2 : s < -0.3 ? tx - 2 - lw : tx - lw / 2;
			int y0 = Math.abs(s) > 0.3 ? ty - LABEL_HIGH / 2 : c > 0.0 ? ty - LABEL_HIGH - 1 : ty + 1;
			boxes[i] = new int[] {x0, y0, x0 + lw, y0 + LABEL_HIGH};
		}
		return boxes;
	}

	/** How far right of the middle the labels reach past the rim (to keep the wheel clear of what's beside it). */
	public static int rightRoom(Font font, String[] labels) {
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

	/** The spoke under the pointer at {@code mouseX, mouseY}: its label, else the arm in its direction; the hub; or {@link #NONE}. */
	public static int armAt(int mouseX, int mouseY, int cx, int cy, int radius, int[][] boxes, boolean hub) {
		for (int i = 0; i < boxes.length; i++) {
			if (mouseX >= boxes[i][0] && mouseX < boxes[i][2] && mouseY >= boxes[i][1] && mouseY < boxes[i][3]) {
				return i;
			}
		}
		double dx = mouseX - cx, dy = mouseY - cy, far = Math.sqrt(dx * dx + dy * dy);
		if (far <= hubRadius(radius)) {
			return hub ? HUB : NONE;
		}
		if (far <= radius + 6) {
			int slots = Math.max(boxes.length, 4);
			int arm = Math.floorMod((int)Math.round(Math.atan2(dx, -dy) / step(boxes.length)), slots);
			return arm < boxes.length ? arm : NONE;
		}
		return NONE;
	}

	/**
	 * A tree's ring in its {@code accent}: an arm to each of {@code labels} (at {@code boxes}), {@code lit} lit with its
	 * wedge filled, {@code hub} (Back) in the middle or null, {@code centre}'s lines (who they are) instead when there's no
	 * hub and room. {@code pressed}, {@code pickedAt}: as {@link #slices}; {@code flash} brightens the rim (0 none, 1 full).
	 */
	public static void arms(GuiGraphicsExtractor g, Font font, int cx, int cy, int radius, String[] labels, int[][] boxes, int accent,
		@Nullable Component hub, int lit, long openedAt, boolean pressed, long pickedAt, float flash, @Nullable List<WheelCentre.Line> centre) {
		arms(g, font, cx, cy, radius, labels, boxes, null, accent, hub, lit, openedAt, pressed, pickedAt, flash, centre);
	}

	/** {@link #arms}, with the spokes {@code dim} marks greyed (they can't be picked: no coin for the fine, no food to give). */
	public static void arms(GuiGraphicsExtractor g, Font font, int cx, int cy, int radius, String[] labels, int[][] boxes, boolean @Nullable [] dim,
		int accent, @Nullable Component hub, int lit, long openedAt, boolean pressed, long pickedAt, float flash, @Nullable List<WheelCentre.Line> centre) {
		int n = labels.length;
		double step = step(n);
		int r = sprung(radius, openedAt);
		Ui.shadowDisc(g, cx, cy, r, 1.0F);
		int rim = pressed ? TalkLook.ink(accent) : flash > 0.0F ? HailsClient.lerp(TalkLook.ink(accent), 0xFFFFFFFF, flash) : TalkLook.ink(Ui.fade(accent, 0.8F));
		TalkLook.disc(g, cx, cy, r, rim, pressed || flash > 0.5F ? 2 : 1);
		int inner = hub != null ? hubRadius(r) : Math.max(7, r - 10);
		if (lit >= 0 && lit < n) {
			// the lit spoke's wedge in the tree's colour
			wedge(g, cx, cy, inner + 1, r - 1, Math.atan2(-Math.cos(lit * step), Math.sin(lit * step)), step, Ui.fade(accent, pressed ? 0.5F : 0.3F));
		}
		for (int i = 0; i < n; i++) {
			double s = Math.sin(i * step), c = Math.cos(i * step);
			int thick = i == lit ? pressed ? 3 : 2 : 1;
			int color = i == lit ? TalkLook.ink(accent) : pressed ? TalkLook.ARM_DIM : TalkLook.ARM;
			for (int d = inner + 1; d <= r - 2; d++) {
				int px = cx + (int)Math.round(d * s), py = cy - (int)Math.round(d * c);
				g.fill(px, py, px + thick, py + thick, color);
			}
		}
		for (int i = 0; i < n; i++) {
			float pop = Ui.spring(Ui.progress(openedAt, i * STAGGER_MS, OPEN_MS));
			int[] b = boxes[i];
			if (pop < 0.999F) {
				int mx = (b[0] + b[2]) / 2, my = (b[1] + b[3]) / 2;
				g.pose().pushMatrix();
				g.pose().translate(mx, my);
				g.pose().scale(Math.max(0.01F, pop));
				g.pose().translate(-mx, -my);
				TalkLook.option(g, font, b[0], b[1], b[2], b[3], labels[i], LABEL_PAD, i == lit && !pressed, pressed && i == lit,
					pressed && i != lit || dim != null && dim[i]);
				g.pose().popMatrix();
			} else {
				TalkLook.option(g, font, b[0], b[1], b[2], b[3], labels[i], LABEL_PAD, i == lit && !pressed, pressed && i == lit,
					pressed && i != lit || dim != null && dim[i]);
			}
		}
		if (hub != null) {
			hub(g, font, cx, cy, inner, hub, lit == HUB, pressed, accent);
		} else if (centre != null) {
			WheelCentre.draw(g, font, centre, cx, cy, r * 2 - 14);
		}
		if (lit >= 0 && lit < n) {
			int[] b = boxes[lit];
			ripple(g, (b[0] + b[2]) / 2, (b[1] + b[3]) / 2, pickedAt, accent);
		}
	}

	/**
	 * (Andy 2026-12-11: "you should not be shown your exact wording ... before your character says it, just a short
	 * summary") What's pointed at, summed up in a box: {@code heading} (its topic) in {@code headingColor} over {@code gist}
	 * (its label, whole), never the line you'll say. Its bottom right corner at {@code right, bottom}, {@code width} wide at
	 * most, two rows of gist at most.
	 */
	public static void gistBox(GuiGraphicsExtractor g, Font font, Component heading, int headingColor, Component gist, int right, int bottom, int width) {
		List<net.minecraft.util.FormattedCharSequence> rows = font.split(gist, width - DialogueCinematic.BOX_PAD * 2);
		rows = rows.subList(0, Math.min(GIST_ROWS, rows.size()));
		int wide = font.width(heading);
		for (net.minecraft.util.FormattedCharSequence row : rows) {
			wide = Math.max(wide, font.width(row));
		}
		int rowHigh = font.lineHeight + 1;
		int x0 = right - wide - DialogueCinematic.BOX_PAD * 2, y0 = bottom - DialogueCinematic.BOX_PAD * 2 - (rows.size() + 1) * rowHigh - 2;
		TalkLook.box(g, x0, y0, right, bottom);
		int y = y0 + DialogueCinematic.BOX_PAD;
		TalkLook.text(g, font, heading.getVisualOrderText(), x0 + DialogueCinematic.BOX_PAD, y, TalkLook.ink(headingColor));
		y += rowHigh + 2;
		for (net.minecraft.util.FormattedCharSequence row : rows) {
			TalkLook.text(g, font, row, x0 + DialogueCinematic.BOX_PAD, y, TalkLook.TEXT);
			y += rowHigh;
		}
	}

	/** Rows of gist at most in a {@link #gistBox}. */
	public static final int GIST_ROWS = 2;

	// ---- parts ---------------------------------------------------------------------------------------------------------

	/** The hub: a small disc with {@code words} (Leave, Back), lit in {@code accent} while pointed at. */
	private static void hub(GuiGraphicsExtractor g, Font font, int cx, int cy, int radius, @Nullable Component words, boolean lit, boolean pressed,
		int accent) {
		if (words == null) {
			g.fill(cx - 1, cy - 1, cx + 2, cy + 2, TalkLook.ARM);
			return;
		}
		Ui.disc(g, cx, cy, radius, lit ? Ui.fade(accent, pressed ? 0.7F : 0.45F) : TalkLook.LIGHT ? 0x40000000 : 0x60000000);
		ring(g, cx, cy, radius, lit ? TalkLook.ink(accent) : TalkLook.LIGHT ? 0x80555555 : 0x40FFFFFF);
		String text = Ui.cut(font, words.getString(), radius * 2 + 10);
		int color = lit ? TalkLook.ink(Ui.mix(accent, 0xFFFFFFFF, 0.4F)) : TalkLook.ink(TalkLook.FAINT);
		g.text(font, text, cx - font.width(text) / 2 + 1, cy - 3 + (pressed && lit ? 1 : 0), color, TalkLook.shadow());
	}

	/** A pick's ripple from the slice's middle at {@code angle} ({@code at} from the centre). */
	private static void ripple(GuiGraphicsExtractor g, int cx, int cy, double angle, int at, long pickedAt, int accent) {
		if (Double.isNaN(angle)) {
			ripple(g, cx, cy, pickedAt, accent);
			return;
		}
		ripple(g, cx + (int)Math.round(Math.cos(angle) * at), cy + (int)Math.round(Math.sin(angle) * at), pickedAt, accent);
	}

	private static void ripple(GuiGraphicsExtractor g, int x, int y, long pickedAt, int accent) {
		if (pickedAt <= 0) {
			return;
		}
		float t = Ui.progress(pickedAt, 0L, PICK_MS);
		if (t > 0.0F && t < 1.0F) {
			Ui.ripple(g, x, y, 18, t, Ui.lit() ? accent : 0xFFFFFFFF);
		}
	}

	/** {@code n} slices from the top clockwise, between radii {@code inner} and {@code outer}, each its colour: row by row. */
	private static void fillSlices(GuiGraphicsExtractor g, int cx, int cy, int inner, int outer, int n, int[] colors) {
		if (n <= 0) {
			return;
		}
		double slice = Math.PI * 2.0 / n;
		for (int y = -outer; y <= outer; y++) {
			int runStart = 0, runColor = 0;
			boolean inRun = false;
			for (int x = -outer; x <= outer + 1; x++) {
				int d2 = x * x + y * y;
				int color = 0;
				boolean in = x <= outer && d2 <= outer * outer && d2 >= inner * inner;
				if (in) {
					int i = Math.floorMod((int)Math.round((Math.atan2(y, x) + Math.PI / 2.0) / slice), n);
					color = colors[i];
				}
				if (inRun && (!in || color != runColor)) {
					g.fill(cx + runStart, cy + y, cx + x, cy + y + 1, runColor);
					inRun = false;
				}
				if (in && !inRun) {
					runStart = x;
					runColor = color;
					inRun = true;
				}
			}
		}
	}

	/** A slice of a ring (between radii {@code inner} and {@code outer}), centred on {@code mid}, {@code span} wide: row by row. */
	private static void wedge(GuiGraphicsExtractor g, int cx, int cy, int inner, int outer, double mid, double span, int color) {
		for (int y = -outer; y <= outer; y++) {
			int start = Integer.MIN_VALUE;
			for (int x = -outer; x <= outer + 1; x++) {
				int d2 = x * x + y * y;
				boolean in = x <= outer && d2 <= outer * outer && d2 >= inner * inner
					&& Math.abs(Math.IEEEremainder(Math.atan2(y, x) - mid, Math.PI * 2.0)) <= span / 2.0;
				if (in && start == Integer.MIN_VALUE) {
					start = x;
				} else if (!in && start != Integer.MIN_VALUE) {
					g.fill(cx + start, cy + y, cx + x, cy + y + 1, color);
					start = Integer.MIN_VALUE;
				}
			}
		}
	}

	/** An arc of a circle, centred on {@code mid} and {@code span} wide (radians). */
	private static void arc(GuiGraphicsExtractor g, int cx, int cy, int radius, double mid, double span, int color) {
		int steps = Math.max(8, (int)(radius * span * 1.5));
		for (int k = 0; k <= steps; k++) {
			double t = mid - span / 2.0 + span * k / steps;
			int x = cx + (int)Math.round(Math.cos(t) * radius), y = cy + (int)Math.round(Math.sin(t) * radius);
			g.fill(x, y, x + 1, y + 1, color);
		}
	}

	/** A thin dotted circle. */
	private static void ring(GuiGraphicsExtractor g, int cx, int cy, int radius, int color) {
		int steps = Math.max(24, radius * 6);
		for (int k = 0; k < steps; k++) {
			double t = k * Math.PI * 2.0 / steps;
			int x = cx + (int)Math.round(Math.cos(t) * radius), y = cy + (int)Math.round(Math.sin(t) * radius);
			g.fill(x, y, x + 1, y + 1, color);
		}
	}
}
