package com.jaymospowers.client.guide;

import com.jaymospowers.api.Power;
import com.jaymospowers.client.UiStyle;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The power guide (Andy's picks, 2026-12-12): your power's abilities in a list on the left, the one picked on a page of the
 * journal's paper on the right, with a picture of it in use ({@link GuidePictures}, a camera button on it), its name and a
 * paragraph in the journal's hand, and its exact controls small under it; keys, action words and marked phrases are red
 * ({@link GuideText}). Buttons over the page read it for each fate. A locked ability shows its key and "Locked" alone. The
 * first time you read an ability you've opened, it's written in letter by letter ({@link GuideWritten}); a click finishes it.
 * <p>
 * The same panel is the H screen's Abilities tab and, with Kingdoms, a page of the traveller's journal ({@link GuideBridge}).
 */
public final class GuidePanel {
	static final int ROW = 18, CHIPS = 14, GAP = 6, PAD = 7, HAND_LINE = 11, TITLE_LINE = 15;
	static final float TITLE_SCALE = 1.4F, SMALL = 0.75F;
	/** How long each letter takes to write in (ms), and how often the entries are read again (ms). */
	static final long MS_PER_LETTER = 14, REFRESH_MS = 500;
	/** The list's red for keys on the dark rows, the paper's shade under a missing picture, and a photo's white edge. */
	static final int KEY_RED = 0xFFFF6A5E, PAPER_SHADE = 0xFFC9B88E, PHOTO_EDGE = 0xFFF2EAD6;

	private final Supplier<@Nullable Screen> host;
	private @Nullable Power power;
	private @Nullable Player owner;
	private GuideBook.View view = GuideBook.View.MORTAL;
	private List<GuideBook.Entry> entries = List.of();
	private long readAt;
	private int picked, listScroll, textScroll;
	/** The page being written in, and when its writing began (ms). */
	private String writing = "";
	private long writingFrom;
	/** The last page drawn: its text, wrapped, and what it was wrapped for. */
	private List<FormattedCharSequence> titleLines = List.of(), paragraphLines = List.of(), controlLines = List.of();
	private @Nullable GuideBook.Entry wrappedFor;
	private int wrappedWidth = -1;
	/** Where the last frame drew things, for clicks. */
	private int listX, listY, listW, listH, pageX, pageY, pageW, pageH, chipsY, photoX, photoY, photoW, photoH, textTop, textH;

	/** {@code host}: the screen to come back to after a picture is taken. */
	public GuidePanel(Supplier<@Nullable Screen> host) {
		this.host = host;
	}

	/** Shows {@code power}; {@code owner} is its player when it's your own (its mastery and fate), else null. */
	public void show(@Nullable Power power, @Nullable Player owner) {
		if (power != this.power || owner != this.owner) {
			this.power = power;
			this.owner = owner;
			this.view = GuideBook.View.of(owner);
			this.picked = 0;
			this.listScroll = 0;
			this.textScroll = 0;
			this.readAt = 0;
		}
	}

	/** The entry picked, if any. */
	public @Nullable GuideBook.Entry picked() {
		entries();
		return this.picked >= 0 && this.picked < this.entries.size() ? this.entries.get(this.picked) : null;
	}

	private List<GuideBook.Entry> entries() {
		long now = System.currentTimeMillis();
		if (this.power != null && now - this.readAt > REFRESH_MS) {
			this.readAt = now;
			this.entries = GuideBook.entries(this.power, this.owner, this.view);
			this.picked = Mth.clamp(this.picked, 0, Math.max(0, this.entries.size() - 1));
		}
		return this.power == null ? List.of() : this.entries;
	}

	private void reread() {
		this.readAt = 0;
		this.wrappedFor = null;
		this.textScroll = 0;
	}

	// ---------------------------------------------------------------- drawing

	public void draw(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int mouseX, int mouseY) {
		Font font = Minecraft.getInstance().font;
		List<GuideBook.Entry> list = entries();
		if (this.power == null) {
			UiStyle.line(graphics, font, Component.translatable("screen.jaymospowers.guide.none"), x + 4, y + 4, w - 8, UiStyle.DIM);
			return;
		}
		this.listW = Mth.clamp(w * 34 / 100, 96, 160);
		this.listX = x;
		this.listY = y;
		this.listH = h;
		this.pageX = x + this.listW + GAP;
		this.pageW = w - this.listW - GAP;
		this.chipsY = y;
		this.pageY = y + CHIPS + 3;
		this.pageH = h - CHIPS - 3;
		list(graphics, font, list, mouseX, mouseY);
		chips(graphics, font, mouseX, mouseY);
		GuideBook.Entry entry = picked();
		page(graphics, font, entry, mouseX, mouseY);
	}

	private int rows() {
		return Math.max(1, (this.listH - 2) / ROW);
	}

	private void list(GuiGraphicsExtractor graphics, Font font, List<GuideBook.Entry> list, int mouseX, int mouseY) {
		UiStyle.well(graphics, this.listX, this.listY, this.listW, this.listH);
		this.listScroll = Mth.clamp(this.listScroll, 0, Math.max(0, list.size() - rows()));
		for (int r = 0; r < rows() && r + this.listScroll < list.size(); r++) {
			int i = r + this.listScroll;
			GuideBook.Entry e = list.get(i);
			int ry = this.listY + 1 + r * ROW;
			boolean hover = UiStyle.over(mouseX, mouseY, this.listX + 1, ry, this.listW - 2, ROW - 1);
			graphics.fill(this.listX + 1, ry, this.listX + this.listW - 3, ry + ROW - 1,
				i == this.picked ? UiStyle.ROW_PICKED : hover ? UiStyle.ROW_HOVER : i % 2 == 0 ? UiStyle.ROW : UiStyle.ROW_ALT);
			if (i == this.picked) {
				graphics.fill(this.listX + 1, ry, this.listX + 3, ry + ROW - 1, UiStyle.GOLD);
			}
			int keyW = Math.min(34, font.width(e.key()) + 6);
			UiStyle.lineCentred(graphics, font, e.key(), this.listX + 6 + keyW / 2, ry + 5, keyW, e.locked() ? UiStyle.DIM : KEY_RED);
			int nameX = this.listX + 8 + keyW, nameW = this.listX + this.listW - 12 - nameX;
			UiStyle.line(graphics, font, e.title(), nameX, ry + 5, nameW, e.locked() ? UiStyle.DIM : 0xFF000000 | e.color());
			if (!e.locked() && !GuideWritten.has(e.written())) {
				// not read yet: a gold dot
				graphics.fill(this.listX + this.listW - 9, ry + 7, this.listX + this.listW - 6, ry + 10, UiStyle.GOLD);
			}
		}
		UiStyle.scrollbar(graphics, this.listX + this.listW - 3, this.listY + 1, rows() * ROW, rows(), list.size(), this.listScroll);
	}

	private int chipW() {
		return Math.max(30, (this.pageW - 3 * 3) / 4);
	}

	private int chipX(int i) {
		return this.pageX + i * (chipW() + 3);
	}

	/** The fate buttons over the page: read the power as a mortal, ascended, corrupted, or both. */
	private void chips(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
		GuideBook.View own = this.owner == null ? null : GuideBook.View.of(this.owner);
		for (GuideBook.View v : GuideBook.View.values()) {
			int i = v.ordinal(), cx = chipX(i), cw = chipW();
			boolean on = v == this.view, hover = UiStyle.over(mouseX, mouseY, cx, this.chipsY, cw, CHIPS);
			graphics.fill(cx, this.chipsY, cx + cw, this.chipsY + CHIPS, on ? UiStyle.ROW_PICKED : hover ? UiStyle.ROW_HOVER : UiStyle.CHIP);
			graphics.fill(cx, this.chipsY + CHIPS - 1, cx + cw, this.chipsY + CHIPS, on ? UiStyle.GOLD : UiStyle.ROW);
			UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.guide.fate." + v.id()), cx + cw / 2, this.chipsY + 3, cw - 6,
				on ? UiStyle.GOLD : hover ? UiStyle.TEXT : UiStyle.DIM);
			if (v == own) {
				// your own fate: a dot in its corner
				graphics.fill(cx + 2, this.chipsY + 2, cx + 4, this.chipsY + 4, UiStyle.GOLD);
			}
			if (hover) {
				UiStyle.tip(graphics, font, Component.translatable(v == own ? "screen.jaymospowers.guide.fate.yours" : "screen.jaymospowers.guide.fate.tip",
					Component.translatable("screen.jaymospowers.guide.fate." + v.id())), mouseX, mouseY);
			}
		}
	}

	private void page(GuiGraphicsExtractor graphics, Font font, @Nullable GuideBook.Entry entry, int mouseX, int mouseY) {
		int x = this.pageX, y = this.pageY, w = this.pageW, h = this.pageH;
		// the journal's paper, with a shadow under it
		graphics.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x60000000);
		graphics.fill(x, y, x + w, y + h, UiStyle.PAPER_EDGE);
		graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, UiStyle.PAPER);
		if (entry == null) {
			return;
		}
		int inner = w - 2 * PAD;
		if (entry.locked()) {
			this.photoW = 0;
			drawScaled(graphics, font, GuideBook.handed(Component.literal("[").append(entry.key()).append("] ").append(
				Component.translatable("screen.jaymospowers.locked_name")), GuideBook.INK), x + PAD, y + PAD, TITLE_SCALE);
			List<FormattedCharSequence> why = font.split(Component.translatable("screen.jaymospowers.guide.locked").withStyle(GuideText.hand(GuideBook.FAINT)), inner);
			for (int i = 0; i < why.size(); i++) {
				graphics.text(font, why.get(i), x + PAD, y + PAD + TITLE_LINE + 4 + i * HAND_LINE, GuideBook.FAINT, false);
			}
			return;
		}
		// the picture, 16:9, as wide as the page allows but no more than about half its height
		this.photoH = Math.min(inner * 9 / 16, Math.max(36, (h - 2 * PAD) * 45 / 100));
		this.photoW = this.photoH * 16 / 9;
		this.photoX = x + (w - this.photoW) / 2;
		this.photoY = y + PAD;
		photo(graphics, font, entry, mouseX, mouseY);
		// the words under it, scrolling
		this.textTop = this.photoY + this.photoH + 6;
		this.textH = y + h - PAD - this.textTop;
		wrap(font, entry, inner - 4);
		boolean writtenIn = GuideWritten.has(entry.written());
		long letters = Long.MAX_VALUE;
		if (!writtenIn) {
			if (!entry.written().equals(this.writing)) {
				this.writing = entry.written();
				this.writingFrom = System.currentTimeMillis();
				Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
			}
			letters = (System.currentTimeMillis() - this.writingFrom) / MS_PER_LETTER;
			if (letters >= count(this.titleLines) + count(this.paragraphLines)) {
				GuideWritten.mark(entry.written());
				letters = Long.MAX_VALUE;
			}
		}
		int contentH = contentHeight();
		if (letters != Long.MAX_VALUE) {
			// keep the line being written in sight
			int lineAt = writtenLine(letters);
			this.textScroll = Math.max(0, lineAt + HAND_LINE - this.textH);
		}
		this.textScroll = Mth.clamp(this.textScroll, 0, Math.max(0, contentH - this.textH));
		graphics.enableScissor(x + 1, this.textTop, x + w - 1, this.textTop + this.textH);
		int ty = this.textTop - this.textScroll;
		long left = letters;
		for (FormattedCharSequence line : this.titleLines) {
			left = drawLine(graphics, font, line, x + PAD, ty, TITLE_SCALE, left);
			ty += TITLE_LINE;
		}
		ty += 3;
		for (FormattedCharSequence line : this.paragraphLines) {
			left = drawLine(graphics, font, line, x + PAD, ty, 1.0F, left);
			ty += HAND_LINE;
		}
		if (letters == Long.MAX_VALUE && !this.controlLines.isEmpty()) {
			ty += 4;
			graphics.fill(x + PAD, ty - 2, x + PAD + Math.min(inner, 60), ty - 1, UiStyle.PAPER_EDGE);
			for (FormattedCharSequence line : this.controlLines) {
				drawLine(graphics, font, line, x + PAD, ty, SMALL, Long.MAX_VALUE);
				ty += 7;
			}
		}
		graphics.disableScissor();
		UiStyle.scrollbar(graphics, x + w - 4, this.textTop, this.textH, this.textH, contentH, this.textScroll);
	}

	private void photo(GuiGraphicsExtractor graphics, Font font, GuideBook.Entry entry, int mouseX, int mouseY) {
		int px = this.photoX, py = this.photoY, pw = this.photoW, ph = this.photoH;
		Identifier picture = GuidePictures.picture(this.power.id().getPath(), entry);
		// a photo pasted on the page: a white edge, a soft shadow
		graphics.fill(px - 1, py + 1, px + pw + 3, py + ph + 3, 0x50000000);
		graphics.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, picture != null ? PHOTO_EDGE : UiStyle.PAPER_EDGE);
		if (picture != null) {
			graphics.blit(RenderPipelines.GUI_TEXTURED, picture, px, py, 0.0F, 0.0F, pw, ph, GuidePictures.W, GuidePictures.H, GuidePictures.W, GuidePictures.H);
		} else {
			graphics.fill(px, py, px + pw, py + ph, PAPER_SHADE);
			Component none = Component.translatable("screen.jaymospowers.guide.no_picture").withStyle(GuideText.hand(GuideBook.FAINT));
			graphics.centeredText(font, none, px + pw / 2, py + ph / 2 - 4, GuideBook.FAINT);
		}
		// the camera, in the picture's corner
		int cx = px + pw - 16, cy = py + ph - 13;
		boolean hover = UiStyle.over(mouseX, mouseY, cx, cy, 14, 11);
		graphics.fill(cx, cy, cx + 14, cy + 11, hover ? 0xE0303034 : 0xB0101014);
		graphics.fill(cx + 3, cy + 3, cx + 11, cy + 9, hover ? UiStyle.GOLD : 0xFFD8D8DC);
		graphics.fill(cx + 4, cy + 2, cx + 7, cy + 3, hover ? UiStyle.GOLD : 0xFFD8D8DC);
		graphics.fill(cx + 6, cy + 5, cx + 8, cy + 7, 0xFF101014);
		if (hover) {
			UiStyle.tip(graphics, font, Component.translatable("screen.jaymospowers.guide.camera", GuidePictures.COUNT_TICKS / 20), mouseX, mouseY);
		}
	}

	private boolean overCamera(int mouseX, int mouseY) {
		return this.photoW > 0 && UiStyle.over(mouseX, mouseY, this.photoX + this.photoW - 16, this.photoY + this.photoH - 13, 14, 11);
	}

	private void wrap(Font font, GuideBook.Entry entry, int width) {
		if (entry == this.wrappedFor && width == this.wrappedWidth) {
			return;
		}
		this.wrappedFor = entry;
		this.wrappedWidth = width;
		Component title = GuideBook.handed(entry.title(), GuideBook.INK).append(Component.literal("  ").append(Component.literal("[")
			.append(entry.key()).append("]")).withStyle(GuideText.hand(GuideBook.RED)));
		this.titleLines = font.split(title, Math.round(width / TITLE_SCALE));
		this.paragraphLines = entry.paragraph() == null ? List.of() : font.split(entry.paragraph(), width);
		this.controlLines = entry.controls() == null ? List.of() : font.split(entry.controls(), Math.round(width / SMALL));
	}

	private int contentHeight() {
		int hgt = this.titleLines.size() * TITLE_LINE + 3 + this.paragraphLines.size() * HAND_LINE;
		return this.controlLines.isEmpty() ? hgt : hgt + 4 + this.controlLines.size() * 7;
	}

	/** Where (from the text's top) the line holding letter {@code letters} is. */
	private int writtenLine(long letters) {
		int y = 0;
		for (FormattedCharSequence line : this.titleLines) {
			letters -= count(List.of(line));
			if (letters <= 0) {
				return y;
			}
			y += TITLE_LINE;
		}
		y += 3;
		for (FormattedCharSequence line : this.paragraphLines) {
			letters -= count(List.of(line));
			if (letters <= 0) {
				return y;
			}
			y += HAND_LINE;
		}
		return y;
	}

	/** Draws up to {@code letters} letters of {@code line}; returns how many letters are left. */
	private static long drawLine(GuiGraphicsExtractor graphics, Font font, FormattedCharSequence line, int x, int y, float scale, long letters) {
		if (letters <= 0) {
			return 0;
		}
		int n = count(List.of(line));
		FormattedCharSequence shown = letters >= n ? line : cut(line, (int)letters);
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale, scale);
		graphics.text(font, shown, 0, 0, GuideBook.INK, false);
		graphics.pose().popMatrix();
		return letters == Long.MAX_VALUE ? letters : letters - n;
	}

	private static void drawScaled(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, float scale) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale, scale);
		graphics.text(font, text, 0, 0, GuideBook.INK, false);
		graphics.pose().popMatrix();
	}

	/** How many letters the lines hold. */
	private static int count(List<FormattedCharSequence> lines) {
		int[] n = {0};
		for (FormattedCharSequence line : lines) {
			line.accept((index, style, codePoint) -> {
				n[0]++;
				return true;
			});
		}
		return n[0];
	}

	/** The first {@code letters} letters of {@code line}. */
	private static FormattedCharSequence cut(FormattedCharSequence line, int letters) {
		return sink -> {
			int[] left = {letters};
			return line.accept((index, style, codePoint) -> left[0]-- > 0 && sink.accept(index, style, codePoint));
		};
	}

	// ---------------------------------------------------------------- input

	/** A click at ({@code mouseX}, {@code mouseY}); true if the guide took it. */
	public boolean click(int mouseX, int mouseY) {
		if (this.power == null) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		for (GuideBook.View v : GuideBook.View.values()) {
			if (UiStyle.over(mouseX, mouseY, chipX(v.ordinal()), this.chipsY, chipW(), CHIPS)) {
				if (v != this.view) {
					this.view = v;
					reread();
					sound(minecraft);
				}
				return true;
			}
		}
		List<GuideBook.Entry> list = entries();
		for (int r = 0; r < rows() && r + this.listScroll < list.size(); r++) {
			if (UiStyle.over(mouseX, mouseY, this.listX + 1, this.listY + 1 + r * ROW, this.listW - 2, ROW - 1)) {
				if (this.picked != r + this.listScroll) {
					this.picked = r + this.listScroll;
					this.textScroll = 0;
					sound(minecraft);
				}
				return true;
			}
		}
		GuideBook.Entry entry = picked();
		if (entry != null && !entry.locked() && overCamera(mouseX, mouseY)) {
			sound(minecraft);
			GuidePictures.shoot(this.power.id().getPath(), entry, this.host.get());
			return true;
		}
		if (entry != null && UiStyle.over(mouseX, mouseY, this.pageX, this.pageY, this.pageW, this.pageH)) {
			// a click on a page being written in finishes it
			GuideWritten.mark(entry.written());
			return true;
		}
		return false;
	}

	/** The wheel at ({@code mouseX}, {@code mouseY}): the list or the page's words. */
	public boolean scroll(int mouseX, int mouseY, double amount) {
		int step = (int)Math.signum(amount);
		if (mouseX < this.pageX) {
			this.listScroll = Mth.clamp(this.listScroll - step, 0, Math.max(0, entries().size() - rows()));
		} else {
			this.textScroll = Math.max(0, this.textScroll - step * HAND_LINE);
		}
		return true;
	}

	private static void sound(Minecraft minecraft) {
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}
}
