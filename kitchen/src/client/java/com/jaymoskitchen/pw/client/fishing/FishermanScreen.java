package com.jaymoskitchen.pw.client.fishing;

import com.jaymoskitchen.pw.client.UiStyle;
import com.jaymoskitchen.pw.core.Solar;
import com.jaymoskitchen.pw.fishing.Fishermen;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Track D: a fisherman's screen. Left, the market: every fish in your pack with what they'll give for it (sell one, or all);
 * right, on the sea, the tide table (Kitchen's copy: the village contest and the water's legend stay in Powers) ({@link #tides}: the next high water, and when the next king tide comes; {@code docs/Solar-Day-Plan.md} T5).
 */
final class FishermanScreen extends Screen {
	private static final int W = 340, H = 240, ACCENT = 0xFF4FB4D8, PAD = 8, ROW_H = 20;

	private Fishermen.View view;
	private int scroll;

	private FishermanScreen(Fishermen.View view) {
		super(Component.translatable("screen.jaymoskitchen.fisherman"));
		this.view = view;
	}

	static void receive(Minecraft minecraft, Fishermen.View view) {
		if (minecraft.gui.screen() instanceof FishermanScreen open) {
			open.view = view;
			open.scroll = Math.min(open.scroll, Math.max(0, view.offers().size() - 1));
		} else {
			minecraft.gui.setScreen(new FishermanScreen(view));
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int left() {
		return (width - W) / 2;
	}

	private int topY() {
		return Math.max(2, (height - H) / 2);
	}

	private static String kg(float kg) {
		return String.format(Locale.ROOT, "%.1f", kg);
	}

	private static String price(long milli) {
		return String.format(Locale.ROOT, "%.2f", milli / 1000.0);
	}

	private int marketW() {
		return W / 2 + 10;
	}

	private int rowsShown() {
		return (H - UiStyle.HEADER - 2 * PAD - 18) / ROW_H;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		int mouseX = graphics.mouseX(), mouseY = graphics.mouseY();
		float a = graphics.partialTicks();
		int x = left(), y = topY();
		UiStyle.panel(graphics, x, y, W, H, ACCENT);
		UiStyle.header(graphics, font, x, y, W, new ItemStack(Items.FISHING_ROD), Component.translatable("screen.jaymoskitchen.fisherman"),
			Component.translatable("gui.jaymoskitchen.fisherman.sub"), ACCENT, 0);
		// the market
		int mx = x + PAD, my = y + UiStyle.HEADER, mw = marketW() - PAD;
		UiStyle.line(graphics, font, Component.translatable("gui.jaymoskitchen.fisherman.market"), mx, my, mw, ACCENT);
		my += 12;
		if (view.offers().isEmpty()) {
			UiStyle.line(graphics, font, Component.translatable("gui.jaymoskitchen.fisherman.nothing"), mx, my + 4, mw, UiStyle.DIM);
		}
		int shown = rowsShown();
		for (int i = 0; i < shown && scroll + i < view.offers().size(); i++) {
			Fishermen.Offer o = view.offers().get(scroll + i);
			int ry = my + i * ROW_H;
			boolean hover = UiStyle.over(mouseX, mouseY, mx, ry, mw, ROW_H - 2);
			UiStyle.row(graphics, mx, ry, mx + mw, ry + ROW_H - 2, i, hover);
			graphics.item(o.stack(), mx + 2, ry + 1);
			UiStyle.line(graphics, font, o.stack().getHoverName(), mx + 22, ry + 1, mw - 70, UiStyle.TEXT);
			Float w = com.jaymoskitchen.pw.fishing.FishCatch.weight(o.stack());
			com.jaymoskitchen.pw.fishing.FishCatch.Info info = com.jaymoskitchen.pw.fishing.FishCatch.info(o.stack());
			float kg = info != null ? info.kg() : w == null ? 0.0F : w;
			UiStyle.line(graphics, font, Component.translatable("gui.jaymoskitchen.fisherman.weighs", kg(kg)), mx + 22, ry + 10, mw - 70, UiStyle.DIM);
			UiStyle.lineRight(graphics, font, Component.translatable("gui.jaymoskitchen.fisherman.price", price(o.milli())), mx + mw - 4, ry + 5, 60,
				hover ? ACCENT : UiStyle.TEXT);
		}
		if (view.offers().size() > shown) {
			UiStyle.scrollbar(graphics, mx + mw + 1, my, shown * ROW_H, shown, view.offers().size(), scroll);
		}
		if (!view.offers().isEmpty()) {
			button(graphics, mouseX, mouseY, mx, y + H - PAD - 14, mw, Component.translatable("gui.jaymoskitchen.fisherman.sell_all"));
		}
		// (Kitchen: no village contest and no water's legend here; those stay in Powers. The tide table stays.)
		int cx = x + marketW() + PAD, cy = y + UiStyle.HEADER, cw = W - marketW() - 2 * PAD;
		Component[] table = tides();
		if (table != null) {
			UiStyle.line(graphics, font, Component.translatable("gui.jaymoskitchen.fisherman.tides"), cx, cy, cw, ACCENT);
			cy += 12;
			int tideLines = UiStyle.wrapped(graphics, font, table[0], cx, cy, cw, 2, UiStyle.LINE, UiStyle.DIM, false);
			if (UiStyle.over(mouseX, mouseY, cx, cy - 12, cw, tideLines * UiStyle.LINE + 12)) {
				UiStyle.hover(graphics, font, Component.translatable("gui.jaymoskitchen.fisherman.tides"), table[1], mouseX, mouseY);
			}
		}
	}

	/**
	 * The fisherfolk's tide table, worked out here from the clock ({@code core.Solar}): the next high water (its hour, today or
	 * tomorrow) and when the next king tide comes, in brief and in full. Null where the sea doesn't answer the Pale Moon.
	 */
	private Component @org.jspecify.annotations.Nullable [] tides() {
		net.minecraft.client.multiplayer.ClientLevel level = minecraft == null ? null : minecraft.level;
		if (level == null || !Solar.tidal(level)) {
			return null;
		}
		long clock = level.getOverworldClockTime();
		long high = Solar.nextHighWater(clock);
		long king = Solar.nextKingTide(clock);
		Component when = high < 0 ? Component.literal("-") : clockTime(high, clock);
		Component kingLine = king < 0 ? Component.translatable("gui.jaymoskitchen.fisherman.tides.no_king")
			: king <= clock ? Component.translatable("gui.jaymoskitchen.fisherman.tides.king_now")
			: Component.translatable("gui.jaymoskitchen.fisherman.tides.king", Math.max(1L, Math.round((king - clock) / (double) Solar.HOME_DAY)));
		Component state = Component.translatable(Solar.springTide(level) ? "gui.jaymoskitchen.fisherman.tides.springs"
			: Solar.homeRange(clock) < 0.8 ? "gui.jaymoskitchen.fisherman.tides.neaps" : "gui.jaymoskitchen.fisherman.tides.middling");
		return new Component[] {
			Component.translatable("gui.jaymoskitchen.fisherman.tides.short", when, kingLine),
			Component.translatable("gui.jaymoskitchen.fisherman.tides.long", when, state, kingLine)};
	}

	/** Home clock time {@code at} as an hour of the day (06:00 at sunrise), today or tomorrow from {@code now}. */
	private static Component clockTime(long at, long now) {
		long ofDay = Math.floorMod(at, Solar.HOME_DAY);
		int minutes = (int) ((ofDay * 1440L / Solar.HOME_DAY + 360L) % 1440L);
		String hour = String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60 / 15 * 15);
		boolean tomorrow = Math.floorDiv(at + 6000L, Solar.HOME_DAY) > Math.floorDiv(now + 6000L, Solar.HOME_DAY);
		return Component.translatable(tomorrow ? "gui.jaymoskitchen.fisherman.tides.tomorrow" : "gui.jaymoskitchen.fisherman.tides.today", hour);
	}

	private void button(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int x, int y, int w, Component label) {
		boolean hover = UiStyle.over(mouseX, mouseY, x, y, w, 14);
		graphics.fill(x, y, x + w, y + 14, hover ? UiStyle.ROW_HOVER : UiStyle.ROW);
		UiStyle.lineCentred(graphics, font, label, x + w / 2, y + 3, w - 6, hover ? ACCENT : UiStyle.TEXT);
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		int mouseX = (int) event.x(), mouseY = (int) event.y();
		int x = left(), y = topY();
		int mx = x + PAD, my = y + UiStyle.HEADER + 12, mw = marketW() - PAD;
		int shown = rowsShown();
		for (int i = 0; i < shown && scroll + i < view.offers().size(); i++) {
			if (UiStyle.over(mouseX, mouseY, mx, my + i * ROW_H, mw, ROW_H - 2)) {
				ClientPlayNetworking.send(new Fishermen.Action(view.villager(), Fishermen.Action.SELL, view.offers().get(scroll + i).slot()));
				return true;
			}
		}
		if (!view.offers().isEmpty() && UiStyle.over(mouseX, mouseY, mx, y + H - PAD - 14, mw, 14)) {
			ClientPlayNetworking.send(new Fishermen.Action(view.villager(), Fishermen.Action.SELL_ALL, 0));
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		scroll = Math.max(0, Math.min(Math.max(0, view.offers().size() - rowsShown()), scroll - (int) Math.signum(scrollY)));
		return true;
	}
}
