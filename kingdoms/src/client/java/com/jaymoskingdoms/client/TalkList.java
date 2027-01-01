package com.jaymoskingdoms.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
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
 *
 * <p>Andy's picks t1, t2, t6 and t7 (2026-12-25, after "the talk and hails screen are too large and distracting ... how does
 * crimson desert do it?"): the list is short and on the right, and since his pick of 2026-12-27 low, with no panel behind it, the words
 * spoken low on the left; five rows at a
 * time, then More (the next five; the scroll wheel turns them too), then Leave or Back, numbered 0. Over the rows, one line
 * of who they are ({@link Head}: a dot in their mood's colour, their name, their mood, your hearts) with the screen's own
 * buttons (Gift, Trade) small at its end; pointing at that line opens their full card beside the list. Drawn at the Talk
 * size ({@link TalkSettings}). A list that has only just come up, or just turned, takes no click for a moment
 * ({@link #settled}), so a click meant for the line before it never picks a row or Leave.
 */
public final class TalkList {
	/**
	 * A row's height, the list's padding, its widest and narrowest, its gap over what's under it (GUI pixels, before the Talk
	 * size), and how far in from the screen's right edge it stands.
	 */
	public static final int ROW = 11, PAD = 4, WIDE = 200, NARROW = 140, GAP = 6, EDGE = 10;
	/** How much taller a row is for each line more its words need. */
	private static final int LINE = 10;
	/** How far a row's words start in, after its number. */
	static final int NUMBER_ROOM = 12;
	/** The who-they-are line's height; a button's padding across, its height and the gap between two. */
	/** Room at the end of a row that weighs, for its square. */
	private static final int WEIGH_ROOM = 8, WARN_H = 13;
	static final int HEAD_H = 12, CHIP_PAD = 3, CHIP_H = 10, CHIP_GAP = 2;
	/** The full card's widest and its gap from the list. */
	static final int CARD_WIDE = 170, CARD_GAP = 4;
	/** Rows at once (Andy's pick t2: "5, then More, then Leave"). */
	public static final int PER_PAGE = 5;
	/**
	 * Rows at once on a talk's first list (Andy's pick p1, 2026-12-25): the two simple replies go first, so the trees, Matter
	 * and Quests still fit before More.
	 */
	public static final int ROOT_PAGE = 7;
	/** Rows a page held as last drawn (for the number keys). */
	private static int perPage = PER_PAGE;
	/** The words and the faint words: on every look the pale ones, as they stand on the world and not on a box; a button's plate. */
	private static final int TEXT = 0xFFFFFFFF, FAINT = 0xFFB4B4BC, CHIP_PLATE = 0x9014100C;
	/** A list this new (ms since it came up or turned) takes no click. */
	static final long SETTLE_MS = 300L;
	/** What {@link #draw} and {@link #key} give for the More row. */
	public static final int MORE = -5;
	/** The arrow a tree's row ends with. */
	static final String OPENS = " \u203A";
	private static final int HEART = 0xFFFF6A80, DOT_RIM = 0x80000000;

	/** Where the list was last drawn on screen: {x0, y0, x1, y1}; its header's foot; its scale. */
	private static int[] last = new int[4];
	private static int headFoot;
	private static float lastScale = 1.0F;
	/** The buttons on the header as last drawn, on screen: {x0, y0, x1, y1} each. */
	private static int[][] chips = new int[0][];
	/** Whether the header (off its buttons) was pointed at when last drawn. */
	private static boolean headPointed;
	/** The page shown, how many there are, the list it's a page of, and when it last turned (ms). */
	private static int page, pages = 1;
	private static String pageOf = "";
	private static long turnedAt;

	private TalkList() {
	}

	/** What the list last showed, and which page of it: something else is up when it changes. */
	static String showing() {
		return page + "/" + pageOf;
	}

	/** One row: its words, its colour (0: plain), whether it opens a list of its own, whether it can't be picked now. */
	/** One row. {@code weighs}: 1 for a kind reply, -1 for a cruel one, that will be felt ({@link com.jaymoskingdoms.Weighs}). */
	public record Entry(String label, int accent, boolean opens, boolean dim, int weighs) {
		public Entry(String label, int accent, boolean opens, boolean dim) {
			this(label, accent, opens, dim, 0);
		}

		public static Entry plain(String label) {
			return new Entry(label, 0, false, false);
		}
	}

	/** A small button at the end of the who-they-are line: its words, and whether it can be pressed now. */
	public record Chip(Component label, boolean active) {
	}

	/** The line over the rows: who they are in one line, their full card (shown while it's pointed at), and its buttons. */
	public record Head(WheelCentre.Brief brief, List<WheelCentre.Line> card, List<Chip> chips) {
	}

	/** The top of the bottom letterbox bar while a talk is on (GUI pixels). */
	public static int floor(int height) {
		return height - Math.round(height * DialogueCinematic.BAR_SHARE);
	}

	/**
	 * Lays out and draws {@code entries} (a page of {@link #PER_PAGE} of them, then More) and the {@code hub} (Leave, Back;
	 * null for none) as the list's last row, on the right; {@code head} (who they are) over the rows if given. Returns the
	 * row under the mouse: its index in {@code entries}, {@link #MORE}, {@link TreeWheel#HUB}, or {@link TreeWheel#NONE}.
	 * {@code lit} lights a row (the same numbering) when nothing is under the mouse (-1 none); {@code pressed}: the moment after
	 * a click; {@code openedAt}: when this list came up.
	 */
	public static int draw(GuiGraphicsExtractor g, Font font, int width, int height, List<Entry> entries, @Nullable Component hub, int hubAccent,
		@Nullable Head head, int mouseX, int mouseY, int lit, long openedAt, boolean pressed) {
		return draw(g, font, width, height, entries, hub, hubAccent, head, mouseX, mouseY, lit, openedAt, pressed, PER_PAGE);
	}

	/** {@link #draw}, {@code pageRows} rows to a page ({@link #PER_PAGE}, or {@link #ROOT_PAGE} on a talk's first list). */
	public static int draw(GuiGraphicsExtractor g, Font font, int width, int height, List<Entry> entries, @Nullable Component hub, int hubAccent,
		@Nullable Head head, int mouseX, int mouseY, int lit, long openedAt, boolean pressed, int pageRows) {
		int per = Math.max(1, pageRows);
		perPage = per;
		float scale = TalkSettings.scale();
		// the page: back to the first when the list changes
		StringBuilder key = new StringBuilder();
		for (Entry e : entries) {
			key.append(e.label()).append('|');
		}
		key.append(hub == null ? "" : hub.getString());
		if (!key.toString().equals(pageOf)) {
			pageOf = key.toString();
			page = 0;
		}
		pages = Math.max(1, (entries.size() + per - 1) / per);
		page = Math.floorMod(page, pages);
		int from = page * per;
		List<Entry> shown = entries.subList(Math.min(from, entries.size()), Math.min(entries.size(), from + per));
		boolean more = pages > 1;
		int n = shown.size() + (more ? 1 : 0) + (hub != null ? 1 : 0);
		Component moreLabel = Component.translatable("gui.jaymoskingdoms.talk.more");
		String pageText = (page + 1) + "/" + pages;

		// how wide: the widest row, the header's line and its buttons
		int wide = NARROW;
		for (Entry e : shown) {
			wide = Math.max(wide, font.width(e.label() + (e.opens() ? OPENS : "")) + NUMBER_ROOM + PAD * 2 + 4 + (e.weighs() != 0 ? WEIGH_ROOM : 0));
		}
		if (hub != null) {
			wide = Math.max(wide, font.width(hub) + NUMBER_ROOM + PAD * 2 + 4);
		}
		String about = "";
		int chipsWide = 0;
		if (head != null) {
			about = about(head.brief());
			for (Chip c : head.chips()) {
				chipsWide += font.width(c.label()) + CHIP_PAD * 2 + CHIP_GAP;
			}
			wide = Math.max(wide, PAD + 7 + font.width(about) + 4 + chipsWide + PAD);
		}
		wide = Math.min(Math.min(WIDE, Math.round((width - 20) / scale)), wide);
		int headH = head == null ? 0 : HEAD_H + 2;
		// (an answer too long for the widest list goes on underneath, all of it to be read)
		List<List<FormattedCharSequence>> words = new ArrayList<>();
		int[] rowY = new int[n + 1];
		for (int i = 0; i < n; i++) {
			if (i < shown.size()) {
				Entry e = shown.get(i);
				words.add(font.split(Component.literal(e.label() + (e.opens() ? OPENS : "")), wide - PAD * 2 - NUMBER_ROOM - (e.weighs() != 0 ? WEIGH_ROOM : 0)));
			}
			rowY[i + 1] = rowY[i] + ROW + (i < shown.size() ? Math.max(0, words.get(i).size() - 1) * LINE : 0);
		}
		int high = PAD * 2 + headH + rowY[n];

		// where: low on the right, its foot just over the bottom bar, clear of the top bar; over the subtitle instead where the
		// screen is too narrow for the two side by side
		int bar = Math.round(height * DialogueCinematic.BAR_SHARE);
		int ox = Math.round(width - EDGE - wide * scale);
		int bottom = floor(height) - DialogueCinematic.SUB_GAP;
		if (DialogueCinematic.on() && ox < DialogueCinematic.SUB_LEFT + (DialogueCinematic.subWrap(width, scale) + TypedLine.SUB_PAD_X * 2 + TypedLine.SUB_SOFT) * scale) {
			bottom -= Math.round((DialogueCinematic.SUB_ROWS * (font.lineHeight + 1) + TypedLine.SUB_PAD_Y * 2) * scale) + GAP;
		}
		int oy = Math.max(bar + 2, Math.round(bottom - high * scale));
		last = new int[] {ox, oy, Math.round(ox + wide * scale), Math.round(oy + high * scale)};
		lastScale = scale;
		// the mouse in the list's own pixels
		int mx = (int) Math.floor((mouseX - ox) / scale), my = (int) Math.floor((mouseY - oy) / scale);

		g.pose().pushMatrix();
		g.pose().translate(ox, oy);
		g.pose().scale(scale, scale);
		// (no box behind the rows: words in the world's light, each with its shadow)
		headPointed = false;
		chips = new int[0][];
		if (head != null) {
			drawHead(g, font, head, about, wide, mx, my, ox, oy, scale);
		}
		headFoot = Math.round(oy + (PAD + headH) * scale);

		int at = TreeWheel.NONE;
		int rows = PAD + headH;
		if (mx >= 0 && mx < wide && my >= rows && my < rows + rowY[n]) {
			at = 0;
			while (my >= rows + rowY[at + 1]) {
				at++;
			}
		}
		int shownLit = lit >= 0 ? (lit >= from && lit < from + shown.size() ? lit - from : TreeWheel.NONE)
			: lit == MORE && more ? shown.size() : lit == TreeWheel.HUB && hub != null ? n - 1 : TreeWheel.NONE;
		int on = at != TreeWheel.NONE ? at : shownLit;
		long since = Math.max(openedAt, turnedAt);
		for (int i = 0; i < n; i++) {
			boolean isMore = more && i == shown.size();
			boolean isHub = hub != null && i == n - 1;
			Entry e = isHub ? new Entry(hub.getString(), hubAccent, false, false)
				: isMore ? new Entry(moreLabel.getString(), 0, false, false) : shown.get(i);
			boolean lights = i == on;
			// (a new list rises in row by row)
			float pop = Ui.spring(Ui.progress(since, i * TreeWheel.STAGGER_MS, TreeWheel.OPEN_MS));
			int tall = rowY[i + 1] - rowY[i];
			int y = rows + rowY[i] + Math.round((1.0F - pop) * 3.0F) + (lights && pressed ? 1 : 0);
			if (e.weighs() != 0 && !e.dim()) {
				// (Andy's pick, 2026-12-27: "the whole row tinted ... you can't be surprised by it") and a square at its end
				int tint = 0xFF000000 | (e.weighs() > 0 ? com.jaymoskingdoms.Weighs.KIND : com.jaymoskingdoms.Weighs.CRUEL);
				g.fill(2, y, wide - 2, y + tall - 1, Ui.fade(tint, lights ? pressed ? 0.6F : 0.45F : 0.2F));
				g.fill(2, y, 3, y + tall - 1, tint);
				g.fill(wide - PAD - 4, y + 3, wide - PAD, y + 7, tint);
			} else if (lights) {
				int accent = e.accent() != 0 ? e.accent() : TreeWheel.REPLY;
				g.fill(2, y, wide - 2, y + tall - 1, Ui.fade(accent, pressed ? 0.45F : 0.25F));
				g.fill(2, y, 3, y + tall - 1, accent);
			}
			String number = isHub ? "0" : (i + 1) + "";
			int ink = e.dim() || pressed && !lights ? FAINT : isHub && !lights ? 0xFFB8BEC8 : TEXT;
			g.text(font, number, PAD, y + 1, FAINT, true);
			int colour = e.accent() != 0 && !e.dim() ? lights ? Ui.mix(e.accent(), 0xFFFFFFFF, 0.35F) : e.accent() : ink;
			if (isMore || isHub) {
				g.text(font, Ui.cut(font, e.label(), wide - PAD * 2 - NUMBER_ROOM - (isMore ? font.width(pageText) + 4 : 0)), PAD + NUMBER_ROOM, y + 1, colour, true);
			} else {
				for (int j = 0; j < words.get(i).size(); j++) {
					g.text(font, words.get(i).get(j), PAD + NUMBER_ROOM, y + 1 + j * LINE, colour, true);
				}
			}
			if (isMore) {
				g.text(font, pageText, wide - PAD - font.width(pageText), y + 1, FAINT, true);
			}
		}
		int weighed = on >= 0 && on < shown.size() && !shown.get(on).dim() ? shown.get(on).weighs() : 0;
		if (weighed != 0) {
			// (the line above, while one that weighs is pointed at)
			int tint = 0xFF000000 | (weighed > 0 ? com.jaymoskingdoms.Weighs.KIND : com.jaymoskingdoms.Weighs.CRUEL);
			Component line = Component.translatable(weighed > 0 ? "karma.jaymoskingdoms.warn.kind" : "karma.jaymoskingdoms.warn.cruel");
			TalkLook.box(g, 0, -WARN_H - 3, Math.max(wide, font.width(line) + PAD * 2), -3);
			g.text(font, line, PAD, -WARN_H, Ui.mix(tint, 0xFFFFFFFF, 0.25F), true);
			g.fill(0, -4, Math.max(wide, font.width(line) + PAD * 2), -3, tint);
		}
		g.pose().popMatrix();
		if (at == TreeWheel.NONE) {
			return TreeWheel.NONE;
		}
		if (more && at == shown.size()) {
			return MORE;
		}
		if (hub != null && at == n - 1) {
			return TreeWheel.HUB;
		}
		return from + at;
	}

	/** {@code brief} in one line: their name, their mood and your hearts. */
	private static String about(WheelCentre.Brief brief) {
		// (a name you haven't been told shows as what they are, IntroNames)
		StringBuilder s = new StringBuilder(IntroNames.hide(brief.name()).getString());
		if (brief.feeling() != null) {
			s.append(" \u00B7 ").append(brief.feeling().getString());
		}
		if (brief.hearts() != null) {
			s.append(" \u00B7 ").append(Component.translatable("gui.jaymoskingdoms.wheel.hearts", brief.hearts()).getString());
		}
		return s.toString();
	}

	/**
	 * The header: a dot in their mood's colour, the one line of who they are, the buttons at its end; pointed at (off the
	 * buttons), their full card beside the list. In the list's own pixels ({@code mx}, {@code my} the mouse); {@code ox},
	 * {@code oy} and {@code scale} place it on screen, for the buttons' hit boxes.
	 */
	private static void drawHead(GuiGraphicsExtractor g, Font font, Head head, String about, int wide, int mx, int my, int ox, int oy, float scale) {
		WheelCentre.Brief b = head.brief();
		int y = PAD;
		// the buttons, right to left from the line's end
		int right = wide - PAD;
		int[][] boxes = new int[head.chips().size()][];
		int lit = -1;
		for (int i = head.chips().size() - 1; i >= 0; i--) {
			Chip c = head.chips().get(i);
			int w = font.width(c.label()) + CHIP_PAD * 2;
			int x0 = right - w, y0 = y + (HEAD_H - CHIP_H) / 2 - 1;
			boolean over = mx >= x0 && mx < right && my >= y0 && my < y0 + CHIP_H;
			if (over) {
				lit = i;
			}
			g.fill(x0, y0, right, y0 + CHIP_H, over && c.active() ? Ui.fade(TreeWheel.REPLY, 0.6F) : CHIP_PLATE);
			g.fill(x0, y0 + CHIP_H - 1, right, y0 + CHIP_H, 0x60000000);
			g.text(font, c.label().getString(), x0 + CHIP_PAD, y0 + 1, c.active() ? TEXT : FAINT, true);
			boxes[i] = new int[] {Math.round(ox + x0 * scale), Math.round(oy + y0 * scale), Math.round(ox + right * scale), Math.round(oy + (y0 + CHIP_H) * scale)};
			right = x0 - CHIP_GAP;
		}
		chips = boxes;
		// who they are
		g.fill(PAD - 1, y + 3, PAD + 5, y + 9, DOT_RIM);
		g.fill(PAD, y + 4, PAD + 4, y + 8, 0xFF000000 | b.mood());
		String line = Ui.cut(font, about, right - PAD - 7 - 2);
		String name = IntroNames.hide(b.name()).getString();
		int x = PAD + 7;
		if (line.startsWith(name)) {
			// (the name in its own colour, the rest plain, the hearts in theirs)
			g.text(font, name, x, y + 2, DialogueCinematic.NAME_COLOR, true);
			String rest = line.substring(name.length());
			int hearts = b.hearts() == null ? -1 : rest.lastIndexOf(" \u00B7 ");
			if (hearts >= 0 && hearts + 3 < rest.length()) {
				g.text(font, rest.substring(0, hearts + 3), x + font.width(name), y + 2, FAINT, true);
				g.text(font, rest.substring(hearts + 3), x + font.width(name) + font.width(rest.substring(0, hearts + 3)), y + 2, HEART, true);
			} else {
				g.text(font, rest, x + font.width(name), y + 2, FAINT, true);
			}
		} else {
			g.text(font, line, x, y + 2, DialogueCinematic.NAME_COLOR, true);
		}
		g.fill(2, y + HEAD_H + 1, wide - 2, y + HEAD_H + 2, 0x60FFFFFF);
		headPointed = lit < 0 && mx >= 0 && mx < wide && my >= 0 && my < y + HEAD_H + 2;
		if (headPointed && !head.card().isEmpty()) {
			// their full card, beside the list
			List<WheelCentre.Line> card = new java.util.ArrayList<>(head.card().size());
			int cw = 0;
			for (WheelCentre.Line l : head.card()) {
				Component t = IntroNames.hide(l.text());
				card.add(new WheelCentre.Line(t, l.colour()));
				cw = Math.max(cw, font.width(t));
			}
			cw = Math.min(CARD_WIDE, cw + PAD * 2);
			int ch = card.size() * (font.lineHeight + 1) + PAD * 2;
			int cx0 = -CARD_GAP - cw;
			TalkLook.box(g, cx0, 0, cx0 + cw, ch);
			WheelCentre.draw(g, font, card, cx0 + cw / 2, ch / 2, cw - PAD * 2);
		}
	}

	/** The header's button under ({@code x}, {@code y}) as last drawn (screen pixels), or -1. */
	public static int chip(double x, double y) {
		for (int i = 0; i < chips.length; i++) {
			int[] c = chips[i];
			if (c != null && x >= c[0] && x < c[2] && y >= c[1] && y < c[3]) {
				return i;
			}
		}
		return -1;
	}

	/** No list up this frame: nothing of it is pointed at, and it has no buttons to click. */
	public static void idle() {
		headPointed = false;
		chips = new int[0][];
		last = new int[4];
	}

	/** Whether the who-they-are line (off its buttons) was pointed at when last drawn: their full card is open. */
	public static boolean headPointed() {
		return headPointed;
	}

	/**
	 * The row a number key stands for in a list of {@code entries} rows (paged as last drawn) and a hub (if {@code hub}):
	 * 1 to 5 for the page's rows, the next number for More, 0 for the hub. {@link TreeWheel#NONE} for any other key.
	 */
	public static int key(int keyCode, int entries, boolean hub) {
		int digit;
		if (keyCode >= InputConstants.KEY_1 && keyCode <= InputConstants.KEY_9) {
			digit = keyCode - InputConstants.KEY_1;
		} else if (keyCode >= InputConstants.KEY_NUMPAD1 && keyCode <= InputConstants.KEY_NUMPAD9) {
			digit = keyCode - InputConstants.KEY_NUMPAD1;
		} else if (keyCode == InputConstants.KEY_0 || keyCode == InputConstants.KEY_NUMPAD0) {
			return hub ? TreeWheel.HUB : TreeWheel.NONE;
		} else {
			return TreeWheel.NONE;
		}
		int per = perPage;
		int count = Math.max(1, (entries + per - 1) / per);
		int at = Math.floorMod(page, count) * per;
		int onPage = Math.max(0, Math.min(per, entries - at));
		if (digit < onPage) {
			return at + digit;
		}
		return count > 1 && digit == onPage ? MORE : TreeWheel.NONE;
	}

	/** More picked: the next page (round to the first after the last), with a click. True when there was one to turn to. */
	public static boolean more() {
		return turn(1);
	}

	/** The scroll wheel over the list: the next page (down) or the last one (up). True when it turned. */
	public static boolean scroll(double x, double y, double scrollY) {
		return scrollY != 0.0 && over(x, y) && turn(scrollY < 0.0 ? 1 : -1);
	}

	private static boolean turn(int by) {
		if (pages <= 1) {
			return false;
		}
		page = Math.floorMod(page + by, pages);
		turnedAt = net.minecraft.util.Util.getMillis();
		Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
			net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.35F, 0.3F));
		return true;
	}

	/**
	 * (Andy 2026-12-25: "the screens also drop early due to mistaken left click inputs") Whether the list that came up at
	 * {@code openedAt} has been up long enough, and unturned long enough, to take a click ({@link #SETTLE_MS}).
	 */
	public static boolean settled(long openedAt) {
		return net.minecraft.util.Util.getMillis() - Math.max(openedAt, turnedAt) >= SETTLE_MS;
	}

	/** Whether ({@code x}, {@code y}) is over the list as last drawn. */
	public static boolean over(double x, double y) {
		return x >= last[0] && x < last[2] && y >= last[1] && y < last[3];
	}

	/** The list's width as last drawn (GUI pixels). */
	public static int lastWidth() {
		return last[2] - last[0];
	}

	/** The list's left and right as last drawn (GUI pixels): what sits over it lines up with these. */
	public static int left() {
		return last[0];
	}

	public static int right() {
		return last[2];
	}

	/** The top of the list as last drawn (GUI pixels): what sits above it goes over this. */
	public static int top() {
		return last[1];
	}
}
