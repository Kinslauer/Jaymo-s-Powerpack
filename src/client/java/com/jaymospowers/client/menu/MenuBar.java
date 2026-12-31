package com.jaymospowers.client.menu;

import com.jaymospowers.client.PowerScreen;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.mixin.ContainerScreenAccessor;
import com.jaymospowers.client.packlook.DarkPanels;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Draws the menu ({@link MenuTabs}) over a page and takes the clicks on it: the bar with a plate and a dropdown list for
 * each group, or the side list of every page down the left. Everything is laid out from the screen's size each time it
 * is drawn or clicked, so nothing is kept but which dropdown is open and how far the lists are scrolled.
 */
final class MenuBar {
	/** A dropdown row's height, a side list row's, and a group heading's. */
	private static final int ROW = 18, SIDE_ROW = 12, HEAD = 14;
	/** The gap between plates, a plate's padding round its name, and the look button's width. */
	private static final int GAP = 6, PAD = 8, BTN_W = 18;
	/** The side list's header, and its footer (where the look button sits). */
	private static final int SIDE_TOP = 20, SIDE_FOOT = 22;
	// (on the Reason look the HUD kit's bronze and hint ink, Andy's UI overhaul pick k3)
	private static final int GOLD_EDGE = com.jaymospowers.client.UiStyle.GREY ? 0xFFB89B3F : 0xFFCEA658,
		GOLD_FILL = (com.jaymospowers.client.UiStyle.GOLD & 0xFFFFFF | 0x40000000), LOCKED = com.jaymospowers.client.UiStyle.GREY ? 0xFF5C5C68 : 0xFF7A7466;

	/** The group whose dropdown is open (by hover, or by a click that pinned it), and the one a click pinned. */
	private static @Nullable String open, pinned;
	private static int dropScroll, sideScroll;
	private static WeakReference<Screen> scrolledFor = new WeakReference<>(null);

	private MenuBar() {
	}

	/** Forgets the open dropdown and the scrolls (on leaving a world). */
	static void reset() {
		open = null;
		pinned = null;
		dropScroll = 0;
		sideScroll = 0;
		scrolledFor = new WeakReference<>(null);
	}

	/** A group's plate on the bar. */
	private record Plate(String group, int x, int w) {
	}

	/** The bar's plates, where the open page's name goes (-1: no room for it), the look button, and the Settings gear (the far end). */
	private record Bar(List<Plate> plates, int nameX, int buttonX, int gearX) {
	}

	/** Whether {@code page} gets the side list (a full-width page keeps the bar, as the side list would cover it). */
	static boolean sideFor(MenuTabs.Tab page) {
		return MenuTabs.side() && !MenuTabs.isWide(page);
	}

	/** The look button is on the bar only while the bar is the pick (a full-width page keeps the bar with the list picked). */
	private static boolean showButton() {
		return !MenuTabs.side();
	}

	private static Component groupName(String group) {
		return Component.translatable("menu.jaymospowers.group." + group);
	}

	private static Bar bar(Screen screen, MenuTabs.Tab page) {
		Font font = Minecraft.getInstance().font;
		List<Plate> plates = new ArrayList<>();
		int total = 0;
		int gearX = screen.width - 4 - BTN_W;
		// (the look button, when it shows, sits left of the gear; the plates keep left of whichever is leftmost)
		int buttonX = showButton() ? gearX - 4 - BTN_W : gearX;
		List<String> groups = new ArrayList<>();
		int natural = 0;
		for (String group : MenuTabs.GROUPS) {
			if (!MenuTabs.listed(group).isEmpty()) {
				groups.add(group);
				natural += font.width(groupName(group)) + 2 * PAD + 10;
			}
		}
		// Share narrow bars proportionally. Drop the arrows before shrinking the lettering.
		int room = buttonX - 8 - GAP * Math.max(0, groups.size() - 1);
		float fit = natural > room ? Math.max(0, room) / (float)natural : 1.0F;
		for (String group : groups) {
			int w = Math.round((font.width(groupName(group)) + 2 * PAD + 10) * fit);
			plates.add(new Plate(group, total, w));
			total += w + GAP;
		}
		int nameW = font.width(page.label()) + 2 * GAP;
		boolean name = total + nameW <= buttonX - 8;
		int width = total + (name ? nameW : 0);
		int x0 = Math.max(4, Math.min((screen.width - width) / 2, buttonX - 4 - width));
		List<Plate> placed = new ArrayList<>();
		for (Plate p : plates) {
			placed.add(new Plate(p.group(), x0 + p.x(), p.w()));
		}
		return new Bar(placed, name ? x0 + total : -1, buttonX, gearX);
	}

	/** A dropdown's box: where it is and how many rows show. */
	private record Drop(int x, int y, int w, int h, int rows, List<MenuTabs.Tab> tabs) {
	}

	private static @Nullable Drop drop(Screen screen, Bar bar, @Nullable String group) {
		if (group == null) {
			return null;
		}
		Font font = Minecraft.getInstance().font;
		for (Plate p : bar.plates()) {
			if (p.group().equals(group)) {
				List<MenuTabs.Tab> tabs = MenuTabs.listed(group);
				int w = 110;
				for (MenuTabs.Tab t : tabs) {
					w = Math.max(w, font.width(t.label()) + 16 + 20);
				}
				w = Math.min(w, screen.width - 4);
				int rows = Math.max(1, Math.min(tabs.size(), (screen.height - MenuTabs.BAR_H - 8) / ROW));
				return new Drop(Math.max(2, Math.min(p.x(), screen.width - w - 2)), MenuTabs.BAR_H, w, rows * ROW + 4, rows, tabs);
			}
		}
		return null;
	}

	private static boolean in(int mouseX, int mouseY, int x, int y, int w, int h) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
	}

	/** Opens the dropdown the mouse is over (or keeps the one it is in, or the one a click pinned). */
	private static void track(Screen screen, Bar bar, int mouseX, int mouseY) {
		for (Plate p : bar.plates()) {
			if (in(mouseX, mouseY, p.x(), MenuTabs.STRIP_Y, p.w(), MenuTabs.STRIP_H)) {
				if (!p.group().equals(open)) {
					dropScroll = 0;
				}
				open = p.group();
				return;
			}
		}
		Drop d = drop(screen, bar, open);
		if (d != null && in(mouseX, mouseY, d.x(), d.y(), d.w(), d.h())) {
			return;
		}
		open = pinned;
	}

	private static void go(MenuTabs.Tab page, MenuTabs.Tab to) {
		open = null;
		pinned = null;
		if (to != page) {
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
			to.open().run();
		}
	}

	/** The tab {@code step} along from {@code page} among the ones open to you (round the ends). */
	private static MenuTabs.Tab along(MenuTabs.Tab page, int step) {
		List<MenuTabs.Tab> tabs = MenuTabs.shown();
		return tabs.isEmpty() ? page : tabs.get(Math.floorMod(Math.max(0, tabs.indexOf(page)) + step, tabs.size()));
	}

	private static ItemStack icon(MenuTabs.Tab tab) {
		try {
			ItemStack icon = tab.icon().get();
			return icon == null ? ItemStack.EMPTY : icon;
		} catch (RuntimeException | LinkageError e) {
			return ItemStack.EMPTY;
		}
	}

	static void draw(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		MenuTabs.Tab page = MenuTabs.of(screen);
		if (page == null) {
			return;
		}
		// (the gold frame is the Reason look's; the dark UI keeps vanilla's plain rim)
		if (screen instanceof InventoryScreen && DarkPanels.dark() && !UiStyle.GREY) {
			ContainerScreenAccessor at = (ContainerScreenAccessor)screen;
			UiStyle.frame(graphics, at.jaymospowers$leftPos(), at.jaymospowers$topPos(),
				at.jaymospowers$imageWidth(), at.jaymospowers$imageHeight(), UiStyle.GOLD);
		}
		graphics.nextStratum();
		if (sideFor(page)) {
			drawSide(screen, graphics, mouseX, mouseY, page);
		} else {
			drawBar(screen, graphics, mouseX, mouseY, page);
		}
	}

	private static void triangle(GuiGraphicsExtractor graphics, int x, int y, int color) {
		graphics.fill(x, y, x + 5, y + 1, color);
		graphics.fill(x + 1, y + 1, x + 4, y + 2, color);
		graphics.fill(x + 2, y + 2, x + 3, y + 3, color);
	}

	/** A small button with a drawn glyph: {@code list} three lines (to the side list), else a bar over two ticks (to the bar). */
	private static void lookButton(GuiGraphicsExtractor graphics, int x, int y, int w, int h, boolean list, boolean hover) {
		graphics.fill(x, y, x + w, y + h, hover ? GOLD_EDGE : PowerScreen.COLOR_LIGHT);
		graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, hover ? PowerScreen.COLOR_WELL_LIGHT : PowerScreen.COLOR_TAB);
		int color = hover ? PowerScreen.COLOR_GOLD : PowerScreen.COLOR_TEXT, gx = x + (w - 8) / 2, gy = y + (h - 7) / 2;
		if (list) {
			graphics.fill(gx, gy, gx + 8, gy + 1, color);
			graphics.fill(gx, gy + 3, gx + 8, gy + 4, color);
			graphics.fill(gx, gy + 6, gx + 8, gy + 7, color);
		} else {
			graphics.fill(gx, gy, gx + 8, gy + 2, color);
			graphics.fill(gx + 1, gy + 4, gx + 3, gy + 7, color);
			graphics.fill(gx + 5, gy + 4, gx + 7, gy + 7, color);
		}
	}

	/** The Settings gear: a cog drawn in fills, gold while the Settings page is open or under the mouse. */
	private static void gearButton(GuiGraphicsExtractor graphics, int x, int y, int w, int h, boolean hover, boolean here) {
		graphics.fill(x, y, x + w, y + h, hover || here ? GOLD_EDGE : PowerScreen.COLOR_LIGHT);
		graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, hover ? PowerScreen.COLOR_WELL_LIGHT : here ? PowerScreen.COLOR_BODY : PowerScreen.COLOR_TAB);
		int color = hover || here ? PowerScreen.COLOR_GOLD : PowerScreen.COLOR_TEXT, gx = x + (w - 9) / 2, gy = y + (h - 9) / 2;
		// the wheel's ring (a 7x7 square with its corners cut) with a hole, and four teeth
		graphics.fill(gx + 2, gy + 1, gx + 7, gy + 8, color);
		graphics.fill(gx + 1, gy + 2, gx + 8, gy + 7, color);
		graphics.fill(gx + 4, gy, gx + 5, gy + 9, color);
		graphics.fill(gx, gy + 4, gx + 9, gy + 5, color);
		int hole = hover ? PowerScreen.COLOR_WELL_LIGHT : here ? PowerScreen.COLOR_BODY : PowerScreen.COLOR_TAB;
		graphics.fill(gx + 3, gy + 3, gx + 6, gy + 6, hole);
	}

	/** Opens the Settings page from {@code page}. */
	private static void toSettings(MenuTabs.Tab page) {
		for (MenuTabs.Tab t : MenuTabs.shown()) {
			if (MenuTabs.isSettings(t)) {
				go(page, t);
				return;
			}
		}
	}

	private static void caption(GuiGraphicsExtractor g, Font font, Component label, int x, int y, int room, int color) {
		int width = font.width(label);
		if (width <= room) {
			g.text(font, label, x, y, color);
			return;
		}
		float scale = Math.max(1, room) / (float)width;
		g.pose().pushMatrix();
		g.pose().translate(x, y + 4 * (1 - scale));
		g.pose().scale(scale, scale);
		g.text(font, label, 0, 0, color);
		g.pose().popMatrix();
	}

	private static void drawBar(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, MenuTabs.Tab page) {
		Font font = Minecraft.getInstance().font;
		Bar bar = bar(screen, page);
		track(screen, bar, mouseX, mouseY);
		graphics.fill(0, 0, screen.width, MenuTabs.BAR_H, PowerScreen.COLOR_EDGE | 0xFF000000);
		graphics.fill(0, MenuTabs.BAR_H - 1, screen.width, MenuTabs.BAR_H, GOLD_EDGE);
		// (the Settings page is on its gear, in no group)
		String pageGroup = MenuTabs.isSettings(page) ? "" : MenuTabs.groupOf(page);
		for (Plate p : bar.plates()) {
			boolean picked = p.group().equals(pageGroup), hot = p.group().equals(open);
			int y = MenuTabs.STRIP_Y, h = MenuTabs.STRIP_H;
			int color = picked || hot ? PowerScreen.COLOR_GOLD : PowerScreen.COLOR_TEXT;
			if (picked || hot) {
				graphics.fill(p.x(), y, p.x() + p.w(), y + h, hot ? 0xFF48321C : 0xFF342517);
				graphics.fill(p.x(), y + h - 2, p.x() + p.w(), y + h, GOLD_EDGE);
			}
			Component label = groupName(p.group());
			boolean arrow = p.w() >= font.width(label) + 2 * PAD + 10;
			int room = p.w() - (arrow ? 10 : 0) - 4;
			int x = p.x() + 2 + Math.max(0, room - font.width(label)) / 2;
			caption(graphics, font, label, x, y + (h - 8) / 2, room, color);
			if (arrow) {
				triangle(graphics, p.x() + p.w() - PAD - 5, y + (h - 3) / 2, color);
			}
		}
		if (bar.nameX() >= 0) {
			graphics.text(font, page.label(), bar.nameX() + GAP, MenuTabs.STRIP_Y + (MenuTabs.STRIP_H - 8) / 2, PowerScreen.COLOR_DIM, false);
		}
		Component hint = Component.translatable("menu.jaymospowers.bar.hint");
		int hintX = bar.plates().isEmpty() ? 0 : bar.plates().getLast().x() + bar.plates().getLast().w() + GAP;
		if (bar.nameX() >= 0) {
			hintX = bar.nameX() + font.width(page.label()) + 3 * GAP;
		}
		// (Andy's menu picks: how-to lines go in the hover box) the menu's keys, over the bar's empty stretch and the page's name
		int hintFrom = bar.nameX() >= 0 ? bar.nameX() : hintX;
		boolean overHint = hintFrom < bar.buttonX() && in(mouseX, mouseY, hintFrom, MenuTabs.STRIP_Y, bar.buttonX() - hintFrom, MenuTabs.STRIP_H);
		boolean overButton = showButton() && in(mouseX, mouseY, bar.buttonX(), MenuTabs.STRIP_Y, BTN_W, MenuTabs.STRIP_H);
		if (showButton()) {
			lookButton(graphics, bar.buttonX(), MenuTabs.STRIP_Y, BTN_W, MenuTabs.STRIP_H, true, overButton);
		}
		boolean overGear = in(mouseX, mouseY, bar.gearX(), MenuTabs.STRIP_Y, BTN_W, MenuTabs.STRIP_H);
		gearButton(graphics, bar.gearX(), MenuTabs.STRIP_Y, BTN_W, MenuTabs.STRIP_H, overGear, MenuTabs.isSettings(page));
		Component tip = overButton ? Component.translatable("menu.jaymospowers.bar.to_side")
			: overGear ? Component.translatable("menu.jaymospowers.tab.settings") : null;
		Component lockedTitle = null;
		Drop d = drop(screen, bar, open);
		if (d != null) {
			dropScroll = Math.clamp(dropScroll, 0, Math.max(0, d.tabs().size() - d.rows()));
			graphics.fill(d.x(), d.y(), d.x() + d.w(), d.y() + d.h(), GOLD_EDGE);
			graphics.fill(d.x() + 1, d.y(), d.x() + d.w() - 1, d.y() + d.h() - 1, PowerScreen.COLOR_CANVAS | 0xFF000000);
			for (int i = 0; i < d.rows(); i++) {
				MenuTabs.Tab t = d.tabs().get(i + dropScroll);
				int ry = d.y() + 2 + i * ROW;
				Component lock = MenuTabs.lock(t);
				boolean hover = in(mouseX, mouseY, d.x() + 2, ry, d.w() - 4, ROW), here = t == page;
				if (here) {
					graphics.fill(d.x() + 2, ry, d.x() + d.w() - 2, ry + ROW, GOLD_FILL);
				} else if (hover && lock == null) {
					graphics.fill(d.x() + 2, ry, d.x() + d.w() - 2, ry + ROW, PowerScreen.COLOR_WELL_LIGHT);
				}
				ItemStack icon = icon(t);
				if (!icon.isEmpty()) {
					graphics.item(icon, d.x() + 4, ry + 1);
					if (lock != null) {
						graphics.fill(d.x() + 4, ry + 1, d.x() + 20, ry + 17, 0xB0141418);
					}
				}
				caption(graphics, font, t.label(), d.x() + 24, ry + (ROW - 8) / 2, d.w() - 30,
					lock != null ? LOCKED : here ? PowerScreen.COLOR_GOLD : PowerScreen.COLOR_TEXT);
				if (hover && lock != null && !lock.getString().isEmpty()) {
					tip = lock;
					lockedTitle = t.label();
				}
			}
			if (d.tabs().size() > d.rows()) {
				UiStyle.scrollbar(graphics, d.x() + d.w() - 4, d.y() + 2, d.h() - 4, d.rows(), d.tabs().size(), dropScroll);
			}
		}
		if (tip != null && lockedTitle != null) {
			UiStyle.hoverLocked(graphics, font, lockedTitle, null, tip, mouseX, mouseY);
		} else if (tip != null) {
			UiStyle.tip(graphics, font, tip, mouseX, mouseY);
		} else if (overHint && d == null) {
			UiStyle.hover(graphics, font, page.label(), hint, mouseX, mouseY);
		}
	}

	/** One line of the side list: a group's heading, or a page. */
	private record Entry(@Nullable String group, MenuTabs.@Nullable Tab tab) {
		int height() {
			return tab == null ? HEAD : SIDE_ROW;
		}
	}

	private static List<Entry> entries() {
		List<Entry> out = new ArrayList<>();
		for (String group : MenuTabs.GROUPS) {
			List<MenuTabs.Tab> tabs = MenuTabs.listed(group);
			if (!tabs.isEmpty()) {
				out.add(new Entry(group, null));
				for (MenuTabs.Tab t : tabs) {
					out.add(new Entry(group, t));
				}
			}
		}
		return out;
	}

	private static int total(List<Entry> entries) {
		int total = 0;
		for (Entry e : entries) {
			total += e.height();
		}
		return total;
	}

	private static void drawSide(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, MenuTabs.Tab page) {
		Font font = Minecraft.getInstance().font;
		int w = MenuTabs.SIDE_W, top = SIDE_TOP, bottom = screen.height - SIDE_FOOT;
		graphics.fill(0, 0, w, screen.height, PowerScreen.COLOR_EDGE | 0xFF000000);
		graphics.fill(w - 1, 0, w, screen.height, GOLD_EDGE);
		graphics.text(font, Component.translatable("menu.jaymospowers.side.title"), 8, 6, PowerScreen.COLOR_GOLD, false);
		List<Entry> entries = entries();
		int total = total(entries), view = Math.max(1, bottom - top);
		if (scrolledFor.get() != screen) {
			scrolledFor = new WeakReference<>(screen);
			int y = 0;
			for (Entry e : entries) {
				if (e.tab() == page) {
					sideScroll = y + e.height() - view + SIDE_ROW;
				}
				y += e.height();
			}
		}
		sideScroll = Math.clamp(sideScroll, 0, Math.max(0, total - view));
		Component tip = null, lockedTitle = null;
		graphics.enableScissor(0, top, w - 1, bottom);
		int y = top - sideScroll;
		for (Entry e : entries) {
			if (y + e.height() > top && y < bottom) {
				if (e.tab() == null) {
					graphics.text(font, Component.literal(groupName(e.group()).getString().toUpperCase(java.util.Locale.ROOT)), 8, y + 4, PowerScreen.COLOR_DIM, false);
				} else {
					Component lock = MenuTabs.lock(e.tab());
					boolean here = e.tab() == page, hover = in(mouseX, mouseY, 0, y, w - 1, SIDE_ROW) && mouseY >= top && mouseY < bottom;
					if (here) {
						graphics.fill(2, y, w - 5, y + SIDE_ROW, GOLD_FILL);
						graphics.fill(2, y, 4, y + SIDE_ROW, PowerScreen.COLOR_GOLD);
					} else if (hover && lock == null) {
						graphics.fill(2, y, w - 5, y + SIDE_ROW, PowerScreen.COLOR_WELL_LIGHT);
					}
					caption(graphics, font, e.tab().label(), 10, y + 2, w - 20,
						lock != null ? LOCKED : here ? PowerScreen.COLOR_GOLD : PowerScreen.COLOR_TEXT);
					if (hover && lock != null && !lock.getString().isEmpty()) {
						tip = lock;
						lockedTitle = e.tab().label();
					}
				}
			}
			y += e.height();
		}
		graphics.disableScissor();
		if (total > view) {
			UiStyle.scrollbar(graphics, w - 4, top, view, view, total, sideScroll);
		}
		int fy = screen.height - SIDE_FOOT + 4;
		int gearX = w - 6 - BTN_W;
		boolean overGear = in(mouseX, mouseY, gearX, fy, BTN_W, 14);
		boolean overButton = !overGear && in(mouseX, mouseY, 6, fy, gearX - 10, 14);
		lookButton(graphics, 6, fy, 18, 14, false, overButton);
		UiStyle.line(graphics, font, Component.translatable("menu.jaymospowers.side.to_bar"), 28, fy + 3, gearX - 32,
			overButton ? PowerScreen.COLOR_GOLD : PowerScreen.COLOR_DIM);
		gearButton(graphics, gearX, fy, BTN_W, 14, overGear, MenuTabs.isSettings(page));
		if (overGear && tip == null) {
			tip = Component.translatable("menu.jaymospowers.tab.settings");
		}
		if (tip != null && lockedTitle != null) {
			UiStyle.hoverLocked(graphics, font, lockedTitle, null, tip, mouseX, mouseY);
		} else if (tip != null) {
			UiStyle.tip(graphics, font, tip, mouseX, mouseY);
		}
	}

	/** A click on the menu goes to the menu; true if it was on it (the page doesn't get it). */
	static boolean click(Screen screen, int mouseX, int mouseY) {
		MenuTabs.Tab page = MenuTabs.of(screen);
		if (page == null) {
			return false;
		}
		return sideFor(page) ? clickSide(screen, mouseX, mouseY, page) : clickBar(screen, mouseX, mouseY, page);
	}

	private static boolean clickBar(Screen screen, int mouseX, int mouseY, MenuTabs.Tab page) {
		Bar bar = bar(screen, page);
		track(screen, bar, mouseX, mouseY);
		Drop d = drop(screen, bar, open);
		if (d != null && in(mouseX, mouseY, d.x(), d.y(), d.w(), d.h())) {
			int row = (mouseY - d.y() - 2) / ROW;
			if (mouseY >= d.y() + 2 && row < d.rows()) {
				MenuTabs.Tab t = d.tabs().get(row + dropScroll);
				if (MenuTabs.lock(t) == null) {
					go(page, t);
				}
			}
			return true;
		}
		if (mouseY < MenuTabs.BAR_H) {
			for (Plate p : bar.plates()) {
				if (in(mouseX, mouseY, p.x(), MenuTabs.STRIP_Y, p.w(), MenuTabs.STRIP_H)) {
					pinned = p.group().equals(pinned) ? null : p.group();
					open = pinned;
					return true;
				}
			}
			if (showButton() && in(mouseX, mouseY, bar.buttonX(), MenuTabs.STRIP_Y, BTN_W, MenuTabs.STRIP_H)) {
				MenuTabs.setLook(true);
			} else if (in(mouseX, mouseY, bar.gearX(), MenuTabs.STRIP_Y, BTN_W, MenuTabs.STRIP_H)) {
				toSettings(page);
			}
			return true;
		}
		if (pinned != null) {
			pinned = null;
			open = null;
		}
		return false;
	}

	private static boolean clickSide(Screen screen, int mouseX, int mouseY, MenuTabs.Tab page) {
		int w = MenuTabs.SIDE_W, top = SIDE_TOP, bottom = screen.height - SIDE_FOOT;
		if (mouseX >= w) {
			return false;
		}
		if (mouseY >= bottom) {
			int gearX = w - 6 - BTN_W;
			if (in(mouseX, mouseY, gearX, bottom + 4, BTN_W, 14)) {
				toSettings(page);
			} else if (in(mouseX, mouseY, 6, bottom + 4, gearX - 10, 14)) {
				MenuTabs.setLook(false);
			}
			return true;
		}
		if (mouseY >= top) {
			int y = top - sideScroll;
			for (Entry e : entries()) {
				if (e.tab() != null && mouseY >= y && mouseY < y + SIDE_ROW && MenuTabs.lock(e.tab()) == null) {
					go(page, e.tab());
					break;
				}
				y += e.height();
			}
		}
		return true;
	}

	/** The wheel over the bar turns pages, over a dropdown or the side list scrolls it; true if the mouse was on the menu. */
	static boolean scroll(Screen screen, int mouseX, int mouseY, double amount) {
		MenuTabs.Tab page = MenuTabs.of(screen);
		if (page == null) {
			return false;
		}
		if (sideFor(page)) {
			if (mouseX >= MenuTabs.SIDE_W) {
				return false;
			}
			sideScroll = Math.max(0, sideScroll - (int)Math.signum(amount) * SIDE_ROW * 2);
			return true;
		}
		Drop d = drop(screen, bar(screen, page), open);
		if (d != null && in(mouseX, mouseY, d.x(), d.y(), d.w(), d.h())) {
			dropScroll = Math.max(0, dropScroll - (int)Math.signum(amount));
			return true;
		}
		if (mouseY >= MenuTabs.BAR_H) {
			return false;
		}
		if (amount != 0.0) {
			go(page, along(page, amount > 0 ? -1 : 1));
		}
		return true;
	}
}
