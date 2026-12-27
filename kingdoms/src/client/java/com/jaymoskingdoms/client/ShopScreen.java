package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Currency;
import com.jaymoskingdoms.Persuasion;
import com.jaymoskingdoms.ShopWindow;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import org.jspecify.annotations.Nullable;

/**
 * The shop window ({@link ShopWindow}): the shop's name and your purse along the top, tabs for its shelves, what's for sale
 * on the left and what they'll buy on the right, the keeper's words and the three ways to haggle along the bottom. It sits
 * to the right of the screen, so the keeper stays in view beside it.
 *
 * <p>A click buys one and Shift + click as many as you can pay for; anything over a quarter of your purse asks for a second
 * click. The number keys pick a tab. The server does the buying and sends the shop back as it stands.
 */
public final class ShopScreen extends Screen {
	/** The shelves goods are sorted onto, in tab order. */
	private enum Shelf {
		ALL, FOOD, ARMS, WEAR, GOODS
	}

	private static final int WIDTH = 330, HEIGHT = 212, PAD = 8, TAB_H = 14, ROW_H = 22, FOOT = 46, GAP = 6, EDGE = 12;
	/** The share of the window's rows the "for sale" side takes. */
	private static final float SALE_SHARE = 0.58F;
	/** A price over this share of the purse asks for a second click, within this long (ms). */
	private static final int BIG_SHARE = 4;
	private static final long ASK_MS = 4000L;
	/** The world behind, dimmed so the panel reads, the keeper still plain to see. */
	private static final int DIM_WORLD = 0x50000000;

	private final MerchantMenu menu;
	private ShopWindow.Open shop;
	private Shelf shelf = Shelf.ALL;
	private int saleScroll, wantScroll;
	/** The offer waiting for its second click, for how many, and until when (ms). */
	private int askedOffer = -1, askedCount;
	private long askedUntil;

	private ShopScreen(MerchantMenu menu, ShopWindow.Open shop) {
		super(shop.shop());
		this.menu = menu;
		this.shop = shop;
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(ShopWindow.Open.TYPE, (payload, context) -> {
			if (context.player() == null || !(context.player().containerMenu instanceof MerchantMenu menu) || menu.containerId != payload.container()) {
				return;
			}
			menu.setOffers(payload.offers());
			if (context.client().gui.screen() instanceof ShopScreen open && open.menu == menu) {
				open.shop = payload;
			} else {
				context.client().gui.setScreen(new ShopScreen(menu, payload));
			}
		});
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		// (closes the trade menu on the server too, and this screen with it)
		if (this.minecraft.player != null) {
			this.minecraft.player.closeContainer();
		} else {
			super.onClose();
		}
	}

	// ---- where things are -----------------------------------------------------------------------------------------------

	private int w() {
		return Math.min(WIDTH, this.width - 16);
	}

	private int h() {
		return Math.min(HEIGHT, this.height - 16);
	}

	private int left() {
		return Math.max(8, this.width - w() - EDGE);
	}

	private int top() {
		return (this.height - h()) / 2;
	}

	private int listTop() {
		return top() + Ui.HEADER + TAB_H + 14;
	}

	private int rows() {
		return Math.max(1, (top() + h() - FOOT - listTop()) / ROW_H);
	}

	private int saleW() {
		return Math.round((w() - 2 * PAD - GAP) * SALE_SHARE);
	}

	private int wantX() {
		return left() + PAD + saleW() + GAP;
	}

	private int wantW() {
		return w() - 2 * PAD - GAP - saleW();
	}

	// ---- what's on the shelves ------------------------------------------------------------------------------------------

	/** They buy it off you: what you get for it is money. */
	private static boolean wanted(MerchantOffer offer) {
		return Currency.byItem(offer.getResult().getItem()) != null;
	}

	private static Shelf shelfOf(ItemStack stack) {
		if (stack.has(DataComponents.FOOD) || stack.has(DataComponents.CONSUMABLE)) {
			return Shelf.FOOD;
		}
		if (stack.has(DataComponents.WEAPON) || stack.has(DataComponents.TOOL)) {
			return Shelf.ARMS;
		}
		return stack.has(DataComponents.EQUIPPABLE) ? Shelf.WEAR : Shelf.GOODS;
	}

	/** The offers' places in the menu, of one side, on the shelf picked. */
	private List<Integer> listed(boolean wants) {
		List<Integer> out = new ArrayList<>();
		for (int i = 0; i < this.shop.offers().size(); i++) {
			MerchantOffer offer = this.shop.offers().get(i);
			if (wanted(offer) == wants && (wants || this.shelf == Shelf.ALL || shelfOf(offer.getResult()) == this.shelf)) {
				out.add(i);
			}
		}
		return out;
	}

	/** The tabs that have something on them; none when all of it would be on one. */
	private List<Shelf> tabs() {
		List<Shelf> out = new ArrayList<>();
		for (Shelf s : Shelf.values()) {
			for (MerchantOffer offer : this.shop.offers()) {
				if (!wanted(offer) && (s == Shelf.ALL || shelfOf(offer.getResult()) == s)) {
					out.add(s);
					break;
				}
			}
		}
		return out.size() <= 2 ? List.of() : out;
	}

	private static Component shelfName(Shelf s) {
		return Component.translatable("shop.jaymoskingdoms.shelf." + s.name().toLowerCase(java.util.Locale.ROOT));
	}

	private int tabW(int tabs) {
		return Math.min(62, (w() - 2 * PAD - (tabs - 1) * 2) / Math.max(1, tabs));
	}

	/** What {@code cost} is worth of the purse in milli, or 0 when it isn't paid in coin. */
	private static long milli(ItemStack cost) {
		Currency c = Currency.byItem(cost.getItem());
		return c != null && c.money() ? (long)c.base * cost.getCount() : 0L;
	}

	/** How many times over the player could pay {@code cost}: coin from the purse, goods from the pack. */
	private int times(ItemStack cost, @Nullable ItemCost what) {
		if (cost.isEmpty() || what == null) {
			return Integer.MAX_VALUE;
		}
		long worth = milli(cost);
		if (worth > 0L) {
			return (int)Math.min(Integer.MAX_VALUE, this.shop.purse() / worth);
		}
		if (this.minecraft.player == null) {
			return 0;
		}
		Inventory pack = this.minecraft.player.getInventory();
		int have = 0;
		for (int i = 0; i < pack.getContainerSize(); i++) {
			have += what.test(pack.getItem(i)) ? pack.getItem(i).getCount() : 0;
		}
		return have / Math.max(1, cost.getCount());
	}

	private int left(MerchantOffer offer) {
		return Math.max(0, offer.getMaxUses() - offer.getUses());
	}

	/** The most of {@code offer} the player can take now. */
	private int most(MerchantOffer offer) {
		if (offer.isOutOfStock()) {
			return 0;
		}
		int n = Math.min(times(offer.getCostA(), offer.getItemCostA()), times(offer.getCostB(), offer.getItemCostB().orElse(null)));
		return Math.min(ShopWindow.MOST, Math.min(left(offer), n));
	}

	// ---- clicks and keys ------------------------------------------------------------------------------------------------

	private void click() {
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}

	private void pick(Shelf s) {
		this.shelf = s;
		this.saleScroll = 0;
		click();
	}

	/** The offer at the mouse on one side, or -1. */
	private int at(boolean wants, int mx, int my) {
		int x = wants ? wantX() : left() + PAD, width = wants ? wantW() : saleW();
		if (!Ui.over(mx, my, x, listTop(), width, rows() * ROW_H)) {
			return -1;
		}
		List<Integer> list = listed(wants);
		int i = (my - listTop()) / ROW_H + (wants ? this.wantScroll : this.saleScroll);
		return i < list.size() ? list.get(i) : -1;
	}

	private void buy(int index, boolean many) {
		MerchantOffer offer = this.shop.offers().get(index);
		int most = most(offer);
		if (most <= 0) {
			this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VILLAGER_NO, 1.0F));
			return;
		}
		int count = many ? most : 1;
		long price = (milli(offer.getCostA()) + milli(offer.getCostB())) * count;
		boolean again = this.askedOffer == index && this.askedCount == count && Util.getMillis() < this.askedUntil;
		if (price * BIG_SHARE > this.shop.purse() && price > 0L && !again) {
			this.askedOffer = index;
			this.askedCount = count;
			this.askedUntil = Util.getMillis() + ASK_MS;
			click();
			return;
		}
		this.askedOffer = -1;
		click();
		ClientPlayNetworking.send(new ShopWindow.Buy(this.menu.containerId, index, count));
	}

	private int moveW() {
		return (w() - 2 * PAD - 2 * 4) / Persuasion.Move.values().length;
	}

	private int movesTop() {
		return top() + h() - PAD - Ui.BUTTON_H;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int mx = (int)event.x(), my = (int)event.y();
		List<Shelf> tabs = tabs();
		for (int i = 0; i < tabs.size(); i++) {
			if (Ui.over(mx, my, left() + PAD + i * (tabW(tabs.size()) + 2), top() + Ui.HEADER, tabW(tabs.size()), TAB_H)) {
				pick(tabs.get(i));
				return true;
			}
		}
		int offer = at(false, mx, my);
		offer = offer >= 0 ? offer : at(true, mx, my);
		if (offer >= 0) {
			buy(offer, event.hasShiftDown());
			return true;
		}
		for (int i = 0; i < Persuasion.Move.values().length; i++) {
			if ((this.shop.moves() & 1 << i) != 0 && Ui.over(mx, my, left() + PAD + i * (moveW() + 4), movesTop(), moveW(), Ui.BUTTON_H)) {
				click();
				ClientPlayNetworking.send(new ShopWindow.Haggle(this.menu.containerId, i));
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		int step = scrollY > 0 ? -1 : 1;
		if (x >= wantX()) {
			this.wantScroll = Math.clamp(this.wantScroll + step, 0, Math.max(0, listed(true).size() - rows()));
		} else {
			this.saleScroll = Math.clamp(this.saleScroll + step, 0, Math.max(0, listed(false).size() - rows()));
		}
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (this.minecraft.options.keyInventory.matches(event)) {
			onClose();
			return true;
		}
		int tab = event.key() - '1';
		List<Shelf> tabs = tabs();
		if (tab >= 0 && tab < tabs.size()) {
			pick(tabs.get(tab));
			return true;
		}
		return super.keyPressed(event);
	}

	// ---- drawing --------------------------------------------------------------------------------------------------------

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// (no blur: the keeper stays in view beside the window)
		graphics.fill(0, 0, this.width, this.height, DIM_WORLD);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left(), y = top(), w = w();
		Ui.panel(graphics, x, y, w, h(), Ui.GOLD);
		int purseW = Math.min(120, this.font.width(this.shop.purseText()));
		Ui.header(graphics, this.font, x, y, w, null, this.shop.shop(), this.shop.who(), Ui.GOLD, w - purseW - 3 * PAD);
		Ui.lineRight(graphics, this.font, this.shop.purseText(), x + w - PAD, y + 7, purseW, Ui.GOLD);
		Ui.lineRight(graphics, this.font, Component.translatable("shop.jaymoskingdoms.purse"), x + w - PAD, y + 18, purseW + 20, Ui.HINT);

		List<Shelf> tabs = tabs();
		int tabW = tabW(tabs.size());
		for (int i = 0; i < tabs.size(); i++) {
			int tx = x + PAD + i * (tabW + 2), ty = y + Ui.HEADER;
			boolean on = tabs.get(i) == this.shelf;
			graphics.fill(tx, ty, tx + tabW, ty + TAB_H, on ? Ui.ROW_PICKED : Ui.over(mouseX, mouseY, tx, ty, tabW, TAB_H) ? Ui.ROW_HOVER : Ui.ROW_ALT);
			if (on) {
				graphics.fill(tx, ty + TAB_H - 1, tx + tabW, ty + TAB_H, Ui.GOLD);
			}
			Ui.lineCentred(graphics, this.font, Component.literal(i + 1 + " ").append(shelfName(tabs.get(i))), tx + tabW / 2, ty + 3, tabW - 4, on ? Ui.TEXT : Ui.DIM);
		}
		int headY = listTop() - 11;
		graphics.text(this.font, Component.translatable("shop.jaymoskingdoms.for_sale"), x + PAD, headY, Ui.HINT);
		graphics.text(this.font, Component.translatable("shop.jaymoskingdoms.wanted"), wantX(), headY, Ui.HINT);
		side(graphics, false, x + PAD, saleW(), this.saleScroll, mouseX, mouseY);
		side(graphics, true, wantX(), wantW(), this.wantScroll, mouseX, mouseY);

		int footY = y + h() - FOOT;
		Ui.rule(graphics, x + 6, x + w - 6, footY);
		Ui.line(graphics, this.font, Component.translatable("shop.jaymoskingdoms.quote", this.shop.say()), x + PAD, footY + 6, w - 2 * PAD, Ui.TEXT);
		for (Persuasion.Move m : Persuasion.Move.values()) {
			int bx = x + PAD + m.ordinal() * (moveW() + 4), by = movesTop();
			boolean on = (this.shop.moves() & 1 << m.ordinal()) != 0;
			String key = "shop.jaymoskingdoms.move." + m.name().toLowerCase(java.util.Locale.ROOT);
			boolean over = Ui.over(mouseX, mouseY, bx, by, moveW(), Ui.BUTTON_H);
			Ui.button(graphics, this.font, bx, by, moveW(), Ui.BUTTON_H, Component.translatable(key), m == Persuasion.Move.THREATEN ? Ui.BAD : Ui.GOLD, on && over, on);
			if (over) {
				Ui.hover(graphics, this.font, Component.translatable(key), Component.translatable(on ? key + ".tip" : "shop.jaymoskingdoms.move.spent"), mouseX, mouseY);
			}
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		int on = at(false, mouseX, mouseY);
		on = on >= 0 ? on : at(true, mouseX, mouseY);
		if (on >= 0) {
			MerchantOffer offer = this.shop.offers().get(on);
			graphics.setTooltipForNextFrame(this.font, wanted(offer) ? offer.getCostA() : offer.getResult(), mouseX, mouseY);
		}
	}

	/** One side's rows, from {@code scroll} on. */
	private void side(GuiGraphicsExtractor graphics, boolean wants, int x, int width, int scroll, int mouseX, int mouseY) {
		List<Integer> list = listed(wants);
		if (list.isEmpty()) {
			Ui.wrapped(graphics, this.font, Component.translatable(wants ? "shop.jaymoskingdoms.wanted.none" : "shop.jaymoskingdoms.for_sale.none"), x, listTop() + 4, width, 3,
				Ui.LINE + 1, Ui.HINT, true);
			return;
		}
		int rows = rows(), hovered = at(wants, mouseX, mouseY);
		boolean bar = list.size() > rows;
		int room = width - (bar ? 5 : 0);
		for (int i = 0; i < rows && i + scroll < list.size(); i++) {
			row(graphics, list.get(i + scroll), wants, x, listTop() + i * ROW_H, room, i, list.get(i + scroll) == hovered);
		}
		if (bar) {
			Ui.scrollbar(graphics, x + width - 3, listTop(), rows * ROW_H, rows, list.size(), scroll);
		}
	}

	private void row(GuiGraphicsExtractor graphics, int index, boolean wants, int x, int y, int width, int stripe, boolean hover) {
		MerchantOffer offer = this.shop.offers().get(index);
		boolean can = most(offer) > 0;
		Ui.row(graphics, x, y, x + width, y + ROW_H - 1, stripe, hover && can);
		ItemStack goods = wants ? offer.getCostA() : offer.getResult();
		graphics.item(goods, x + 3, y + 2);
		graphics.itemDecorations(this.font, goods, x + 3, y + 2, null);
		// the price, from the right: what's paid (or what they pay you)
		int px = x + width - 2;
		if (wants) {
			px = price(graphics, offer.getResult(), px, y, can ? Ui.GOOD : Ui.HINT);
			if (!offer.getCostB().isEmpty()) {
				px = price(graphics, offer.getCostB(), px, y, can ? Ui.DIM : Ui.HINT);
			}
		} else {
			if (!offer.getCostB().isEmpty()) {
				px = price(graphics, offer.getCostB(), px, y, can ? Ui.TEXT : Ui.HINT);
			}
			int now = offer.getCostA().getCount(), base = offer.getBaseCostA().getCount();
			px = price(graphics, offer.getCostA(), px, y, !can ? Ui.HINT : now < base ? Ui.GOOD : now > base ? Ui.BAD : Ui.TEXT);
		}
		int tx = x + 23, room = px - tx - 3;
		boolean asked = this.askedOffer == index && Util.getMillis() < this.askedUntil;
		Ui.line(graphics, this.font, goods.getHoverName(), tx, y + 2, room, can ? Ui.TEXT : Ui.HINT);
		Component under = asked ? Component.translatable("shop.jaymoskingdoms.again", this.askedCount)
			: offer.isOutOfStock() ? Component.translatable(wants ? "shop.jaymoskingdoms.enough" : "shop.jaymoskingdoms.sold_out")
			: Component.translatable(wants ? "shop.jaymoskingdoms.takes" : "shop.jaymoskingdoms.left", left(offer));
		Ui.line(graphics, this.font, under, tx, y + 12, room, asked ? Ui.GOLD : Ui.HINT);
	}

	/** One part of a price, its right edge at {@code right}: the count and the thing. Where it starts. */
	private int price(GuiGraphicsExtractor graphics, ItemStack what, int right, int y, int color) {
		graphics.item(what, right - 17, y + 2);
		String n = Integer.toString(what.getCount());
		int nx = right - 18 - this.font.width(n);
		graphics.text(this.font, n, nx, y + 7, color);
		return nx - 4;
	}
}
