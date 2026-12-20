package com.jaymoskingdoms.client;

import com.jaymoskingdoms.DiplomacyNet;
import com.jaymoskingdoms.MenuNet;
import com.jaymoskingdoms.Patron;
import com.jaymoskingdoms.Rank;
import com.jaymoskingdoms.Reputation;
import com.jaymoskingdoms.WalledTowns;
import com.jaymoskingdoms.client.ui.FlatButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import com.jaymoskingdoms.Patrons;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.649) The character menu's Faction tab (Jaymo's Powers' menu, {@link MenuCompat}): the realm you are sworn to, its
 * kind and overlord, your rank in it and how far your standing is from the next, its people and treasury, your patron,
 * and on the right how it stands with the realms it keeps relations with. Asks the server when it opens
 * ({@link MenuNet}); until the answer comes it says so. (Andy's pick w1) Also what you do in a realm without a command:
 * pay into its treasury from your purse, join its war party while a war of its side is under way, and leave it (or
 * forswear a horde) with a second click; and on the right, besides the relations, what the factions you know think of
 * you and your realm's wars (warm-up or under way, time, score, any peace offer). (Andy's pick p4) And, when your realm
 * has one, its growth: the ladder of its tiers with the one it stands on marked, and what the next still needs.
 */
final class FactionScreen extends Screen {
	static final int PANEL_W = 320, PANEL_H = 236, HEADER = 34, ROW = 12, RELATION_ROW = 13, FRONT_ROW = 24, RUNG = 12, NEED_ROW = 16;
	/** The left column's width (the rest is the relations). */
	static final int LEFT_W = 170;
	static final int ALLIED = Ui.GOOD, RIVAL = 0xFFE0C04A, WAR = Ui.BAD;
	/** What the right column shows: the realm's relations, what others think of you, the realm's wars, its growth. */
	static final int RELATIONS = 0, NAMES = 1, WARS = 2, GROWTH = 3;
	private static final String[] VIEWS = {"relations", "names", "wars", "growth"};
	/** The view buttons' height and the gap under a row of them. */
	static final int VIEW_H = 12, VIEW_GAP = 2;
	/** A second click on Leave counts within this long (ms). */
	static final long SURE_MS = 3000L;

	/** The last answer (kept for the Map tab's pins too). */
	static MenuNet.@Nullable Info info;
	/** The right column's view, kept while the game runs. */
	private static int view = RELATIONS;

	private EditBox amount;
	private Button withdraw;
	private Button leave;
	private Button join;
	private final Button[] pay = new Button[MenuNet.DEPOSITS.length];
	private final Button[] views = new Button[VIEWS.length];
	private long armedLeave = -1L;
	/** The answer the buttons' hovers were last written for (they're written again only when a new one comes). */
	private MenuNet.@Nullable Info tipped;
	/** The lang key Leave's label shows now. */
	private String leaveKey = "menu.jaymoskingdoms.faction.leave";
	/** Whether the view buttons are laid out with Growth among them (two rows) or without it (one row); null: not yet. */
	private @Nullable Boolean viewsGrowth;

	FactionScreen() {
		super(Component.translatable("menu.jaymoskingdoms.faction.title"));
	}

	/** Asks the server for the faction and the settlements you know. */
	static void ask() {
		if (ClientPlayNetworking.canSend(MenuNet.Ask.TYPE)) {
			ClientPlayNetworking.send(new MenuNet.Ask());
		}
	}

	private static void act(int action, int amount) {
		if (ClientPlayNetworking.canSend(MenuNet.Act.TYPE)) {
			ClientPlayNetworking.send(new MenuNet.Act(action, amount));
		}
	}

	@Override
	protected void init() {
		ask();
		int lw = leftW();
		int wx = left() + 10, wy = top() + PANEL_H - 24;
		this.amount = new EditBox(this.font, wx, wy, 52, 16, Component.translatable("menu.jaymoskingdoms.faction.withdraw.hint"));
		this.amount.setMaxLength(6);
		this.amount.setHint(Component.translatable("menu.jaymoskingdoms.faction.withdraw.hint"));
		addRenderableWidget(this.amount);
		this.withdraw = FlatButton.builder(Component.translatable("menu.jaymoskingdoms.faction.withdraw"), b -> {
			// (digits only; anything else typed is dropped, and an empty box asks for the whole day's allowance)
			String text = this.amount.getValue().replaceAll("[^0-9]", "");
			int silver = text.isEmpty() ? 0 : Integer.parseInt(text);
			ClientPlayNetworking.send(new MenuNet.Withdraw(silver));
			this.amount.setValue("");
		}).bounds(wx + 56, wy, lw - 56, 16).build();
		addRenderableWidget(this.withdraw);
		// paying into the treasury: a few amounts, from the coin you carry
		int py = top() + PANEL_H - 44, labelW = 36;
		int bw = (lw - labelW - 2 * (MenuNet.DEPOSITS.length - 1)) / MenuNet.DEPOSITS.length;
		for (int k = 0; k < MenuNet.DEPOSITS.length; k++) {
			int silver = MenuNet.DEPOSITS[k];
			this.pay[k] = FlatButton.builder(Component.literal(Integer.toString(silver)), b -> act(MenuNet.DEPOSIT, silver))
				.bounds(wx + labelW + k * (bw + 2), py, bw, 16).build();
			addRenderableWidget(this.pay[k]);
		}
		// joining the war party, and leaving (a second click to be sure)
		int jy = top() + PANEL_H - 64, hw = (lw - 4) / 2;
		this.join = FlatButton.builder(Component.translatable("menu.jaymoskingdoms.faction.join_war"), b -> act(MenuNet.JOIN_WAR, 0))
			.bounds(wx, jy, hw, 16).build();
		this.join.setTooltip(Ui.tipOf(Component.translatable("menu.jaymoskingdoms.faction.join_war"), Component.translatable("menu.jaymoskingdoms.faction.join_war.tip")));
		addRenderableWidget(this.join);
		this.leave = FlatButton.builder(Component.translatable("menu.jaymoskingdoms.faction.leave"), b -> leave()).bounds(wx + hw + 4, jy, lw - hw - 4, 16).build();
		addRenderableWidget(this.leave);
		// (new buttons: their labels and hovers are written afresh)
		this.leaveKey = "menu.jaymoskingdoms.faction.leave";
		this.tipped = null;
		// the right column's views (laid out in layoutViews, once it's known whether Growth is among them)
		for (int v = 0; v < VIEWS.length; v++) {
			int vv = v;
			this.views[v] = FlatButton.builder(Component.translatable("menu.jaymoskingdoms.faction.view." + VIEWS[v]), b -> view = vv)
				.bounds(rightX(), top() + HEADER + 2, 20, VIEW_H).build();
			this.views[v].setTooltip(Ui.tipOf(Component.translatable("menu.jaymoskingdoms.faction.view." + VIEWS[v] + ".tip")));
			addRenderableWidget(this.views[v]);
		}
		this.viewsGrowth = null;
		layoutViews(false);
	}

	/** Whether the Growth view is offered: your realm has a tier to show. */
	private static boolean hasGrowth(MenuNet.@Nullable Info i) {
		return i != null && i.sworn() && !i.ladder().isEmpty();
	}

	/**
	 * The view buttons: Realms, Name and Wars in one row; with Growth too, two rows of two (four in a row would cut their
	 * labels). Only when that changes.
	 */
	private void layoutViews(boolean growth) {
		if (this.viewsGrowth != null && this.viewsGrowth == growth) {
			return;
		}
		this.viewsGrowth = growth;
		int rx = rightX(), rw = rightW(), vy = top() + HEADER + 2;
		int perRow = growth ? 2 : VIEWS.length - 1, vw = (rw - VIEW_GAP * (perRow - 1)) / perRow;
		for (int v = 0; v < VIEWS.length; v++) {
			Button b = this.views[v];
			b.visible = growth || v != GROWTH;
			b.setPosition(rx + v % perRow * (vw + VIEW_GAP), vy + v / perRow * (VIEW_H + VIEW_GAP));
			b.setWidth(vw);
		}
	}

	private void leave() {
		long now = Util.getMillis();
		if (this.armedLeave >= 0L && now - this.armedLeave < SURE_MS) {
			this.armedLeave = -1L;
			act(MenuNet.LEAVE, 0);
			return;
		}
		this.armedLeave = now;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int panelW() {
		return Math.min(PANEL_W, this.width - 40 - MenuCompat.SIDE);
	}

	private int left() {
		return MenuCompat.centre(this.width, panelW());
	}

	private int top() {
		return Math.max(4 + MenuCompat.STRIP, (this.height - PANEL_H) / 2);
	}

	private int leftW() {
		return Math.min(LEFT_W, panelW() / 2 + 10) - 16;
	}

	private int rightX() {
		return left() + leftW() + 26;
	}

	private int rightW() {
		return left() + panelW() - 10 - rightX();
	}

	int[] corner() {
		return new int[] {left(), top()};
	}

	private int row(GuiGraphicsExtractor graphics, int x, int y, int w, Component label, Component value, int color) {
		int labelW = Math.min(this.font.width(label), w / 2);
		Ui.line(graphics, this.font, label, x, y, labelW, Ui.DIM);
		Ui.lineRight(graphics, this.font, value, x + w, y, w - labelW - 6, color);
		return y + ROW;
	}

	private static int relationColor(String relation) {
		return switch (relation) {
			case "allied" -> ALLIED;
			case "rival" -> RIVAL;
			case "war" -> WAR;
			default -> Ui.DIM;
		};
	}

	/** Your reputation with a faction in words, as {@code /kingdom reputation} put it: its word and the number. */
	private static Component repute(int rep) {
		return Component.translatable("menu.jaymoskingdoms.faction.repute", Component.translatable("reputation.jaymoskingdoms." + Reputation.word(rep)), rep);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		LocalPlayer player = this.minecraft.player;
		int x = left(), y = top(), w = panelW();
		MenuNet.Info i = info;
		boolean sworn = i != null && i.sworn();
		// a lord's control to draw on the treasury (the server holds the daily cap and asks again with the allowance)
		boolean lord = sworn && i.rank().equals(Rank.LORD.key());
		this.amount.visible = lord;
		this.withdraw.visible = lord;
		this.withdraw.active = lord && i.allowance() > 0;
		if (lord) {
			this.withdraw.setTooltip(Ui.tipOf(Component.translatable("menu.jaymoskingdoms.faction.withdraw.tip", i.allowance())));
		}
		for (Button b : this.pay) {
			b.visible = sworn;
		}
		this.join.visible = i != null && i.canJoin();
		boolean oath = i != null && !i.sworn() && !i.oath().isEmpty();
		this.leave.visible = sworn || oath;
		if (i != null && i != this.tipped) {
			this.tipped = i;
			for (int k = 0; k < this.pay.length; k++) {
				this.pay[k].setTooltip(Ui.tipOf(Component.translatable("menu.jaymoskingdoms.faction.pay.tip", MenuNet.DEPOSITS[k], i.name(), i.purse())));
			}
			this.leave.setTooltip(Ui.tipOf(Component.translatable(oath ? "menu.jaymoskingdoms.faction.forswear.tip" : "menu.jaymoskingdoms.faction.leave.tip",
				oath ? i.oath() : i.name())));
		}
		if (this.armedLeave >= 0L && Util.getMillis() - this.armedLeave >= SURE_MS) {
			this.armedLeave = -1L;
		}
		String leaveKey = this.armedLeave >= 0L ? "menu.jaymoskingdoms.faction.leave_sure" : oath ? "menu.jaymoskingdoms.faction.forswear" : "menu.jaymoskingdoms.faction.leave";
		if (!leaveKey.equals(this.leaveKey)) {
			this.leaveKey = leaveKey;
			this.leave.setMessage(Component.translatable(leaveKey));
		}
		boolean growth = hasGrowth(i);
		layoutViews(growth);
		// (a Growth view left open when the realm no longer has one shows its relations)
		int shown = view == GROWTH && !growth ? RELATIONS : view;
		for (int v = 0; v < this.views.length; v++) {
			this.views[v].active = v != shown;
		}
		int accent = sworn ? 0xFF000000 | i.color() : Ui.GOLD;
		Ui.window(graphics, x, y, w, PANEL_H);
		graphics.item(new ItemStack(Items.BELL), x + 8, y + 8);
		Component name = i == null ? this.title : i.sworn() ? Component.literal(i.name()) : Component.translatable("menu.jaymoskingdoms.faction.unsworn");
		Ui.line(graphics, this.font, name, x + 28, y + 7, w - 36, accent);
		Component sub = i == null ? Component.translatable("menu.jaymoskingdoms.faction.asking")
			: !i.sworn() ? Component.translatable("menu.jaymoskingdoms.faction.unsworn_sub")
			: i.overlord().isEmpty() ? Component.translatable(i.kind())
			: Component.translatable("menu.jaymoskingdoms.faction.vassal", Component.translatable(i.kind()), i.overlord());
		Ui.line(graphics, this.font, sub, x + 28, y + 18, w - 36, Ui.DIM);
		Ui.rule(graphics, x + 6, x + w - 6, y + HEADER - 4);
		int lw = leftW();
		int lx = x + 10, ly = y + HEADER + 4;
		if (sworn) {
			ly = row(graphics, lx, ly, lw, Component.translatable("menu.jaymoskingdoms.faction.rank"), Component.translatable(i.rank()), Ui.GOLD);
			if (i.next() > 0) {
				ly = row(graphics, lx, ly, lw, Component.translatable("menu.jaymoskingdoms.faction.standing"),
					Component.translatable("menu.jaymoskingdoms.faction.of", i.standing(), i.next()), Ui.TEXT);
				Ui.bar(graphics, lx, ly - 2, lw, 3, Math.min(1.0F, i.standing() / (float)i.next()), Ui.GOLD);
				ly += 4;
			} else {
				ly = row(graphics, lx, ly, lw, Component.translatable("menu.jaymoskingdoms.faction.standing"), Component.literal(Integer.toString(i.standing())),
					Ui.TEXT);
			}
			ly = row(graphics, lx, ly, lw, Component.translatable("menu.jaymoskingdoms.faction.members"), Component.literal(Integer.toString(i.members())), Ui.TEXT);
			ly = row(graphics, lx, ly, lw, Component.translatable("menu.jaymoskingdoms.faction.people"), Component.literal(Integer.toString(i.population())),
				Ui.TEXT);
			ly = row(graphics, lx, ly, lw, Component.translatable("menu.jaymoskingdoms.faction.treasury"),
				Component.translatable("menu.jaymoskingdoms.faction.emeralds", i.treasury()), Ui.TEXT);
			// (the server sends your own realm first among the names)
			if (!i.names().isEmpty() && i.names().get(0).name().equals(i.name())) {
				int rep = i.names().get(0).reputation();
				ly = row(graphics, lx, ly, lw, Component.translatable("menu.jaymoskingdoms.faction.your_name"), repute(rep), rep < 0 ? Ui.BAD : Ui.TEXT);
			}
		}
		if (player != null) {
			Patron patron = Patrons.of(player);
			ly = row(graphics, lx, ly + 4, lw, Component.translatable("menu.jaymoskingdoms.faction.patron"),
				patron == null ? Component.translatable("menu.jaymoskingdoms.faction.no_patron") : Component.translatable("patron.jaymoskingdoms." + patron.key),
				patron == null ? Ui.DIM : Ui.TEXT);
		}
		if (i != null) {
			row(graphics, lx, ly, lw, Component.translatable("menu.jaymoskingdoms.faction.purse"), i.purse(), Ui.TEXT);
		}
		if (sworn) {
			Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.faction.pay"), lx, y + PANEL_H - 40, 34, Ui.DIM);
		}
		// the right column: relations, names, or wars
		int rx = rightX(), rw = rightW(), ry = y + HEADER + 18 + (growth ? VIEW_H + VIEW_GAP : 0);
		graphics.fill(rx - 8, y + HEADER, rx - 7, y + PANEL_H - 8, Ui.ROW);
		boolean empty;
		if (shown == GROWTH) {
			empty = false;
			drawGrowth(graphics, i, rx, ry, rw, y + PANEL_H - 6);
		} else if (shown == NAMES) {
			empty = i == null || i.names().isEmpty();
			drawNames(graphics, i, rx, ry, rw, y + PANEL_H - 6);
		} else if (shown == WARS) {
			empty = i == null || i.fronts().isEmpty();
			drawFronts(graphics, i, rx, ry, rw, y + PANEL_H - 6);
		} else {
			empty = i == null || !i.sworn() || i.ties().isEmpty();
			drawTies(graphics, i, rx, ry, rw, y + PANEL_H - 6);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		// (Andy's menu picks, 2026-12-03) how to join a realm is the hover box over its name; why there are no relations
		// over the empty list
		if (i != null && !i.sworn() && Ui.over(mouseX, mouseY, x, y, w, HEADER - 4)) {
			Ui.hover(graphics, this.font, name, Component.translatable("menu.jaymoskingdoms.faction.how"), mouseX, mouseY);
		} else if (shown == RELATIONS && empty && Ui.over(mouseX, mouseY, rx, ry - 2, rw, 24)) {
			Ui.hover(graphics, this.font, Component.translatable("menu.jaymoskingdoms.faction.relations"),
				Component.translatable("menu.jaymoskingdoms.faction.no_relations"), mouseX, mouseY);
		}
	}

	private void drawTies(GuiGraphicsExtractor graphics, MenuNet.@Nullable Info i, int rx, int ry, int rw, int bottom) {
		if (i == null || !i.sworn() || i.ties().isEmpty()) {
			Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.faction.no_relations.short"), rx, ry, rw, Ui.DIM);
			return;
		}
		int n = 0;
		for (MenuNet.Tie t : i.ties()) {
			if (ry + RELATION_ROW > bottom) {
				break;
			}
			Ui.row(graphics, rx - 2, ry - 2, rx + rw, ry + RELATION_ROW - 3, n++, false);
			graphics.fill(rx, ry + 1, rx + 5, ry + 6, 0xFF000000 | t.color());
			Component rel = Component.translatable("relation.jaymoskingdoms." + t.relation());
			int relW = this.font.width(rel);
			Ui.line(graphics, this.font, Component.literal(t.name()), rx + 8, ry, rw - relW - 12, Ui.TEXT);
			graphics.text(this.font, rel, rx + rw - relW - 1, ry, relationColor(t.relation()), false);
			ry += RELATION_ROW;
		}
	}

	private void drawNames(GuiGraphicsExtractor graphics, MenuNet.@Nullable Info i, int rx, int ry, int rw, int bottom) {
		if (i == null || i.names().isEmpty()) {
			Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.faction.no_names"), rx, ry, rw, Ui.DIM);
			return;
		}
		int n = 0;
		for (MenuNet.Name k : i.names()) {
			if (ry + RELATION_ROW > bottom) {
				break;
			}
			Ui.row(graphics, rx - 2, ry - 2, rx + rw, ry + RELATION_ROW - 3, n++, false);
			graphics.fill(rx, ry + 1, rx + 5, ry + 6, 0xFF000000 | k.color());
			Component rep = repute(k.reputation());
			int repW = Math.min(this.font.width(rep), rw / 2);
			Ui.line(graphics, this.font, Component.literal(k.name()), rx + 8, ry, rw - repW - 12, Ui.TEXT);
			Ui.lineRight(graphics, this.font, rep, rx + rw - 1, ry, repW, k.reputation() < 0 ? Ui.BAD : k.reputation() >= 100 ? Ui.GOOD : Ui.DIM);
			ry += RELATION_ROW;
		}
	}

	private void drawFronts(GuiGraphicsExtractor graphics, MenuNet.@Nullable Info i, int rx, int ry, int rw, int bottom) {
		if (i == null || i.fronts().isEmpty()) {
			Ui.line(graphics, this.font, Component.translatable(i != null && i.sworn() ? "menu.jaymoskingdoms.faction.no_wars" : "menu.jaymoskingdoms.faction.no_wars.unsworn"),
				rx, ry, rw, Ui.DIM);
			return;
		}
		int n = 0;
		for (MenuNet.Front f : i.fronts()) {
			if (ry + FRONT_ROW > bottom) {
				break;
			}
			Ui.row(graphics, rx - 2, ry - 2, rx + rw, ry + FRONT_ROW - 3, n++, false);
			graphics.fill(rx, ry + 1, rx + 5, ry + 6, 0xFF000000 | f.color());
			Component state = Component.translatable(f.active() ? "menu.jaymoskingdoms.faction.war.under_way" : "menu.jaymoskingdoms.faction.war.warmup");
			int stateW = this.font.width(state);
			Ui.line(graphics, this.font, Component.literal(f.enemy()), rx + 8, ry, rw - stateW - 12, Ui.TEXT);
			graphics.text(this.font, state, rx + rw - stateW - 1, ry, f.active() ? WAR : RIVAL, false);
			Component detail = f.offer() == DiplomacyNet.THEIR_OFFER ? Component.translatable("menu.jaymoskingdoms.faction.war.their_offer")
				: f.offer() == DiplomacyNet.OUR_OFFER ? Component.translatable("menu.jaymoskingdoms.faction.war.our_offer")
				: f.active() ? Component.translatable("menu.jaymoskingdoms.faction.war.score", f.minutes(), f.ours(), f.theirs())
				: Component.translatable("menu.jaymoskingdoms.faction.war.begins", f.minutes());
			Ui.line(graphics, this.font, detail, rx + 8, ry + 10, rw - 10, f.offer() == DiplomacyNet.THEIR_OFFER ? Ui.GOOD : Ui.DIM);
			ry += FRONT_ROW;
		}
	}

	/**
	 * (Andy's pick p4) Your realm's growth: its ladder of tiers, the top one first, the one it stands on marked; then what
	 * the next tier still needs, each as it has it against what the tier asks; or that its walling is off, or that it is
	 * at its height. A settlement with no ladder sent shows its tier's name only.
	 */
	private void drawGrowth(GuiGraphicsExtractor graphics, MenuNet.@Nullable Info i, int rx, int ry, int rw, int bottom) {
		if (i == null || i.ladder().isEmpty()) {
			return;
		}
		if (i.rungs() <= 0) {
			row(graphics, rx, ry, rw, Component.translatable("menu.jaymoskingdoms.faction.growth.tier"), Component.translatable(i.ladder() + i.tier()), Ui.GOLD);
			return;
		}
		for (int n = i.rungs(); n >= 1; n--) {
			if (ry + RUNG > bottom) {
				return;
			}
			boolean here = n == i.tier(), past = n < i.tier();
			Ui.row(graphics, rx - 2, ry - 2, rx + rw, ry + RUNG - 3, n, here);
			int mark = here ? Ui.GOLD : past ? Ui.GOOD : Ui.DIM;
			if (here || past) {
				graphics.fill(rx, ry + 1, rx + 5, ry + 6, mark);
			} else {
				graphics.fill(rx, ry + 1, rx + 5, ry + 2, mark);
				graphics.fill(rx, ry + 5, rx + 5, ry + 6, mark);
				graphics.fill(rx, ry + 2, rx + 1, ry + 5, mark);
				graphics.fill(rx + 4, ry + 2, rx + 5, ry + 5, mark);
			}
			Component name = Component.translatable(i.ladder() + n);
			if (here) {
				Component now = Component.translatable("menu.jaymoskingdoms.faction.growth.now");
				int nowW = this.font.width(now);
				Ui.line(graphics, this.font, name, rx + 8, ry, rw - nowW - 12, Ui.GOLD);
				graphics.text(this.font, now, rx + rw - nowW - 1, ry, Ui.GOLD, false);
			} else {
				Ui.line(graphics, this.font, name, rx + 8, ry, rw - 10, past ? Ui.TEXT : Ui.DIM);
			}
			ry += RUNG;
		}
		WalledTowns.Needs needs = i.needs();
		if (needs == null) {
			return;
		}
		Ui.rule(graphics, rx, rx + rw, ry + 1);
		ry += 6;
		if (needs.top()) {
			wrapped(graphics, Component.translatable("menu.jaymoskingdoms.faction.growth.top"), rx, ry, rw, bottom, Ui.GOOD);
			return;
		}
		if (needs.off()) {
			ry = wrapped(graphics, Component.translatable("menu.jaymoskingdoms.faction.growth.off"), rx, ry, rw, bottom, Ui.BAD);
			wrapped(graphics, Component.translatable("menu.jaymoskingdoms.faction.growth.off_how"), rx, ry + 2, rw, bottom, Ui.DIM);
			return;
		}
		Component next = Component.translatable("menu.jaymoskingdoms.faction.growth.next", Component.translatable(i.ladder() + (needs.tier() + 1)));
		Ui.line(graphics, this.font, next, rx, ry, rw, Ui.GOLD);
		ry += ROW;
		ry = need(graphics, rx, ry, rw, bottom, "folk", needs.folk(), needs.folkNeeded());
		ry = need(graphics, rx, ry, rw, bottom, "buildings", needs.buildings(), needs.buildingsNeeded());
		ry = need(graphics, rx, ry, rw, bottom, "stone", needs.stone(), needs.stoneNeeded());
		// (a realm with no wall yet has no ring to close)
		if (needs.tier() >= 2 && ry + ROW <= bottom) {
			ry = row(graphics, rx, ry, rw, Component.translatable("menu.jaymoskingdoms.faction.growth.wall"),
				Component.translatable(needs.wall() ? "menu.jaymoskingdoms.faction.growth.done" : "menu.jaymoskingdoms.faction.growth.not_yet"),
				needs.wall() ? Ui.GOOD : Ui.BAD);
		}
		if (needs.ready()) {
			wrapped(graphics, Component.translatable("menu.jaymoskingdoms.faction.growth.ready"), rx, ry + 2, rw, bottom, Ui.GOOD);
		}
	}

	/** One need of the next tier: its name, what the realm has of it against what the tier asks, and a bar under them. */
	private int need(GuiGraphicsExtractor graphics, int rx, int ry, int rw, int bottom, String what, int have, int asked) {
		if (ry + NEED_ROW > bottom) {
			return ry;
		}
		boolean met = have >= asked;
		row(graphics, rx, ry, rw, Component.translatable("menu.jaymoskingdoms.faction.growth." + what),
			Component.translatable("menu.jaymoskingdoms.faction.of", have, asked), met ? Ui.GOOD : Ui.TEXT);
		Ui.bar(graphics, rx, ry + ROW - 2, rw, 3, asked <= 0 ? 1.0F : have / (float)asked, met ? Ui.GOOD : Ui.GOLD);
		return ry + NEED_ROW;
	}

	/** {@code text} wrapped to {@code rw}, as many lines as fit above {@code bottom}; where the next line would start. */
	private int wrapped(GuiGraphicsExtractor graphics, Component text, int rx, int ry, int rw, int bottom, int color) {
		List<FormattedCharSequence> lines = this.font.split(text, rw);
		for (FormattedCharSequence seq : lines) {
			if (ry + this.font.lineHeight > bottom) {
				break;
			}
			graphics.text(this.font, seq, rx, ry, color, false);
			ry += this.font.lineHeight;
		}
		return ry;
	}
}
