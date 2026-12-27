package com.jaymospowers.client.level;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.menu.MenuTabs;
import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.RetroSounds;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The leveling window (Andy's picks, 2026-12-26: "one window with a tab for each", "a small hub map, with your character
 * beside it"): along the top a tab for your power, your class and your second class ({@link LevelPages}); on the left the
 * picked one's map, with how far along you are under it; on the right you as you stand, the picked move's details, and a
 * button (the costume designer for a power, the class page for a class). It is the H menu's Leveling page, and the inventory's tab
 * and the class key open it too.
 */
public class LevelScreen extends Screen {
	private static final int MIN_W = 240, MAX_W = 600, MIN_H = 176, MAX_H = 330;
	private static final int TAB_H = 18, FOOT_H = 26, PAD = 6;
	/** The tab last open. */
	private static String last = LevelPages.POWER;
	/** The number of abilities known when a waiting choice was last seen here: H opens this page once for each ({@link #landing}). */
	private static int seen = -1;

	private @Nullable Button button;

	public LevelScreen() {
		super(Component.translatable("menu.jaymospowers.tab.leveling"));
		// (the tab last open, unless it's about something you don't have)
		LevelPages.Page page = page();
		if (page != null && !LevelPages.has(page)) {
			last = LevelPages.first().id();
		}
	}

	/** Opens on the tab named {@code id}. */
	public LevelScreen(String id) {
		this();
		last = id;
	}

	public static void register() {
		PowerPage.register();
		BodyPage.register();
		MenuTabs.register("leveling", 11, () -> new ItemStack(Items.EXPERIENCE_BOTTLE), Component.translatable("menu.jaymospowers.tab.leveling"),
			() -> Minecraft.getInstance().gui.setScreen(new LevelScreen()), s -> s instanceof LevelScreen, s -> ((LevelScreen)s).corner(), () -> true);
		MenuTabs.group("leveling", "powers");
		MenuTabs.landing(LevelScreen::landing);
	}

	/** With an ability waiting to be chosen, H opens this page (the message names H), once. */
	private static @Nullable String landing() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !Mastery.choosing(player) || seen == Mastery.unlocked(player)) {
			return null;
		}
		last = LevelPages.POWER;
		return "leveling";
	}

	private int w() {
		return Mth.clamp(this.width - MenuTabs.SIDE - 8, MIN_W, MAX_W);
	}

	private int h() {
		return Mth.clamp(this.height - MenuTabs.ROOM - 8, MIN_H, MAX_H);
	}

	private int left() {
		return MenuTabs.centreX(this.width, w());
	}

	private int top() {
		return MenuTabs.ROOM + Math.max(2, (this.height - MenuTabs.ROOM - h()) / 2);
	}

	int[] corner() {
		return new int[] {left(), top()};
	}

	private int panelW() {
		return Mth.clamp(w() / 4, 92, 136);
	}

	private int panelX() {
		return left() + w() - PAD - panelW();
	}

	private int bodyTop() {
		return top() + PAD + TAB_H + 3;
	}

	private int bottom() {
		return top() + h() - PAD;
	}

	/** The map: left, top, right, bottom, and the mouse. */
	private int[] map(int mouseX, int mouseY) {
		return new int[] {left() + PAD + 1, bodyTop() + 1, panelX() - 5, bottom() - FOOT_H - 1, mouseX, mouseY};
	}

	/** How tall your character's box is. */
	private int figureH() {
		return Mth.clamp((bottom() - bodyTop()) * 2 / 5, 54, 112);
	}

	private LevelPages.@Nullable Page page() {
		for (LevelPages.Page page : LevelPages.listed()) {
			if (page.id().equals(last)) {
				return page;
			}
		}
		return LevelPages.first();
	}

	/** Whether the tab named {@code id} is the one up. */
	boolean on(String id) {
		LevelPages.Page page = page();
		return page != null && page.id().equals(id);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		this.button = addRenderableWidget(FlatButton.builder(Component.empty(), b -> {
			LevelPages.Page page = page();
			if (page != null) {
				page.press().run();
			}
		}).bounds(panelX(), bottom() - UiStyle.BUTTON_H, panelW(), UiStyle.BUTTON_H).build());
		refresh();
	}

	@Override
	public void tick() {
		refresh();
	}

	/** Keeps the button in step with the tab, and notes that a waiting choice was seen. */
	private void refresh() {
		LevelPages.Page page = page();
		if (this.button != null) {
			this.button.visible = page != null && LevelPages.has(page);
			if (this.button.visible) {
				this.button.setMessage(page.button().get());
			}
		}
		LocalPlayer player = this.minecraft.player;
		if (player != null && page != null && page.id().equals(LevelPages.POWER) && Mastery.choosing(player)) {
			seen = Mastery.unlocked(player);
		}
	}

	/** Each tab's left and right edge: its icon and name while they fit, else its icon alone. */
	private int[][] tabs(List<LevelPages.Page> pages) {
		int room = w() - PAD * 2, all = 0;
		for (LevelPages.Page page : pages) {
			all += 24 + this.font.width(page.title().get()) + 2;
		}
		boolean names = all <= room;
		int[][] at = new int[pages.size()][];
		int x = left() + PAD;
		for (int i = 0; i < at.length; i++) {
			int wide = names ? 24 + this.font.width(pages.get(i).title().get()) : 20;
			at[i] = new int[] {x, x + wide, names ? 1 : 0};
			x += wide + 2;
		}
		return at;
	}

	// ---- input --------------------------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		int x = (int)event.x(), y = (int)event.y();
		List<LevelPages.Page> pages = LevelPages.listed();
		int[][] at = tabs(pages);
		for (int i = 0; i < at.length; i++) {
			if (UiStyle.over(x, y, at[i][0], top() + PAD, at[i][1] - at[i][0], TAB_H)) {
				last = pages.get(i).id();
				sound(1.0F);
				refresh();
				return true;
			}
		}
		return mouse(x, y, event.button(), LevelPages.PRESS, 0.0, 0.0);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		return mouse((int)event.x(), (int)event.y(), event.button(), LevelPages.DRAG, dx, dy) || super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		mouse((int)event.x(), (int)event.y(), event.button(), LevelPages.RELEASE, 0.0, 0.0);
		return super.mouseReleased(event);
	}

	private boolean mouse(int x, int y, int button, int kind, double dx, double dy) {
		LevelPages.Page page = page();
		if (page == null || !LevelPages.has(page)) {
			return false;
		}
		int[] map = map(x, y);
		return page.mouse().test(new int[] {map[0], map[1], map[2], map[3], x, y, button, kind, (int)Math.round(dx), (int)Math.round(dy)});
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		LevelPages.Page page = page();
		if (page != null && LevelPages.has(page) && page.wheel().test(map((int)x, (int)y), scrollY)) {
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if ((event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) && !(getFocused() instanceof Button)) {
			LevelPages.Page page = page();
			if (page != null && LevelPages.has(page)) {
				page.enter().run();
				return true;
			}
		}
		return super.keyPressed(event);
	}

	/** The menu's tick, at {@code pitch}. */
	static void sound(float pitch) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), RetroSounds.WHEEL_TICK_RIG, SoundSource.PLAYERS, 0.15F, pitch, false);
		}
	}

	// ---- drawing ------------------------------------------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		LocalPlayer player = this.minecraft.player;
		LevelPages.Page page = page();
		if (player == null || page == null) {
			super.extractRenderState(graphics, mouseX, mouseY, a);
			return;
		}
		int x = left(), y = top(), w = w();
		boolean has = LevelPages.has(page);
		int colour = 0xFF000000 | (has ? page.colour().getAsInt() : 0x8A8A98);
		UiStyle.window(graphics, x, y, w, h());
		List<LevelPages.Page> pages = LevelPages.listed();
		int[][] at = tabs(pages);
		Component tipTitle = null, tip = null;
		for (int i = 0; i < at.length; i++) {
			LevelPages.Page tab = pages.get(i);
			boolean picked = tab == page || tab.id().equals(page.id()), over = UiStyle.over(mouseX, mouseY, at[i][0], y + PAD, at[i][1] - at[i][0], TAB_H);
			boolean mine = LevelPages.has(tab);
			tab(graphics, tab, at[i], y + PAD, picked, over, mine);
			if (over) {
				tipTitle = tab.title().get();
				tip = mine ? null : LevelPages.why(tab);
			}
		}
		int[] map = map(mouseX, mouseY);
		UiStyle.recess(graphics, map[0] - 1, map[1] - 1, map[2] - map[0] + 2, map[3] - map[1] + 2);
		int px = panelX(), pw = panelW(), figureH = figureH();
		UiStyle.recess(graphics, px, bodyTop(), pw, figureH);
		InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, px + 2, bodyTop() + 2, px + pw - 2, bodyTop() + figureH - 2,
			Math.max(16, figureH * 2 / 5), 0.0625F, mouseX, mouseY, player);
		graphics.fill(px + 1, bodyTop() + figureH - 2, px + pw - 1, bodyTop() + figureH - 1, colour);
		if (!has) {
			Component why = LevelPages.why(page);
			UiStyle.wrapped(graphics, this.font, why == null ? Component.empty() : why, map[0] + 8, map[1] + 8, map[2] - map[0] - 16, 8, 10, UiStyle.DIM, true);
			super.extractRenderState(graphics, mouseX, mouseY, a);
		} else {
			super.extractRenderState(graphics, mouseX, mouseY, a);
			page.foot().accept(graphics, new int[] {map[0], map[3] + 4, map[2], bottom(), mouseX, mouseY});
			page.details().accept(graphics, new int[] {px, bodyTop() + figureH + 4, px + pw, bottom() - UiStyle.BUTTON_H - 4, mouseX, mouseY});
			page.map().accept(graphics, map);
		}
		if (tip != null) {
			UiStyle.hoverLocked(graphics, this.font, tipTitle, null, tip, mouseX, mouseY);
		} else if (tipTitle != null) {
			UiStyle.tip(graphics, this.font, tipTitle, mouseX, mouseY);
		}
	}

	private void tab(GuiGraphicsExtractor graphics, LevelPages.Page tab, int[] at, int y, boolean picked, boolean over, boolean mine) {
		int x = at[0], w = at[1] - at[0];
		graphics.fill(x, y, x + w, y + TAB_H, picked ? UiStyle.WINDOW_CANVAS : over ? UiStyle.ROW_HOVER : UiStyle.ROW);
		if (picked) {
			graphics.fill(x, y + TAB_H - 2, x + w, y + TAB_H, 0xFF000000 | (mine ? tab.colour().getAsInt() : 0x8A8A98));
		}
		graphics.item(tab.icon().get(), x + 2, y);
		if (!mine) {
			graphics.fill(x + 2, y, x + 18, y + 16, 0xA0101014);
		}
		if (at[2] == 1) {
			graphics.text(this.font, tab.title().get(), x + 20, y + 5, mine ? picked ? UiStyle.TEXT : UiStyle.DIM : UiStyle.HINT, true);
		}
	}
}
