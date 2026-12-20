package com.jaymoskingdoms.client;

import com.jaymoskingdoms.CompanionRoster;
import com.jaymoskingdoms.CompanyGroups;
import com.jaymoskingdoms.Followers;
import com.jaymoskingdoms.ScoutReports;
import com.jaymoskingdoms.client.ui.FlatButton;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The H menu's Companions page (Andy's pick e2, after Mebahel's companion roster; ideas only), in the roster shape
 * ({@link RosterLayout}): everyone who goes with you or keeps your orders ({@link CompanionRoster}) down the left with a
 * health bar; on the right the one you point at or picked: their figure when they're near enough to see, health, what
 * they're doing, the order they're under, and where they are in words ("a long way to the north-east", or where and how
 * long ago you last had word of them). Buttons give them orders ({@link FollowersScreen}) when they're near, and open their
 * pack to hand them gear (e4) when MCA's own menu doesn't already. Nothing of this is drawn on the HUD.
 * <p>
 * (Andy's pick c1) For a soldier of your company the card also shows their group, with a button that moves them to the
 * next group (or out), and Let go (pressed twice) to dismiss them. The Groups button under the list turns the page to
 * your company's groups ({@link CompanyGroups}): each down the left with how many are in it and its standing order; on
 * the right the picked one's four standing orders, Add everyone near, Mark route (the surveyor's rod then marks its
 * patrol), a name box to rename it, Clear route and Break up; the last row makes a new group.
 * <p>
 * (Andy's pick c4) Under the card, "Word from the patrol": the newest things your patrols saw ({@link ScoutReports}), what
 * and how far which way from where you stand, and how long ago.
 */
final class CompanionsScreen extends Screen {
	static final int PANEL_W = 340, PANEL_H = 214, FOOTER = 24, FIG_W = 44, FIG_H = 62;
	static final int HEALTH = 0xFFD84040, LOW = 0xFFFF9020;
	/** An entry older than this (ticks) is from chunks nobody has loaded: shown as last seen. */
	static final long STALE = 200;
	/** The list's most rows on the page. */
	static final int ROWS = 6;

	/** Let go waits this long (ticks) for its second press. */
	static final int ARMED = 60;

	/** The last roster the server sent, its game time then, and whose packs the page may open. */
	private static List<CompanionRoster.Entry> roster = List.of();
	private static long time;
	private static Set<UUID> gear = Set.of();
	/** The company's groups the server last sent (null till it does), and whether the page shows them. */
	private static CompanyGroups.@Nullable State company;
	private static boolean groupsView;
	/** What your patrols last saw, newest first ({@link ScoutReports#send}). */
	private static List<ScoutReports.Sighting> words = List.of();

	private @Nullable UUID picked;
	/** The first row shown (the list scrolls when there are more than {@link #ROWS}). */
	private int scroll;
	/** The group picked on the Groups page ("" for the new-group row), and that list's first row. */
	private String pickedGroup = "";
	private int groupScroll;
	/** The Groups page has been shown since it was turned to (the first group is picked to start with). */
	private boolean groupsStarted;
	/** The name box, and what's typed in it (kept through the page's rebuilds). */
	private @Nullable EditBox nameBox;
	private String typed = "";
	/** The name box had the keys at the last frame (a rebuild takes them away: they're given back). */
	private boolean typing;
	/** Let go pressed once for this soldier, till this tick. */
	private @Nullable UUID armedFor;
	private int armedUntil;

	CompanionsScreen() {
		super(Component.translatable("menu.jaymoskingdoms.companions.title"));
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(CompanionRoster.Now.TYPE, (payload, context) -> {
			roster = List.copyOf(payload.entries());
			time = payload.time();
			gear = new HashSet<>(payload.gear());
			if (context.client().gui.screen() instanceof CompanionsScreen s) {
				s.rebuildWidgets();
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(CompanyGroups.State.TYPE, (payload, context) -> {
			boolean changed = !payload.equals(company);
			company = payload;
			if (changed && context.client().gui.screen() instanceof CompanionsScreen s) {
				s.rebuildWidgets();
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(ScoutReports.Words.TYPE, (payload, context) -> words = List.copyOf(payload.words()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			words = List.of();
			roster = List.of();
			gear = Set.of();
			company = null;
			groupsView = false;
		});
	}

	static void open() {
		Minecraft.getInstance().gui.setScreen(new CompanionsScreen());
	}

	private static void ask() {
		if (ClientPlayNetworking.canSend(CompanionRoster.Ask.TYPE)) {
			ClientPlayNetworking.send(new CompanionRoster.Ask());
		}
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

	int[] corner() {
		return new int[] {left(), top()};
	}

	private int listTop() {
		return RosterLayout.bodyY(top()) + 3;
	}

	private int wellH() {
		return PANEL_H - RosterLayout.HEAD - 6 - FOOTER - 4;
	}

	/** The picked one, else the first. */
	private CompanionRoster.@Nullable Entry chosen() {
		for (CompanionRoster.Entry e : roster) {
			if (e.id().equals(this.picked)) {
				return e;
			}
		}
		return roster.isEmpty() ? null : roster.getFirst();
	}

	/** {@code e} as the client sees them, when they're loaded near you. */
	private @Nullable LivingEntity seen(CompanionRoster.@Nullable Entry e) {
		if (e == null || this.minecraft.level == null) {
			return null;
		}
		Entity them = this.minecraft.level.getEntity(e.id());
		return them instanceof LivingEntity l && l.isAlive() ? l : null;
	}

	@Override
	protected void init() {
		ask();
		boolean typing = this.typing;
		this.nameBox = null;
		int x = left(), fy = top() + PANEL_H - FOOTER + 4;
		if (hasCompany()) {
			addRenderableWidget(FlatButton.builder(Component.translatable(groupsView ? "menu.jaymoskingdoms.company_groups.back" : "menu.jaymoskingdoms.company_groups.open"),
				b -> {
					groupsView = !groupsView;
					this.armedFor = null;
					this.groupsStarted = false;
					rebuildWidgets();
				}).bounds(RosterLayout.listX(x), fy, RosterLayout.LIST_W, 16)
				.tooltip(Ui.tipOf(Component.translatable(groupsView ? "menu.jaymoskingdoms.company_groups.back.desc" : "menu.jaymoskingdoms.company_groups.open.desc"))).build());
		} else {
			groupsView = false;
		}
		if (groupsView) {
			initGroups(fy, typing);
			return;
		}
		CompanionRoster.Entry e = chosen();
		int bx = RosterLayout.detailX(x) + 8;
		LivingEntity them = seen(e);
		if (e != null && them != null) {
			addRenderableWidget(FlatButton.builder(Component.translatable("menu.jaymoskingdoms.companions.orders"), b -> FollowersScreen.open(them))
				.bounds(bx, fy, 80, 16).tooltip(Ui.tipOf(Component.translatable("menu.jaymoskingdoms.companions.orders.desc"))).build());
			bx += 84;
		}
		if (e != null && gear.contains(e.id())) {
			UUID id = e.id();
			addRenderableWidget(FlatButton.builder(Component.translatable("menu.jaymoskingdoms.companions.gear"), b -> ClientPlayNetworking.send(new CompanionRoster.Gear(id)))
				.bounds(bx, fy, 80, 16).tooltip(Ui.tipOf(Component.translatable("menu.jaymoskingdoms.companions.gear.desc"))).build());
		}
		String in = e == null || company == null ? null : company.members().get(e.id());
		if (e != null && in != null && ClientPlayNetworking.canSend(CompanyGroups.Act.TYPE)) {
			// a soldier of your company: their group (each press, the next; after the last, none), and Let go
			UUID id = e.id();
			int dx = RosterLayout.detailX(x), dw = RosterLayout.detailW(panelW()), dy = RosterLayout.bodyY(top());
			FlatButton group = addRenderableWidget(FlatButton.builder(Component.translatable("menu.jaymoskingdoms.company_groups.in",
				in.isEmpty() ? Component.translatable("menu.jaymoskingdoms.company_groups.no_group") : Component.literal(in)), b -> {
					String next = nextGroup(in);
					act(next.isEmpty() ? CompanyGroups.OUT : CompanyGroups.JOIN, next, "", id, -1);
				}).bounds(dx + 8, dy + 112, dw - 16, 16)
				.tooltip(Ui.tipOf(Component.translatable(company.groups().isEmpty() ? "menu.jaymoskingdoms.company_groups.in.none_made"
					: "menu.jaymoskingdoms.company_groups.in.desc"))).build());
			group.active = them != null && !company.groups().isEmpty();
			boolean armed = id.equals(this.armedFor);
			FlatButton letGo = addRenderableWidget(FlatButton.builder(Component.translatable(armed ? "menu.jaymoskingdoms.company_groups.let_go.sure"
				: "menu.jaymoskingdoms.company_groups.let_go"), b -> {
					if (id.equals(this.armedFor)) {
						this.armedFor = null;
						act(CompanyGroups.DISMISS, "", "", id, -1);
					} else {
						this.armedFor = id;
						this.armedUntil = tickNow() + ARMED;
						rebuildWidgets();
					}
				}).bounds(dx + 8, dy + 132, 100, 16)
				.tooltip(Ui.tipOf(Component.translatable("menu.jaymoskingdoms.company_groups.let_go.desc"))).build());
			if (armed) {
				letGo.accent(Ui.BAD);
			}
			letGo.active = them != null;
		}
	}

	/** The Groups page's buttons: the picked group's orders and acts, or the new group's name box. */
	private void initGroups(int fy, boolean typing) {
		CompanyGroups.State st = company;
		if (st == null || !ClientPlayNetworking.canSend(CompanyGroups.Act.TYPE)) {
			return;
		}
		int dx = RosterLayout.detailX(left()), dw = RosterLayout.detailW(panelW()), dy = RosterLayout.bodyY(top());
		if (!this.groupsStarted) {
			this.groupsStarted = true;
			if (pickedView() == null && !st.groups().isEmpty()) {
				this.pickedGroup = st.groups().getFirst().name();
				this.typed = this.pickedGroup;
			}
		}
		CompanyGroups.View g = pickedView();
		if (g == null) {
			// the new-group row: a name, then Make group
			if (st.groups().size() >= CompanyGroups.MOST) {
				return;
			}
			this.nameBox = nameBox(dx + 8, dy + 44, dw - 16, typing);
			addRenderableWidget(FlatButton.builder(Component.translatable("menu.jaymoskingdoms.company_groups.make"), b -> make())
				.bounds(dx + 8, dy + 66, 100, 16).tooltip(Ui.tipOf(Component.translatable("menu.jaymoskingdoms.company_groups.make.desc",
					CompanyGroups.MOST))).build());
			return;
		}
		String name = g.name();
		int bw = (dw - 20) / 2;
		for (int i = 0; i < CompanyGroups.ORDERS.length; i++) {
			int order = CompanyGroups.ORDERS[i];
			FlatButton b = addRenderableWidget(FlatButton.builder(Component.translatable(CompanyGroups.orderKey(order)),
				button -> act(CompanyGroups.ORDER, name, "", CompanyGroups.NOBODY, order))
				.bounds(dx + 8 + (i % 2) * (bw + 4), dy + 58 + (i / 2) * 18, bw, 16)
				.tooltip(Ui.tipOf(Component.translatable(CompanyGroups.orderKey(order) + ".desc"))).build());
			if (order == g.order()) {
				b.accent(Ui.GOLD);
			}
		}
		addRenderableWidget(FlatButton.builder(Component.translatable("menu.jaymoskingdoms.company_groups.add_near"),
			b -> act(CompanyGroups.JOIN_NEAR, name, "", CompanyGroups.NOBODY, -1))
			.bounds(dx + 8, dy + 98, bw, 16).tooltip(Ui.tipOf(Component.translatable("menu.jaymoskingdoms.company_groups.add_near.desc"))).build());
		addRenderableWidget(FlatButton.builder(Component.translatable("menu.jaymoskingdoms.company_groups.mark_route"),
			b -> act(CompanyGroups.PICK, name, "", CompanyGroups.NOBODY, -1))
			.bounds(dx + 12 + bw, dy + 98, bw, 16).tooltip(Ui.tipOf(Component.translatable("menu.jaymoskingdoms.company_groups.mark_route.desc"))).build());
		this.nameBox = nameBox(dx + 8, dy + 118, dw - 16 - 68, typing);
		addRenderableWidget(FlatButton.builder(Component.translatable("menu.jaymoskingdoms.company_groups.rename"), b -> rename())
			.bounds(dx + dw - 8 - 64, dy + 118, 64, 16).tooltip(Ui.tipOf(Component.translatable("menu.jaymoskingdoms.company_groups.rename.desc"))).build());
		int bx = dx + 8;
		if (g.route() > 0) {
			addRenderableWidget(FlatButton.builder(Component.translatable("menu.jaymoskingdoms.company_groups.clear_route"),
				b -> act(CompanyGroups.CLEAR_ROUTE, name, "", CompanyGroups.NOBODY, -1))
				.bounds(bx, fy, 80, 16).tooltip(Ui.tipOf(Component.translatable("menu.jaymoskingdoms.company_groups.clear_route.desc"))).build());
			bx += 84;
		}
		addRenderableWidget(FlatButton.builder(Component.translatable("menu.jaymoskingdoms.company_groups.break"),
			b -> act(CompanyGroups.BREAK, name, "", CompanyGroups.NOBODY, -1))
			.bounds(bx, fy, 80, 16).tooltip(Ui.tipOf(Component.translatable("menu.jaymoskingdoms.company_groups.break.desc"))).build());
	}

	/** The name box, holding what was typed, and focused again if it was before the page rebuilt. */
	private EditBox nameBox(int bx, int by, int bw, boolean typing) {
		EditBox box = new EditBox(this.font, bx, by, bw, 16, Component.translatable("menu.jaymoskingdoms.company_groups.name"));
		box.setMaxLength(CompanyGroups.NAME_MOST);
		box.setHint(Component.translatable("menu.jaymoskingdoms.company_groups.name_hint"));
		box.setValue(this.typed);
		box.setResponder(t -> this.typed = t);
		addRenderableWidget(box);
		if (typing) {
			setFocused(box);
		}
		return box;
	}

	private void make() {
		if (!this.typed.isBlank()) {
			// (the new group is picked once the server has it)
			this.pickedGroup = this.typed.trim().replaceAll("\\s+", " ");
			act(CompanyGroups.MAKE, "", this.typed, CompanyGroups.NOBODY, -1);
			this.typed = this.pickedGroup;
		}
	}

	private void rename() {
		CompanyGroups.View g = pickedView();
		if (g != null && !this.typed.isBlank()) {
			this.pickedGroup = this.typed.trim().replaceAll("\\s+", " ");
			act(CompanyGroups.RENAME, g.name(), this.typed, CompanyGroups.NOBODY, -1);
			this.typed = this.pickedGroup;
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (this.nameBox != null && getFocused() == this.nameBox && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			if (pickedView() == null) {
				make();
			} else {
				rename();
			}
			return true;
		}
		return super.keyPressed(event);
	}

	private static void act(int what, String group, String text, UUID soldier, int order) {
		if (ClientPlayNetworking.canSend(CompanyGroups.Act.TYPE)) {
			ClientPlayNetworking.send(new CompanyGroups.Act(what, group, text, soldier, order));
		}
	}

	/** Whether the server keeps a company for you (made groups, or soldiers signed on): the Groups button shows. */
	private static boolean hasCompany() {
		return company != null && ClientPlayNetworking.canSend(CompanyGroups.Act.TYPE) && (!company.groups().isEmpty() || !company.members().isEmpty());
	}

	/** The group after {@code in} in the list, or "" (none) after the last. */
	private static String nextGroup(String in) {
		List<CompanyGroups.View> groups = company == null ? List.of() : company.groups();
		for (int i = 0; i < groups.size(); i++) {
			if (groups.get(i).name().equals(in)) {
				return i + 1 < groups.size() ? groups.get(i + 1).name() : "";
			}
		}
		return groups.isEmpty() ? "" : groups.getFirst().name();
	}

	/** The picked group on the Groups page; null for the new-group row (or when none is left). */
	private CompanyGroups.@Nullable View pickedView() {
		if (company == null) {
			return null;
		}
		for (CompanyGroups.View g : company.groups()) {
			if (g.name().equals(this.pickedGroup)) {
				return g;
			}
		}
		return null;
	}

	/** The Groups page's rows: each group, then the new-group row while there's room (shown as null). */
	private static List<CompanyGroups.@Nullable View> groupRows() {
		List<CompanyGroups.@Nullable View> rows = new java.util.ArrayList<>(company == null ? List.of() : company.groups());
		if (rows.size() < CompanyGroups.MOST) {
			rows.add(null);
		}
		return rows;
	}

	private int tickNow() {
		return this.minecraft.player == null ? 0 : this.minecraft.player.tickCount;
	}

	@Override
	public void tick() {
		if (this.minecraft.player != null && this.minecraft.player.tickCount % 40 == 0) {
			ask();
		}
		if (this.armedFor != null && tickNow() >= this.armedUntil) {
			// Let go wasn't pressed again in time: back to one press
			this.armedFor = null;
			rebuildWidgets();
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int lx = RosterLayout.listX(left());
		if (groupsView) {
			List<CompanyGroups.@Nullable View> rows = groupRows();
			for (int i = 0; i < ROWS && this.groupScroll + i < rows.size(); i++) {
				if (Ui.over((int)event.x(), (int)event.y(), lx, listTop() + i * RosterLayout.ROW, RosterLayout.LIST_W, RosterLayout.ROW - 2)) {
					CompanyGroups.View g = rows.get(this.groupScroll + i);
					this.pickedGroup = g == null ? "" : g.name();
					this.typed = g == null ? "" : g.name();
					rebuildWidgets();
					return true;
				}
			}
			return super.mouseClicked(event, doubleClick);
		}
		for (int i = 0; i < ROWS && this.scroll + i < roster.size(); i++) {
			if (Ui.over((int)event.x(), (int)event.y(), lx, listTop() + i * RosterLayout.ROW, RosterLayout.LIST_W, RosterLayout.ROW - 2)) {
				this.picked = roster.get(this.scroll + i).id();
				this.armedFor = null;
				rebuildWidgets();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (groupsView) {
			this.groupScroll = Mth.clamp(this.groupScroll - (int)Math.signum(scrollY), 0, Math.max(0, groupRows().size() - ROWS));
			return true;
		}
		int most = Math.max(0, roster.size() - ROWS);
		this.scroll = Mth.clamp(this.scroll - (int)Math.signum(scrollY), 0, most);
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		this.typing = this.nameBox != null && getFocused() == this.nameBox;
		if (groupsView) {
			extractGroups(graphics, mouseX, mouseY);
			super.extractRenderState(graphics, mouseX, mouseY, a);
			return;
		}
		LocalPlayer me = this.minecraft.player;
		int x = left(), y = top(), w = panelW();
		RosterLayout.frame(graphics, this.font, x, y, w, PANEL_H, this.title, roster.isEmpty() ? null
			: Component.translatable("menu.jaymoskingdoms.companions.count", roster.size()));
		RosterLayout.wells(graphics, x, y, w, wellH());
		int dx = RosterLayout.detailX(x), dw = RosterLayout.detailW(w), dy = RosterLayout.bodyY(y);
		if (roster.isEmpty() || me == null) {
			Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.companions.none"), dx + 8, dy + 7, dw - 16, Ui.DIM);
			if (me != null) {
				words(graphics, me, dx + 8, dy + 24, dw - 16, dy + wellH() - 2);
			}
			super.extractRenderState(graphics, mouseX, mouseY, a);
			return;
		}
		this.scroll = Mth.clamp(this.scroll, 0, Math.max(0, roster.size() - ROWS));
		int lx = RosterLayout.listX(x);
		CompanionRoster.Entry shown = null;
		for (int i = 0; i < ROWS && this.scroll + i < roster.size(); i++) {
			CompanionRoster.Entry e = roster.get(this.scroll + i);
			int ry = listTop() + i * RosterLayout.ROW;
			boolean over = Ui.over(mouseX, mouseY, lx, ry, RosterLayout.LIST_W, RosterLayout.ROW - 2);
			boolean pick = e.id().equals(this.picked) || this.picked == null && i == 0 && this.scroll == 0;
			RosterLayout.row(graphics, lx, ry, i, pick, over);
			Ui.line(graphics, this.font, Component.literal(e.name()), lx + 6, ry + 3, RosterLayout.LIST_W - 12, e.doing().equals("downed") ? LOW : Ui.TEXT);
			float share = share(e);
			Ui.bar(graphics, lx + 6, ry + 14, RosterLayout.LIST_W - 12, 3, share, share < 0.3F ? LOW : HEALTH);
			if (over) {
				shown = e;
			}
		}
		if (shown == null) {
			shown = chosen();
		}
		if (shown == null) {
			super.extractRenderState(graphics, mouseX, mouseY, a);
			return;
		}
		// the card: their figure (when near enough to see), name, health, what they're doing, their order, where
		LivingEntity them = seen(shown);
		Ui.well(graphics, dx + 6, dy + 6, FIG_W, FIG_H);
		if (them != null) {
			InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, dx + 7, dy + 7, dx + 6 + FIG_W - 1, dy + 6 + FIG_H - 1, 26, 0.0625F, mouseX, mouseY, them);
		} else {
			Ui.line(graphics, this.font, Component.literal("?"), dx + 6 + FIG_W / 2 - 2, dy + 6 + FIG_H / 2 - 4, 8, Ui.DIM);
		}
		int cx = dx + 6 + FIG_W + 8, cw = dw - FIG_W - 20;
		Ui.line(graphics, this.font, Component.literal(shown.name()), cx, dy + 8, cw, Ui.GOLD);
		float share = share(shown);
		Ui.bar(graphics, cx, dy + 20, cw, 4, share, share < 0.3F ? LOW : HEALTH);
		Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.companions.health", Mth.ceil(shown.health()), Mth.ceil(shown.max())), cx, dy + 27, cw, Ui.DIM);
		boolean stale = time - shown.seen() > STALE;
		Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.companions." + (stale ? "was" : "is"),
			Component.translatable("menu.jaymoskingdoms.companions.doing." + shown.doing())), cx, dy + 40, cw, Ui.TEXT);
		Ui.line(graphics, this.font, shown.order() < 0 ? Component.translatable("menu.jaymoskingdoms.companions.no_order")
			: Component.translatable("menu.jaymoskingdoms.companions.order", Component.translatable("gui.jaymoskingdoms.followers.order." + shown.order())),
			cx, dy + 52, cw, Ui.TEXT);
		String in = company == null ? null : company.members().get(shown.id());
		if (in != null) {
			// (a soldier of your company) their group
			Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.company_groups.card", in.isEmpty()
				? Component.translatable("menu.jaymoskingdoms.company_groups.no_group") : Component.literal(in)), cx, dy + 64, cw, Ui.DIM);
		}
		int wy = dy + 6 + FIG_H + 8;
		Ui.rule(graphics, dx + 6, dx + dw - 6, wy - 4);
		Ui.line(graphics, this.font, where(me, shown, stale), dx + 8, wy, dw - 16, Ui.TEXT);
		if (stale) {
			Ui.line(graphics, this.font, ago(time - shown.seen()), dx + 8, wy + 12, dw - 16, Ui.DIM);
		}
		words(graphics, me, dx + 8, wy + (stale ? 30 : 18), dw - 16, dy + wellH() - 2);
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	/**
	 * "Word from the patrol": the newest sightings, as many as fit above {@code bottom}: what, how far which way from you,
	 * and how long ago. Nothing when there's no word.
	 */
	private void words(GuiGraphicsExtractor graphics, LocalPlayer me, int x, int y, int w, int bottom) {
		if (words.isEmpty() || y + 21 > bottom) {
			return;
		}
		Ui.rule(graphics, x - 2, x + w + 2, y - 4);
		Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.scout_reports.title"), x, y, w, Ui.GOLD);
		y += 11;
		String here = me.level().dimension().identifier().toString();
		long now = me.level().getGameTime();
		for (ScoutReports.Sighting s : words) {
			if (y + 9 > bottom) {
				break;
			}
			Component when = wordAgo(now - s.time());
			int whenW = Math.min(w / 3, this.font.width(when.getString()));
			Ui.line(graphics, this.font, ScoutReports.word(s, here, me.getX(), me.getZ(), 0), x, y, w - whenW - 6, Ui.TEXT);
			Ui.lineRight(graphics, this.font, when, x + w, y, whenW, Ui.DIM);
			y += 11;
		}
	}

	/** How long ago a sighting was, short: just now, hours or days. */
	static Component wordAgo(long ticks) {
		if (ticks >= 24000) {
			return Component.translatable("menu.jaymoskingdoms.scout_reports.ago.days", ticks / 24000);
		}
		if (ticks >= 1000) {
			return Component.translatable("menu.jaymoskingdoms.scout_reports.ago.hours", ticks / 1000);
		}
		return Component.translatable("menu.jaymoskingdoms.scout_reports.ago.moments");
	}

	/** The Groups page: the groups down the left, the picked one's standing order, members and route on the right. */
	private void extractGroups(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int x = left(), y = top(), w = panelW();
		int made = company == null ? 0 : company.groups().size();
		RosterLayout.frame(graphics, this.font, x, y, w, PANEL_H, Component.translatable("menu.jaymoskingdoms.company_groups.title"),
			Component.translatable("menu.jaymoskingdoms.company_groups.count", made, CompanyGroups.MOST));
		RosterLayout.wells(graphics, x, y, w, wellH());
		List<CompanyGroups.@Nullable View> rows = groupRows();
		this.groupScroll = Mth.clamp(this.groupScroll, 0, Math.max(0, rows.size() - ROWS));
		int lx = RosterLayout.listX(x);
		CompanyGroups.View picked = pickedView();
		for (int i = 0; i < ROWS && this.groupScroll + i < rows.size(); i++) {
			CompanyGroups.View g = rows.get(this.groupScroll + i);
			int ry = listTop() + i * RosterLayout.ROW;
			boolean over = Ui.over(mouseX, mouseY, lx, ry, RosterLayout.LIST_W, RosterLayout.ROW - 2);
			RosterLayout.row(graphics, lx, ry, i, g == picked, over);
			if (g == null) {
				Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.company_groups.new"), lx + 6, ry + 7, RosterLayout.LIST_W - 12, Ui.GOLD);
				continue;
			}
			Ui.line(graphics, this.font, Component.literal(g.name()), lx + 6, ry + 3, RosterLayout.LIST_W - 12, Ui.TEXT);
			Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.company_groups.row", g.members(), Component.translatable(CompanyGroups.orderKey(g.order()))),
				lx + 6, ry + 13, RosterLayout.LIST_W - 12, Ui.DIM);
		}
		int dx = RosterLayout.detailX(x), dw = RosterLayout.detailW(w), dy = RosterLayout.bodyY(y);
		if (picked == null) {
			Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.company_groups.new_title"), dx + 8, dy + 8, dw - 16, Ui.GOLD);
			if (made >= CompanyGroups.MOST) {
				Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.company_groups.full", CompanyGroups.MOST), dx + 8, dy + 22, dw - 16, Ui.DIM);
			} else {
				Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.company_groups.new_hint"), dx + 8, dy + 22, dw - 16, Ui.DIM);
				Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.company_groups.new_hint2"), dx + 8, dy + 32, dw - 16, Ui.DIM);
			}
			return;
		}
		Ui.line(graphics, this.font, Component.literal(picked.name()), dx + 8, dy + 8, dw - 16, Ui.GOLD);
		Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.company_groups.members", picked.members()), dx + 8, dy + 20, dw - 16, Ui.DIM);
		boolean marking = company != null && picked.name().equals(company.picked());
		Component route = picked.route() >= 2 ? Component.translatable("menu.jaymoskingdoms.company_groups.route", picked.route())
			: picked.route() == 1 ? Component.translatable("menu.jaymoskingdoms.company_groups.route_one")
			: Component.translatable("menu.jaymoskingdoms.company_groups.no_route");
		Ui.line(graphics, this.font, marking ? Component.translatable("menu.jaymoskingdoms.company_groups.marking", route) : route, dx + 8, dy + 32, dw - 16, Ui.DIM);
		Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.company_groups.standing", Component.translatable(CompanyGroups.orderKey(picked.order()))),
			dx + 8, dy + 46, dw - 16, Ui.TEXT);
	}

	private static float share(CompanionRoster.Entry e) {
		return e.max() <= 0.0F ? 0.0F : Mth.clamp(e.health() / e.max(), 0.0F, 1.0F);
	}

	/**
	 * Where {@code e} is, in words: how far and which way from you ("a long way to the north-east"), or which world they're
	 * in; for one you have no fresh word of, the same said of the place you last saw them.
	 */
	static Component where(LocalPlayer me, CompanionRoster.Entry e, boolean stale) {
		String prefix = "menu.jaymoskingdoms.companions." + (stale ? "last_" : "");
		String here = me.level().dimension().identifier().toString();
		if (!e.dim().equals(here)) {
			String path = e.dim().substring(e.dim().indexOf(':') + 1);
			Component world = switch (path) {
				case "overworld", "the_nether", "the_end" -> Component.translatable("hud.jaymoskingdoms.party.dim." + path);
				default -> Component.literal(path.replace('_', ' '));
			};
			return Component.translatable(prefix + "elsewhere", world);
		}
		double ddx = e.x() + 0.5 - me.getX(), ddz = e.z() + 0.5 - me.getZ();
		double far = Math.sqrt(ddx * ddx + ddz * ddz);
		if (far < 12) {
			return Component.translatable(prefix + "beside");
		}
		String band = far < 48 ? "near" : far < 200 ? "off" : far < 800 ? "far" : "very_far";
		// north is -z; the angle runs clockwise from north
		double angle = Math.toDegrees(Math.atan2(ddx, -ddz));
		String[] points = {"north", "north_east", "east", "south_east", "south", "south_west", "west", "north_west"};
		String point = points[Math.floorMod((int)Math.round(angle / 45.0), 8)];
		return Component.translatable(prefix + "away", Component.translatable("menu.jaymoskingdoms.companions.band." + band),
			Component.translatable("menu.jaymoskingdoms.companions.point." + point));
	}

	/** How long ago, in game time: a little while, hours or days. */
	static Component ago(long ticks) {
		if (ticks >= 24000) {
			return Component.translatable("menu.jaymoskingdoms.companions.ago.days", ticks / 24000);
		}
		if (ticks >= 1000) {
			// a game day is 24 in-world hours: 1000 ticks each
			return Component.translatable("menu.jaymoskingdoms.companions.ago.hours", ticks / 1000);
		}
		return Component.translatable("menu.jaymoskingdoms.companions.ago.moments");
	}
}
