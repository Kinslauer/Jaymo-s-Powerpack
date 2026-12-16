package com.jaymoskingdoms.client;

import com.jaymoskingdoms.CompanionRoster;
import com.jaymoskingdoms.Followers;
import com.jaymoskingdoms.client.ui.FlatButton;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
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
 */
final class CompanionsScreen extends Screen {
	static final int PANEL_W = 340, PANEL_H = 214, FOOTER = 24, FIG_W = 44, FIG_H = 62;
	static final int HEALTH = 0xFFD84040, LOW = 0xFFFF9020;
	/** An entry older than this (ticks) is from chunks nobody has loaded: shown as last seen. */
	static final long STALE = 200;
	/** The list's most rows on the page. */
	static final int ROWS = 6;

	/** The last roster the server sent, its game time then, and whose packs the page may open. */
	private static List<CompanionRoster.Entry> roster = List.of();
	private static long time;
	private static Set<UUID> gear = Set.of();

	private @Nullable UUID picked;
	/** The first row shown (the list scrolls when there are more than {@link #ROWS}). */
	private int scroll;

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
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			roster = List.of();
			gear = Set.of();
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
		CompanionRoster.Entry e = chosen();
		int x = left(), fy = top() + PANEL_H - FOOTER + 4;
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
	}

	@Override
	public void tick() {
		if (this.minecraft.player != null && this.minecraft.player.tickCount % 40 == 0) {
			ask();
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int lx = RosterLayout.listX(left());
		for (int i = 0; i < ROWS && this.scroll + i < roster.size(); i++) {
			if (Ui.over((int)event.x(), (int)event.y(), lx, listTop() + i * RosterLayout.ROW, RosterLayout.LIST_W, RosterLayout.ROW - 2)) {
				this.picked = roster.get(this.scroll + i).id();
				rebuildWidgets();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int most = Math.max(0, roster.size() - ROWS);
		this.scroll = Mth.clamp(this.scroll - (int)Math.signum(scrollY), 0, most);
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		LocalPlayer me = this.minecraft.player;
		int x = left(), y = top(), w = panelW();
		RosterLayout.frame(graphics, this.font, x, y, w, PANEL_H, this.title, roster.isEmpty() ? null
			: Component.translatable("menu.jaymoskingdoms.companions.count", roster.size()));
		RosterLayout.wells(graphics, x, y, w, wellH());
		int dx = RosterLayout.detailX(x), dw = RosterLayout.detailW(w), dy = RosterLayout.bodyY(y);
		if (roster.isEmpty() || me == null) {
			Ui.line(graphics, this.font, Component.translatable("menu.jaymoskingdoms.companions.none"), dx + 8, dy + 7, dw - 16, Ui.DIM);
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
		int wy = dy + 6 + FIG_H + 8;
		Ui.rule(graphics, dx + 6, dx + dw - 6, wy - 4);
		Ui.line(graphics, this.font, where(me, shown, stale), dx + 8, wy, dw - 16, Ui.TEXT);
		if (stale) {
			Ui.line(graphics, this.font, ago(time - shown.seen()), dx + 8, wy + 12, dw - 16, Ui.DIM);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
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
