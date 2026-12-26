package com.jaymospowers.client.level;

import com.jaymospowers.client.UiStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A tab of the leveling window ({@link LevelScreen}) that is a list rather than a map: lists across the top (Stats, Forms,
 * Techniques), the picked list's rows under them, each with its buttons at its right, and the picked row's words under your
 * character. The Z Fighter's training and the Xeno-Band's points are two of these.
 */
public abstract class RowsPage {
	private static final int CHIP_H = 14, ROW = 22, LEAST_BUTTON = 34;

	/** A button: what it says, whether it can be pressed, and what it does. */
	public record Act(Component label, boolean active, Runnable press) {
	}

	/**
	 * One row: its {@code name}, a dim {@code value} under it, a thin bar along its foot ({@code bar} 0-1, or -1 for none),
	 * what it says when picked or pointed at, and its buttons (the last one sits furthest right).
	 */
	public record Row(String id, Component name, int colour, Component value, float bar, Component detail, List<Act> acts) {
	}

	/** Something drawn that can be clicked: {x, y, w, h}, and what it does. */
	private record Spot(int[] at, Runnable press) {
	}

	private final List<Spot> mapSpots = new ArrayList<>(), footSpots = new ArrayList<>(), detailSpots = new ArrayList<>();
	private int list, scroll;
	private @Nullable String picked;

	/** The lists' names. */
	protected abstract List<Component> lists();

	/** The rows of list {@code list} as they stand. */
	protected abstract List<Row> rows(LocalPlayer player, int list);

	/** What list {@code list} is for: shown while no row is picked. */
	protected abstract Component help(LocalPlayer player, int list);

	/** The line under the list: the points left to spend. */
	protected abstract Component purse(LocalPlayer player, int list);

	/** The buttons beside that line. */
	protected List<Act> extras(LocalPlayer player, int list) {
		return List.of();
	}

	/** Called when the tab's list changes. */
	protected void turned() {
	}

	/** Adds the tab to the window; it isn't there at all while {@code shown} says no. */
	protected final void register(String id, int order, Supplier<ItemStack> icon, Component title, IntSupplier colour, BooleanSupplier shown,
		Supplier<Component> button, Runnable press) {
		LevelPages.register(id, order, icon, () -> title, colour, shown, () -> null, (g, at) -> map(g, at, colour), (g, at) -> details(g, at, colour),
			this::foot, this::mouse, this::wheel, () -> {
			}, button, press);
	}

	private static @Nullable LocalPlayer player() {
		return Minecraft.getInstance().player;
	}

	private void turn(int to) {
		this.list = to;
		this.scroll = 0;
		this.picked = null;
		turned();
		LevelScreen.sound(1.0F);
	}

	private static int buttonW(Font font, Act act) {
		return Math.max(LEAST_BUTTON, font.width(act.label()) + 10);
	}

	private static void button(GuiGraphicsExtractor graphics, Font font, Act act, int[] at, int colour, int mouseX, int mouseY, List<Spot> spots) {
		UiStyle.button(graphics, font, at[0], at[1], at[2], at[3], act.label(), colour, act.active() && UiStyle.over(mouseX, mouseY, at[0], at[1], at[2], at[3]), act.active());
		if (act.active()) {
			spots.add(new Spot(at, act.press()));
		}
	}

	private int visible(int[] at) {
		return Math.max(1, (at[3] - at[1] - CHIP_H - 6) / ROW);
	}

	private void map(GuiGraphicsExtractor graphics, int[] at, IntSupplier colour) {
		this.mapSpots.clear();
		LocalPlayer player = player();
		if (player == null) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		int accent = 0xFF000000 | colour.getAsInt(), mouseX = at[4], mouseY = at[5];
		List<Component> lists = lists();
		this.list = Mth.clamp(this.list, 0, lists.size() - 1);
		int each = (at[2] - at[0] - 4 - 2 * (lists.size() - 1)) / lists.size();
		for (int i = 0; i < lists.size(); i++) {
			int to = i, x = at[0] + 2 + i * (each + 2);
			boolean on = i == this.list, over = UiStyle.over(mouseX, mouseY, x, at[1] + 2, each, CHIP_H);
			graphics.fill(x, at[1] + 2, x + each, at[1] + 2 + CHIP_H, on ? UiStyle.ROW_PICKED : over ? UiStyle.ROW_HOVER : UiStyle.ROW_ALT);
			if (on) {
				graphics.fill(x, at[1] + CHIP_H, x + each, at[1] + 2 + CHIP_H, accent);
			}
			UiStyle.lineCentred(graphics, font, lists.get(i), x + each / 2, at[1] + 5, each - 4, on ? UiStyle.TEXT : UiStyle.DIM);
			this.mapSpots.add(new Spot(new int[] {x, at[1] + 2, each, CHIP_H}, () -> turn(to)));
		}
		List<Row> rows = rows(player, this.list);
		int fit = visible(at);
		this.scroll = Mth.clamp(this.scroll, 0, Math.max(0, rows.size() - fit));
		boolean more = rows.size() > fit;
		int x0 = at[0] + 2, x1 = at[2] - (more ? 6 : 2), top = at[1] + CHIP_H + 5;
		for (int i = this.scroll; i < Math.min(rows.size(), this.scroll + fit); i++) {
			Row row = rows.get(i);
			int y = top + (i - this.scroll) * ROW;
			boolean over = UiStyle.over(mouseX, mouseY, x0, y, x1 - x0, ROW - 2), on = row.id().equals(this.picked);
			UiStyle.row(graphics, x0, y, x1, y + ROW - 2, i, over);
			if (on) {
				graphics.fill(x0, y, x0 + 2, y + ROW - 2, accent);
			}
			int right = x1 - 3;
			List<Spot> buttons = new ArrayList<>();
			for (int k = row.acts().size() - 1; k >= 0; k--) {
				Act act = row.acts().get(k);
				int w = Math.min(buttonW(font, act), (x1 - x0) / 2);
				right -= w;
				button(graphics, font, act, new int[] {right, y + 3, w, 14}, accent, mouseX, mouseY, buttons);
				right -= 3;
			}
			UiStyle.line(graphics, font, row.name(), x0 + 5, y + 2, right - x0 - 7, row.colour());
			UiStyle.line(graphics, font, row.value(), x0 + 5, y + 11, right - x0 - 7, UiStyle.HINT);
			if (row.bar() >= 0.0F) {
				UiStyle.bar(graphics, x0, y + ROW - 3, x1 - x0, 1, row.bar(), accent);
			}
			// (its buttons first: a click on one isn't a click on the row)
			this.mapSpots.addAll(buttons);
			this.mapSpots.add(new Spot(new int[] {x0, y, x1 - x0, ROW - 2}, () -> {
				this.picked = row.id();
				LevelScreen.sound(1.1F);
			}));
		}
		if (more) {
			UiStyle.scrollbar(graphics, at[2] - 4, top, fit * ROW - 2, fit, rows.size(), this.scroll);
		}
	}

	private void details(GuiGraphicsExtractor graphics, int[] at, IntSupplier colour) {
		this.detailSpots.clear();
		LocalPlayer player = player();
		if (player == null) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		int accent = 0xFF000000 | colour.getAsInt(), x = at[0] + 1, y = at[1], w = at[2] - at[0] - 6, bottom = at[3];
		Row row = null;
		for (Row r : rows(player, this.list)) {
			if (r.id().equals(this.picked)) {
				row = r;
			}
		}
		if (row != null) {
			for (int k = 0; k < row.acts().size(); k++) {
				bottom -= UiStyle.BUTTON_H;
				button(graphics, font, row.acts().get(k), new int[] {at[0], bottom, at[2] - at[0], UiStyle.BUTTON_H}, accent, at[4], at[5], this.detailSpots);
				bottom -= 2;
			}
		}
		UiStyle.line(graphics, font, row == null ? lists().get(this.list) : row.name(), x, y, w, accent);
		int lines = (bottom - y - 12) / 10;
		if (lines > 0) {
			UiStyle.wrapped(graphics, font, row == null ? help(player, this.list) : row.detail(), x, y + 11, w, lines, 10, UiStyle.DIM, true);
		}
	}

	private void foot(GuiGraphicsExtractor graphics, int[] at) {
		this.footSpots.clear();
		LocalPlayer player = player();
		if (player == null) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		int right = at[2];
		List<Act> extras = extras(player, this.list);
		for (int k = extras.size() - 1; k >= 0; k--) {
			int w = buttonW(font, extras.get(k));
			right -= w;
			button(graphics, font, extras.get(k), new int[] {right, at[1] + 2, w, 14}, UiStyle.ACCENT, at[4], at[5], this.footSpots);
			right -= 3;
		}
		UiStyle.line(graphics, font, purse(player, this.list), at[0], at[1] + 5, right - at[0] - 4, UiStyle.GOLD);
	}

	private boolean mouse(int[] e) {
		if (e[7] != LevelPages.PRESS) {
			return false;
		}
		for (List<Spot> spots : List.of(this.mapSpots, this.footSpots, this.detailSpots)) {
			for (Spot spot : List.copyOf(spots)) {
				if (UiStyle.over(e[4], e[5], spot.at()[0], spot.at()[1], spot.at()[2], spot.at()[3])) {
					spot.press().run();
					return true;
				}
			}
		}
		return false;
	}

	private boolean wheel(int[] at, double by) {
		LocalPlayer player = player();
		if (player == null || by == 0.0) {
			return false;
		}
		this.scroll = Mth.clamp(this.scroll - (int)Math.signum(by), 0, Math.max(0, rows(player, this.list).size() - visible(at)));
		return true;
	}
}
