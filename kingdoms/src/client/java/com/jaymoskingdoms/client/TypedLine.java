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

	private @Nullable Component text;
	private List<FormattedCharSequence> rows = List.of();
	private int letters;
	private float shown;
	private boolean acked = true;
	/** The letters in order (for the murmur, the pauses and the jolts). */
	private int[] chars = new int[0];
	private @Nullable Holder<SoundEvent> murmur;
	private int murmured, pause, jolt;
	/** A new line rising into place. */
	private final com.jaymoskingdoms.client.ui.ScreenMotion.Slide rise = new com.jaymoskingdoms.client.ui.ScreenMotion.Slide();

	/** A new line, wrapped to {@code wrap}: it types out from its first letter and waits for its click. */
	public void set(Component text, Font font, int wrap) {
		text = TalkMarks.parse(text);
		this.text = text;
		this.rows = font.split(text, wrap);
		int n = 0;
		for (FormattedCharSequence row : this.rows) {
			n += count(row);
		}
		this.letters = n;
		this.shown = 0.0F;
		this.acked = false;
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
		this.murmured = -MURMUR_EVERY;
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
	 * A click on the line: while it types, the rest of it comes out at once; once it's out, it is acknowledged. False when
	 * there is no line waiting for a click (the click is for something else).
	 */
	public boolean click() {
		if (this.text == null || this.acked) {
			return false;
		}
		if (this.shown < this.letters) {
			this.shown = this.letters;
		} else {
			this.acked = true;
		}
		return true;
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
}
