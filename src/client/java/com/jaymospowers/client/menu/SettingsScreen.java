package com.jaymospowers.client.menu;

import com.jaymospowers.client.PowerScreen;
import com.jaymospowers.client.UiStyle;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * The menu's Settings page (Andy, 2026-12-10: "add a settings tab to the H menu with all our configs"), opened by the gear
 * at the bar's far end: every setting a player keeps for themselves, from Powers ({@link SettingsCatalog}) and Kingdoms
 * ({@link MenuTabs#setting}, by reflection), in sections. A row is a switch that steps through its choices (a click the
 * next, a right click the one before) or a link to a page of its own settings. One that only shows from the next start
 * says so. The buttons and commands that set these elsewhere still work, as they change the same settings. Keys stay in
 * Controls: the button in the top right opens it.
 */
public class SettingsScreen extends Screen {
	/** The page's widest and tallest, and the value button's width (px). */
	static final int MAX_W = 340, MAX_H = 260, VALUE_W = 132;
	/** A row's height, a section heading's, and the wheel's step (px). */
	static final int ROW_H = 16, HEAD_H = 16, STEP = 16;
	/** The Controls button: its width and height (px). */
	static final int KEYS_W = 70, KEYS_H = 12;
	private int scroll;

	public SettingsScreen() {
		super(Component.translatable("menu.jaymospowers.tab.settings"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int pageW() {
		return Math.min(MAX_W, this.width - MenuTabs.SIDE - 8);
	}

	private int pageH() {
		return Math.min(MAX_H, this.height - MenuTabs.ROOM - 6);
	}

	private int left() {
		return MenuTabs.centreX(this.width, pageW());
	}

	private int top() {
		return Math.max(MenuTabs.ROOM, MenuTabs.ROOM + (this.height - MenuTabs.ROOM - pageH()) / 2);
	}

	int[] corner() {
		return new int[] {left(), top()};
	}

	private int listTop() {
		return top() + 26;
	}

	private int listHeight() {
		return pageH() - 26 - 6;
	}

	private int keysX() {
		return left() + pageW() - 8 - KEYS_W;
	}

	private int keysY() {
		return top() + 4;
	}

	private int valueX() {
		return left() + pageW() - 12 - VALUE_W;
	}

	/** One line of the list: a section's heading, or a setting. */
	private record Line(Component section, MenuTabs.@Nullable Setting setting) {
		int height() {
			return setting == null ? HEAD_H : ROW_H;
		}
	}

	private static List<Line> lines() {
		List<Line> out = new ArrayList<>();
		List<MenuTabs.Setting> settings = MenuTabs.settings();
		// sections in the order they first come, each one's rows together
		List<String> sections = new ArrayList<>();
		for (MenuTabs.Setting s : settings) {
			if (!sections.contains(s.section().getString())) {
				sections.add(s.section().getString());
			}
		}
		for (String section : sections) {
			boolean first = true;
			for (MenuTabs.Setting s : settings) {
				if (s.section().getString().equals(section)) {
					if (first) {
						out.add(new Line(s.section(), null));
						first = false;
					}
					out.add(new Line(s.section(), s));
				}
			}
		}
		return out;
	}

	private static int total(List<Line> lines) {
		int total = 0;
		for (Line l : lines) {
			total += l.height();
		}
		return total;
	}

	/** What {@code setting}'s button says: the choice picked, or the link's arrow. */
	private static Component value(MenuTabs.Setting setting) {
		if (setting.open() != null) {
			return Component.translatable("menu.jaymospowers.settings.open");
		}
		try {
			List<Component> choices = setting.choices().get();
			if (choices.isEmpty()) {
				return Component.empty();
			}
			return choices.get(Mth.clamp(setting.current().getAsInt(), 0, choices.size() - 1));
		} catch (RuntimeException | LinkageError e) {
			return Component.literal("?");
		}
	}

	private static Component name(MenuTabs.Setting setting) {
		if (!setting.nextStart()) {
			return setting.label();
		}
		return Component.empty().append(setting.label()).append(" ")
			.append(Component.translatable("menu.jaymospowers.settings.next_start").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
	}

	/** Steps {@code setting} to its next choice ({@code by} 1) or the one before (-1), or opens its page. */
	private void press(MenuTabs.Setting setting, int by) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
		try {
			if (setting.open() != null) {
				setting.open().run();
				return;
			}
			int count = setting.choices().get().size();
			if (count > 0) {
				setting.pick().accept(Math.floorMod(setting.current().getAsInt() + by, count));
			}
		} catch (RuntimeException | LinkageError e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("A setting couldn't be changed", e);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int mx = (int)event.x(), my = (int)event.y();
		boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT, right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
		if (left && UiStyle.over(mx, my, keysX(), keysY(), KEYS_W, KEYS_H)) {
			Minecraft minecraft = Minecraft.getInstance();
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
			minecraft.gui.setScreen(new KeyBindsScreen(this, minecraft.options));
			return true;
		}
		if ((left || right) && my >= listTop() && my < listTop() + listHeight()) {
			int y = listTop() - this.scroll;
			for (Line l : lines()) {
				// only the setting's own button changes it, so a stray click on its row (as on Low-end, 2026-12-11) does nothing
				if (l.setting() != null && UiStyle.over(mx, my, valueX(), y + 1, VALUE_W, ROW_H - 3)) {
					press(l.setting(), right ? -1 : 1);
					return true;
				}
				y += l.height();
			}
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
		int x = left(), y = top(), w = pageW(), h = pageH();
		UiStyle.window(graphics, x, y, w, h);
		UiStyle.line(graphics, this.font, Component.translatable("menu.jaymospowers.settings.title"), x + 8, y + 8, w - 24 - KEYS_W, PowerScreen.COLOR_GOLD);
		boolean overKeys = UiStyle.over(mouseX, mouseY, keysX(), keysY(), KEYS_W, KEYS_H);
		UiStyle.button(graphics, this.font, keysX(), keysY(), KEYS_W, KEYS_H, Component.translatable("menu.jaymospowers.settings.keys"), UiStyle.ACCENT,
			overKeys, true);
		UiStyle.rule(graphics, x + 6, x + w - 6, y + 20);
		UiStyle.recess(graphics, x + 6, listTop() - 2, w - 12, listHeight() + 4);
		List<Line> lines = lines();
		int total = total(lines);
		this.scroll = Mth.clamp(this.scroll, 0, Math.max(0, total - listHeight()));
		MenuTabs.Setting hovered = null;
		graphics.enableScissor(x + 7, listTop() - 1, x + w - 7, listTop() + listHeight() + 1);
		int ry = listTop() - this.scroll, index = 0;
		boolean inList = mouseY >= listTop() && mouseY < listTop() + listHeight();
		for (Line l : lines) {
			if (ry + l.height() > listTop() && ry < listTop() + listHeight()) {
				if (l.setting() == null) {
					graphics.text(this.font, Component.literal(l.section().getString().toUpperCase(java.util.Locale.ROOT)), x + 12, ry + 5,
						PowerScreen.COLOR_GOLD, false);
				} else {
					boolean hover = inList && UiStyle.over(mouseX, mouseY, x + 8, ry, w - 18, ROW_H);
					UiStyle.row(graphics, x + 8, ry, x + w - 10, ry + ROW_H - 1, index++, hover);
					UiStyle.line(graphics, this.font, name(l.setting()), x + 12, ry + 4, valueX() - x - 18, PowerScreen.COLOR_TEXT);
					UiStyle.button(graphics, this.font, valueX(), ry + 1, VALUE_W, ROW_H - 3, value(l.setting()), UiStyle.ACCENT, hover, true);
					if (hover) {
						hovered = l.setting();
					}
				}
			}
			ry += l.height();
		}
		graphics.disableScissor();
		UiStyle.scrollbar(graphics, x + w - 9, listTop(), listHeight(), listHeight(), total, this.scroll);
		super.extractRenderState(graphics, mouseX, mouseY, a);
		if (overKeys) {
			UiStyle.hover(graphics, this.font, Component.translatable("menu.jaymospowers.settings.keys"),
				Component.translatable("menu.jaymospowers.settings.keys.tip"), mouseX, mouseY);
		} else if (hovered != null) {
			List<Component> detail = new ArrayList<>();
			if (!hovered.tip().getString().isEmpty()) {
				detail.add(hovered.tip());
			}
			if (hovered.open() == null) {
				detail.add(Component.translatable("menu.jaymospowers.settings.how").withStyle(ChatFormatting.GRAY));
			}
			UiStyle.hover(graphics, this.font, hovered.label(), detail, mouseX, mouseY);
		}
	}
}
