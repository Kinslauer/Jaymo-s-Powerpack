package com.jaymospowers.client.menu;

import com.mojang.blaze3d.platform.InputConstants;
import com.jaymospowers.client.PowerScreen;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.hud.LessonBox;
import com.jaymospowers.client.hud.TipCard;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * The menu's Notices page ({@link MenuTabs}): the last notices ({@link NoticeLog}), newest first, each with the time it
 * came, wrapped in full and scrolled with the wheel. A button in its top right turns tip cards on and off ({@link TipCard#enabled}).
 */
public class NoticesScreen extends Screen {
	/** The lessons over the list ({@link LessonBox}), three to a row: each button's size, and the room all their rows take. */
	static final int LESSON_W = 93, LESSON_H = 12, LESSONS_H = (LessonBox.Lesson.values().length + 2) / 3 * (LESSON_H + 3) + 2;
	/** The page: three rows of lessons and the list just fit under the menu's bar on a screen 240 high, the smallest there is. */
	static final int W = 300, H = 164 + LESSONS_H;
	/** The time column's width, a row's padding and the wheel's step (px). */
	static final int TIME_W = 28, PAD = 3, STEP = 12;
	/** The tips button: its width and height (px). */
	static final int TIPS_W = 64, TIPS_H = 12;
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
	private int scroll;

	public NoticesScreen() {
		super(Component.translatable("menu.jaymospowers.tab.notices"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int left() {
		return MenuTabs.centreX(this.width, W);
	}

	private int top() {
		return Math.max(MenuTabs.ROOM, (this.height - H) / 2);
	}

	int[] corner() {
		return new int[] {left(), top()};
	}

	/** The room the list has: its top and its height. */
	private int listTop() {
		return top() + 26 + LESSONS_H;
	}

	private int listHeight() {
		return H - 26 - LESSONS_H - 8;
	}

	private int textW() {
		return W - 16 - TIME_W - 8;
	}

	private int rowHeight(int lines) {
		return lines * UiStyle.LINE + 2 * PAD;
	}

	private int tipsX() {
		return left() + W - 8 - TIPS_W;
	}

	private int tipsY() {
		return top() + 4;
	}

	private int[] lessonAt(int i) {
		return new int[] {left() + 7 + i % 3 * (LESSON_W + 4), top() + 24 + i / 3 * (LESSON_H + 3)};
	}

	/** The lesson under the mouse, or null. */
	private LessonBox.@Nullable Lesson lessonOver(int mouseX, int mouseY) {
		for (LessonBox.Lesson lesson : LessonBox.Lesson.values()) {
			int[] at = lessonAt(lesson.ordinal());
			if (UiStyle.over(mouseX, mouseY, at[0], at[1], LESSON_W, LESSON_H)) {
				return lesson;
			}
		}
		return null;
	}

	/** The lessons, each with how far you are; pointing at one lists its steps, a click brings it (back) up. */
	private void lessons(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		var player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		LessonBox.Lesson over = lessonOver(mouseX, mouseY);
		for (LessonBox.Lesson lesson : LessonBox.Lesson.values()) {
			int[] at = lessonAt(lesson.ordinal());
			UiStyle.button(graphics, this.font, at[0], at[1], LESSON_W, LESSON_H,
				LessonBox.done(player, lesson) ? Component.literal("\u2714 ").append(lesson.title()) : lesson.title(), UiStyle.ACCENT, lesson == over, true);
		}
		if (over != null) {
			int[] n = LessonBox.counts(player, over);
			net.minecraft.network.chat.MutableComponent steps = Component.empty();
			for (int i = 0; i < n.length; i++) {
				steps.append(n[i] >= over.steps.get(i).need() ? "\u2714 " : "\u25A1 ").append(LessonBox.words(over, over.steps.get(i))).append("\n");
			}
			UiStyle.hover(graphics, this.font, over.title(), steps.append(Component.translatable("lesson.jaymospowers.again")), mouseX, mouseY);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		LessonBox.Lesson lesson = event.button() == InputConstants.MOUSE_BUTTON_LEFT ? lessonOver((int)event.x(), (int)event.y()) : null;
		if (lesson != null && Minecraft.getInstance().player != null) {
			LessonBox.again(Minecraft.getInstance().player, lesson);
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
			onClose();
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && UiStyle.over((int)event.x(), (int)event.y(), tipsX(), tipsY(), TIPS_W, TIPS_H)) {
			TipCard.setEnabled(!TipCard.enabled());
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		this.scroll -= (int)Math.signum(scrollY) * STEP;
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left(), y = top();
		UiStyle.window(graphics, x, y, W, H);
		UiStyle.line(graphics, this.font, Component.translatable("menu.jaymospowers.notices.title"), x + 8, y + 8, W - 24 - TIPS_W, PowerScreen.COLOR_GOLD);
		UiStyle.button(graphics, this.font, tipsX(), tipsY(), TIPS_W, TIPS_H,
			Component.translatable(TipCard.enabled() ? "menu.jaymospowers.notices.tips_on" : "menu.jaymospowers.notices.tips_off"), UiStyle.ACCENT,
			UiStyle.over(mouseX, mouseY, tipsX(), tipsY(), TIPS_W, TIPS_H), true);
		if (UiStyle.over(mouseX, mouseY, tipsX(), tipsY(), TIPS_W, TIPS_H)) {
			UiStyle.hover(graphics, this.font, Component.translatable(TipCard.enabled() ? "menu.jaymospowers.notices.tips_on" : "menu.jaymospowers.notices.tips_off"),
				Component.translatable("menu.jaymospowers.notices.tips.tip"), mouseX, mouseY);
		}
		UiStyle.rule(graphics, x + 6, x + W - 6, y + 20);
		UiStyle.recess(graphics, x + 6, listTop() - 2, W - 12, listHeight() + 4);
		List<NoticeLog.Notice> notices = NoticeLog.all();
		if (notices.isEmpty()) {
			UiStyle.wrapped(graphics, this.font, Component.translatable("menu.jaymospowers.notices.none"), x + 12, listTop() + 4, W - 24, 6, UiStyle.LINE,
				PowerScreen.COLOR_DIM, false);
		}
		int total = 0;
		for (NoticeLog.Notice n : notices) {
			total += rowHeight(this.font.split(n.text(), textW()).size());
		}
		this.scroll = Mth.clamp(this.scroll, 0, Math.max(0, total - listHeight()));
		graphics.enableScissor(x + 7, listTop() - 1, x + W - 7, listTop() + listHeight() + 1);
		int ry = listTop() - this.scroll, index = 0;
		for (NoticeLog.Notice n : notices) {
			List<FormattedCharSequence> lines = this.font.split(n.text(), textW());
			int h = rowHeight(lines.size());
			if (ry + h > listTop() && ry < listTop() + listHeight()) {
				UiStyle.row(graphics, x + 8, ry, x + W - 10, ry + h - 1, index, false);
				graphics.text(this.font, CLOCK.format(Instant.ofEpochMilli(n.at())), x + 12, ry + PAD, PowerScreen.COLOR_DIM);
				for (int i = 0; i < lines.size(); i++) {
					graphics.text(this.font, lines.get(i), x + 12 + TIME_W + 4, ry + PAD + i * UiStyle.LINE, PowerScreen.COLOR_TEXT);
				}
			}
			ry += h;
			index++;
		}
		graphics.disableScissor();
		UiStyle.scrollbar(graphics, x + W - 9, listTop(), listHeight(), listHeight(), total, this.scroll);
		lessons(graphics, mouseX, mouseY);
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}
}
