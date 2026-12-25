package com.jaymoskingdoms.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * One spoken line in a talk's box, as every talk box shows it (Andy, 2026-11-28: "you need to be able to skip dialogue
 * by clicking the mouse button. it should just finish the text not fast forward past the message. every message should
 * finish and linger until the player acknowledges with a click. it should prompt them on screen for that as well").
 * The line types out a few letters a tick ({@link #CHARS_PER_TICK}); a click while it types puts the rest out at once
 * ({@link #click}), and nothing more. Once it is all out it stays, with "Click to continue" under it ({@link #PROMPT}),
 * until a click acknowledges it ({@link #acked}). Nothing moves on by itself.
 *
 * <p>Used by the talk camera's box ({@link DialogueCinematic}), the talk screens that draw their own box without MCA
 * ({@link TalkScreen}, {@link IllagerTalkScreen}) and story scenes ({@code StorySceneScreen}). {@link #draw} is the box
 * they share: the speaker's name, the line as far as it's out, and the prompt once it's all out.
 *
 * <p>Andy's picks d1 and d2 (after Mebahel's quest talk, ideas only): while a speaker's words type out, a soft murmur of
 * their own voice goes with them ({@link #voice}, {@code Voices#murmur}), a syllable every {@link #MURMUR_EVERY} letters,
 * and stops the moment a click puts the rest out. The typing waits a moment on a "..." ({@link #ELLIPSIS_PAUSE}), the box
 * jolts on a "!" ({@link #JOLT_TICKS}), and words marked to shake or sway move ({@link TalkMarks}).
 *
 * <p>A new line's box rises a few pixels into place as its words fade in (Andy, 2026-12-16: "any screen that progresses
 * should animate"), so the next line reads as new even where it looks like the last one ({@code ScreenMotion}).
 *
 * <p>Andy (2026-12-25: "the screens also drop early due to mistaken left click inputs, please prevent that so players dont
 * skip messages"): a click in the first moment of a line ({@link #START_GUARD_MS}) does nothing, so a click meant for the
 * line before can't race through this one, and a line all out only takes its acknowledging click once it has been up a
 * moment ({@link #READ_GUARD_MS}), so a double click finishes it and stops there.
 *
 * <p>Andy's picks t1 and t3 (2026-12-25, after "the talk and hails screen are too large and distracting"): the talk
 * camera's line is a subtitle ({@link #drawSubtitle}), the speaker's name in colour ahead of their words on the same
 * row ({@link #set(Component, Font, int, Component, int)}), two rows at a time on a soft dark backing, no frame.
 */
public final class TypedLine {
	/** How fast the words come out (letters a tick). */
	public static final float CHARS_PER_TICK = 1.5F;
	/** The prompt's lang key, and its colour. */
	public static final String PROMPT = "talk.jaymoskingdoms.click_on";
	static final int PROMPT_COLOR = 0xFFA8A8A8;
	/** The box's padding (the box itself is in the talk look, {@link TalkLook#box}). */
	static final int PAD = 6;
	/** A murmur's syllable every this many letters typed; its loudness; how far its pitch wanders. */
	static final int MURMUR_EVERY = 3;
	static final float MURMUR_VOLUME = 0.35F, MURMUR_WANDER = 0.12F;
	/** The typing waits this long on a "..." (ticks); the box jolts this long on a "!" (ticks). */
	static final int ELLIPSIS_PAUSE = 10, JOLT_TICKS = 5;
	/**
	 * A click this soon after a line comes up does nothing, and one this soon after it is all out doesn't acknowledge it yet
	 * (ms): stray and double clicks never skip a line unread.
	 */
	static final long START_GUARD_MS = 250L, READ_GUARD_MS = 500L;
	/** A subtitle's padding across and up, how far its backing fades out at each end, and its backing's darkness (GUI pixels, alpha). */
	static final int SUB_PAD_X = 6, SUB_PAD_Y = 3, SUB_SOFT = 10, SUB_ALPHA = 0x90;
	/** A subtitle's words and the prompt's colour. */
	static final int SUB_TEXT = 0xFFF0F0F0;

	private @Nullable Component text;
	private List<FormattedCharSequence> rows = List.of();
	private int letters;
	private float shown;
	private boolean acked = true;
	/** When the line came up and when it was all out (ms; 0 not yet). */
	private long setAt, outAt;
	/** Letters at its start that are out from the first (the speaker's name ahead of a subtitle), and the most rows shown at once (0: all). */
	private int lead, window;
	/** The letters in order (for the murmur, the pauses and the jolts). */
	private int[] chars = new int[0];
	private @Nullable Holder<SoundEvent> murmur;
	private int murmured, pause, jolt;
	/** A new line rising into place. */
	private final com.jaymoskingdoms.client.ui.ScreenMotion.Slide rise = new com.jaymoskingdoms.client.ui.ScreenMotion.Slide();

	/** A new line, wrapped to {@code wrap}: it types out from its first letter and waits for its click. */
	public void set(Component text, Font font, int wrap) {
		set(text, font, wrap, null, 0);
	}

	/**
	 * A new line as a subtitle: {@code lead} (the speaker's name, null none) out from the first ahead of its words on the same
	 * row, wrapped to {@code wrap}, at most {@code window} rows of it shown at once (0: all).
	 */
	public void set(Component text, Font font, int wrap, @Nullable Component lead, int window) {
		text = TalkMarks.parse(text);
		this.text = text;
		this.rows = font.split(lead == null ? text : Component.empty().append(lead).append(text), wrap);
		int n = 0;
		for (FormattedCharSequence row : this.rows) {
			n += count(row);
		}
		this.letters = n;
		this.lead = lead == null ? 0 : Math.min(n, lead.getString().codePointCount(0, lead.getString().length()));
		this.window = window;
		this.shown = this.lead;
		this.acked = false;
		this.setAt = net.minecraft.util.Util.getMillis();
		this.outAt = 0L;
		this.chars = new int[n];
		int[] at = {0};
		for (FormattedCharSequence row : this.rows) {
			row.accept((index, style, codePoint) -> {
				if (at[0] < this.chars.length) {
					this.chars[at[0]++] = codePoint;
				}
				return true;
			});
		}
		this.murmured = this.lead - MURMUR_EVERY;
		this.pause = 0;
		this.jolt = 0;
		this.rise.rise();
	}

	/**
	 * Whose voice the next lines are in: {@code who}'s own murmur (an MCA villager's, by the voice it already has), or none
	 * (null: the player's own lines, a sign, a narrator).
	 */
	public void voice(@Nullable Entity who) {
		Minecraft minecraft = Minecraft.getInstance();
		this.murmur = who instanceof LivingEntity living && who != minecraft.player
			? com.jaymoskingdoms.Voices.murmur(who.getUUID(), com.jaymoskingdoms.OtherWorldFolk.female(living)) : null;
	}

	/** No line. */
	public void clear() {
		this.text = null;
		this.chars = new int[0];
		this.rows = List.of();
		this.letters = 0;
		this.lead = 0;
		this.shown = 0.0F;
		this.acked = true;
	}

	/** A tick of typing. */
	public void tick() {
		if (this.jolt > 0) {
			this.jolt--;
		}
		if (this.text == null || this.shown >= this.letters) {
			return;
		}
		if (this.pause > 0) {
			this.pause--;
			return;
		}
		int from = (int) this.shown;
		this.shown = Math.min(this.letters, this.shown + CHARS_PER_TICK);
		int to = (int) this.shown;
		if (this.shown >= this.letters && this.outAt == 0L) {
			this.outAt = net.minecraft.util.Util.getMillis();
		}
		for (int i = from; i < to && i < this.chars.length; i++) {
			int c = this.chars[i];
			if (Character.isLetterOrDigit(c) && i - this.murmured >= MURMUR_EVERY) {
				this.murmured = i;
				speak();
			}
			if (c == '!') {
				this.jolt = JOLT_TICKS;
			}
			if (c == '.' && i >= 2 && this.chars[i - 1] == '.' && this.chars[i - 2] == '.' || c == '\u2026') {
				// a "...": the words wait a moment, typed as far as the dots
				this.shown = i + 1;
				this.pause = ELLIPSIS_PAUSE;
				return;
			}
		}
	}

	/** One syllable of the speaker's murmur, heard as from the screen, its pitch wandering a little. */
	private void speak() {
		if (this.murmur == null) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		float pitch = 1.0F + (minecraft.level == null ? 0.0F : (minecraft.level.getRandom().nextFloat() - 0.5F) * 2.0F * MURMUR_WANDER);
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(this.murmur.value(), pitch, MURMUR_VOLUME));
	}

	/**
	 * A click on the line: while it types, the rest of it comes out at once (as a subtitle, the rest of the rows in view);
	 * once it's out, it is acknowledged. Too soon after the line came up or came out it does nothing ({@link #START_GUARD_MS},
	 * {@link #READ_GUARD_MS}) but is still the line's. False when there is no line waiting for a click (the click is for
	 * something else).
	 */
	public boolean click() {
		if (this.text == null || this.acked) {
			return false;
		}
		long now = net.minecraft.util.Util.getMillis();
		if (now - this.setAt < START_GUARD_MS) {
			return true;
		}
		if (this.shown < this.letters) {
			this.shown = this.window > 0 && this.rows.size() > this.window ? viewEnd() : this.letters;
			this.pause = 0;
			if (this.shown >= this.letters) {
				this.outAt = now;
			}
		} else if (this.outAt == 0L || now - this.outAt >= READ_GUARD_MS) {
			this.acked = true;
		}
		return true;
	}

	/** All of it out and acknowledged at once, with no wait (Cut in: the rest of the speech is dropped). */
	public void skip() {
		if (this.text != null) {
			this.shown = this.letters;
			this.acked = true;
		}
	}

	/**
	 * Where a click while it types puts the words out to: the end of the rows in view, or, at a row's end with the next row
	 * still to come, the end of that next row.
	 */
	private int viewEnd() {
		int next = rowOf((int) this.shown);
		int last = rowOf(Math.max(0, (int) this.shown - 1));
		int first = Math.max(0, last - this.window + 1);
		int to = Math.max(next, first + this.window - 1);
		return Math.min(this.letters, upTo(Math.min(this.rows.size() - 1, to) + 1));
	}

	/** The row the letter at {@code letter} is on (the last row past the end). */
	private int rowOf(int letter) {
		int at = 0;
		for (int r = 0; r < this.rows.size(); r++) {
			at += count(this.rows.get(r));
			if (letter < at) {
				return r;
			}
		}
		return Math.max(0, this.rows.size() - 1);
	}

	/** How many letters the first {@code n} rows hold. */
	private int upTo(int n) {
		int at = 0;
		for (int r = 0; r < Math.min(n, this.rows.size()); r++) {
			at += count(this.rows.get(r));
		}
		return at;
	}

	/** The line, or null. */
	public @Nullable Component text() {
		return this.text;
	}

	/** Whether all of it is out. */
	public boolean out() {
		return this.text == null || this.shown >= this.letters;
	}

	/** Whether it has been clicked on once all out (no line counts as acknowledged). */
	public boolean acked() {
		return this.acked;
	}

	/** Whether a line is up that still wants a click (typing, or out and not yet acknowledged). */
	public boolean waiting() {
		return this.text != null && !this.acked;
	}

	/** How many letters show this frame. */
	public int shown(float partial) {
		return this.shown >= this.letters ? this.letters : this.pause > 0 ? (int) this.shown : Math.min(this.letters, (int) (this.shown + partial * CHARS_PER_TICK));
	}

	/** Whether the prompt shows: the line is all out and not yet acknowledged. */
	public boolean prompting() {
		return this.text != null && out() && !this.acked;
	}

	/** Its rows, as wrapped. */
	public List<FormattedCharSequence> rows() {
		return this.rows;
	}

	/** How many letters {@code row} has. */
	static int count(FormattedCharSequence row) {
		int[] n = { 0 };
		row.accept((index, style, codePoint) -> {
			n[0]++;
			return true;
		});
		return n[0];
	}

	/**
	 * The talk box, its foot at {@code y1} and its left at {@code x0}: {@code name} (if any) in {@code nameColor}, then
	 * {@code rows} as far as {@code shown} letters reach, then (with {@code prompt}) the click prompt on its own row.
	 */
	public static void draw(GuiGraphicsExtractor g, Font font, @Nullable Component name, int nameColor, List<FormattedCharSequence> rows,
		int shown, boolean prompt, int x0, int y1) {
		draw(g, font, name, nameColor, rows, shown, prompt, x0, y1, 1.0F);
	}

	/** The same, its words and name faded to {@code fade} (0 to 1) as a new line comes in. */
	public static void draw(GuiGraphicsExtractor g, Font font, @Nullable Component name, int nameColor, List<FormattedCharSequence> rows,
		int shown, boolean prompt, int x0, int y1, float fade) {
		draw(g, font, name, nameColor, rows, shown, prompt, x0, y1, fade, false);
	}

	/** How wide the box for {@code rows} under {@code name} is (the prompt's row kept in it). */
	static int boxWidth(Font font, @Nullable Component name, List<FormattedCharSequence> rows) {
		int textWidth = font.width(Component.translatable(PROMPT));
		for (FormattedCharSequence row : rows) {
			textWidth = Math.max(textWidth, font.width(row));
		}
		if (name != null) {
			textWidth = Math.max(textWidth, font.width(name));
		}
		return textWidth + PAD * 2;
	}

	/** How high the box for {@code rows} under {@code name} is. */
	static int boxHeight(Font font, @Nullable Component name, List<FormattedCharSequence> rows) {
		int rowHeight = font.lineHeight + 1;
		return PAD * 2 + rows.size() * rowHeight + (name != null ? rowHeight + 2 : 0) + rowHeight + 2;
	}

	/** The same, with the name and each row centred in the box when {@code centred} (the box at the top, Andy's pick l2). */
	public static void draw(GuiGraphicsExtractor g, Font font, @Nullable Component name, int nameColor, List<FormattedCharSequence> rows,
		int shown, boolean prompt, int x0, int y1, float fade, boolean centred) {
		int ink = com.jaymoskingdoms.client.ui.ScreenMotion.fade(TalkLook.TEXT, fade);
		int rowHeight = font.lineHeight + 1;
		Component hint = Component.translatable(PROMPT);
		// (the box is the same size typing or out, prompt or not: the prompt's row is kept for it)
		int textWidth = boxWidth(font, name, rows) - PAD * 2;
		int x1 = x0 + textWidth + PAD * 2;
		int high = boxHeight(font, name, rows);
		int y0 = y1 - high;
		TalkLook.box(g, x0, y0, x1, y1);
		int y = y0 + PAD;
		if (name != null) {
			int nx = centred ? x0 + PAD + (textWidth - font.width(name)) / 2 : x0 + PAD;
			TalkLook.text(g, font, name.getVisualOrderText(), nx, y, com.jaymoskingdoms.client.ui.ScreenMotion.fade(nameColor, fade));
			y += rowHeight + 2;
		}
		int left = shown;
		for (FormattedCharSequence row : rows) {
			if (left <= 0) {
				break;
			}
			// Measuring, shadow and ink may each visit the same sequence. Each pass gets the same prefix.
			int length = count(row);
			int visible = left;
			FormattedCharSequence part = visible >= length ? row : sink -> {
				int[] room = { visible };
				return row.accept((index, style, codePoint) -> room[0]-- > 0 && sink.accept(index, style, codePoint));
			};
			// (centred on the whole row's width, so the words don't slide while they type)
			int rx = centred ? x0 + PAD + (textWidth - font.width(row)) / 2 : x0 + PAD;
			if (TalkMarks.moves(row)) {
				drawMoving(g, font, part, rx, y, ink);
			} else {
				TalkLook.text(g, font, part, rx, y, ink);
			}
			left -= length;
			y += rowHeight;
		}
		if (prompt) {
			// a slow pulse, so it reads as waiting on you
			float beat = 0.75F + 0.25F * Mth.sin((float) (net.minecraft.util.Util.getMillis() % 2000L) / 2000.0F * Mth.TWO_PI);
			int grey = TalkLook.LIGHT ? 0x40 + (int) (0x60 * (1.0F - beat)) : (int) (0xA8 * beat);
			int colour = 0xFF000000 | grey << 16 | grey << 8 | grey;
			g.text(font, hint, x1 - PAD - font.width(hint), y1 - PAD - font.lineHeight + 1, colour, TalkLook.shadow());
		}
	}

	/** A row with letters marked to shake or sway, drawn a letter at a time, each where its mark puts it. */
	private static void drawMoving(GuiGraphicsExtractor g, Font font, FormattedCharSequence row, int x, int y, int ink) {
		long millis = net.minecraft.util.Util.getMillis();
		int[] at = {x, 0};
		row.accept((index, style, codePoint) -> {
			FormattedCharSequence one = FormattedCharSequence.codepoint(codePoint, style);
			int[] off = TalkMarks.offset(style.getInsertion(), at[1]++, millis);
			TalkLook.text(g, font, one, at[0] + off[0], y + off[1], ink);
			at[0] += font.width(one);
			return true;
		});
	}

	/**
	 * This line in a box hung from {@code y0}, centred on {@code cx}, its words centred (Andy's pick l2, 2026-12-17: the talk's
	 * box at the top in the middle, as in his clip).
	 */
	public void drawTop(GuiGraphicsExtractor g, Font font, @Nullable Component name, int nameColor, float partial, int cx, int y0) {
		if (this.text == null) {
			return;
		}
		int dx = this.jolt > 0 ? (this.jolt % 2 == 0 ? 2 : -2) : 0, dy = this.jolt > 0 ? (this.jolt % 2 == 0 ? -1 : 1) : 0;
		int x0 = cx - boxWidth(font, name, this.rows) / 2;
		int y1 = y0 + boxHeight(font, name, this.rows);
		draw(g, font, name, nameColor, this.rows, shown(partial), prompting(), x0 + dx, y1 + dy + this.rise.dy(), this.rise.done(), true);
	}

	/** {@link #draw} for this line. */
	public void draw(GuiGraphicsExtractor g, Font font, @Nullable Component name, int nameColor, float partial, int x0, int y1) {
		if (this.text == null) {
			return;
		}
		// (a shout jolts the box a moment)
		int dx = this.jolt > 0 ? (this.jolt % 2 == 0 ? 2 : -2) : 0, dy = this.jolt > 0 ? (this.jolt % 2 == 0 ? -1 : 1) : 0;
		// (a new line rises into place, its words fading in)
		draw(g, font, name, nameColor, this.rows, shown(partial), prompting(), x0 + dx, y1 + dy + this.rise.dy(), this.rise.done());
	}

	/**
	 * This line as a subtitle (Andy's picks t1 and t3, 2026-12-25): centred on {@code cx}, its foot at {@code y1}, at most
	 * {@link #window} rows at once (the rows typing now; the earlier ones roll off), on a soft dark backing with no frame,
	 * drawn {@code scale} times as big (the Talk size, {@link TalkSettings}). Once it's all out, "Click to continue" pulses
	 * in the bar under it, its middle at {@code hintY} (no prompt if that's under the foot). Returns the backing's top.
	 */
	public int drawSubtitle(GuiGraphicsExtractor g, Font font, float partial, int cx, int y1, float scale, int hintY) {
		if (this.text == null || this.rows.isEmpty()) {
			return y1;
		}
		int shownNow = shown(partial);
		int last = rowOf(Math.max(0, shownNow - 1));
		int first = this.window > 0 ? Math.max(0, last - this.window + 1) : 0;
		if (this.window > 0 && this.window < this.rows.size()) {
			// (as many rows as the window always, so the backing doesn't grow and shrink as the rows roll)
			last = Math.min(this.rows.size() - 1, first + this.window - 1);
		} else {
			last = this.rows.size() - 1;
		}
		int rowHeight = font.lineHeight + 1;
		int wide = 0;
		for (int r = first; r <= last; r++) {
			wide = Math.max(wide, font.width(this.rows.get(r)));
		}
		int w = wide + SUB_PAD_X * 2, h = (last - first + 1) * rowHeight + SUB_PAD_Y * 2 - 1;
		float fade = this.rise.done();
		int dx = this.jolt > 0 ? (this.jolt % 2 == 0 ? 2 : -2) : 0, dy = this.jolt > 0 ? (this.jolt % 2 == 0 ? -1 : 1) : 0;
		g.pose().pushMatrix();
		g.pose().translate(cx, y1 + this.rise.dy());
		g.pose().scale(scale, scale);
		int x0 = -w / 2, y0 = -h;
		// the backing: dark in the middle, fading out at each end
		int back = Math.round(SUB_ALPHA * fade);
		g.fill(x0, y0, x0 + w, 0, back << 24);
		for (int i = 0; i < SUB_SOFT; i += 2) {
			int a = Math.round(back * (1.0F - (i + 1) / (float) (SUB_SOFT + 1)));
			g.fill(x0 - i - 2, y0, x0 - i, 0, a << 24);
			g.fill(x0 + w + i, y0, x0 + w + i + 2, 0, a << 24);
		}
		int ink = com.jaymoskingdoms.client.ui.ScreenMotion.fade(SUB_TEXT, fade);
		int done = upTo(first);
		int y = y0 + SUB_PAD_Y;
		for (int r = first; r <= last; r++) {
			FormattedCharSequence row = this.rows.get(r);
			int length = count(row);
			int visible = Math.min(length, shownNow - done);
			done += length;
			if (visible > 0) {
				FormattedCharSequence part = visible >= length ? row : sink -> {
					int[] room = { visible };
					return row.accept((index, style, codePoint) -> room[0]-- > 0 && sink.accept(index, style, codePoint));
				};
				// (centred on the whole row's width, so the words don't slide while they type)
				int rx = -font.width(row) / 2 + dx;
				if (TalkMarks.moves(row)) {
					drawMoving(g, font, part, rx, y + dy, ink);
				} else {
					g.text(font, part, rx, y + dy, ink, true);
				}
			}
			y += rowHeight;
		}
		g.pose().popMatrix();
		if (prompting() && hintY > y1) {
			Component hint = Component.translatable(PROMPT);
			float beat = 0.75F + 0.25F * Mth.sin((float) (net.minecraft.util.Util.getMillis() % 2000L) / 2000.0F * Mth.TWO_PI);
			int grey = (int) (0xA8 * beat);
			int right = cx + Math.round(w * scale / 2.0F);
			g.text(font, hint, right - font.width(hint), hintY - font.lineHeight / 2, 0xFF000000 | grey << 16 | grey << 8 | grey, false);
		}
		return Math.round(y1 + this.rise.dy() - h * scale);
	}
}
