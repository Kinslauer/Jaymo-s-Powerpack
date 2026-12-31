package com.jaymospowers.client.menu;

import com.jaymospowers.api.Power;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.client.PowerScreen;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.client.wounds.NonLethalSetting;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Names;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.zfighter.ZFighterPower;
import com.jaymospowers.power.zfighter.ZFighterState;
import com.jaymospowers.stamina.Feathers;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The character menu's first page ({@link MenuTabs}), all on one page (Andy's Character page picks c1-c7, 2026-12-31):
 * across the top your name in the title lettering, who you are under it (heritage, class, career, title) and your level
 * with its own bar on the right; under that you in a box with what you wear down both sides and a shadow under your feet,
 * then the Power, Body, Attributes, Resistances and Record panels, in two columns when the window is wide and one when it
 * isn't; and along the bottom one line of switches on the left (Knockout, Darkvision, where your weapons sit) and page
 * links on the right as buttons (Show my papers, Your hair, Reincarnate). Every panel takes the menu look's frame, and the
 * only colour is in the bars, the HUD body block's. Jaymo's Kingdoms adds to the header, the attributes and the record when
 * it is loaded. The body scrolls with the wheel when the window is too small for all of it.
 *
 * <p>Andy's menu picks (2026-12-03): the page shows names and the one number you need; what each thing is, what it
 * does and how to change it sit in hover boxes ({@link UiStyle#hover}): over a row, a bar, the power, a worn item.
 */
public class CharacterScreen extends Screen {
	/** The most the page is wide, the figure box's widest and least height, the header's height, a gap, a list row's height. */
	static final int MAX_W = 760, FIG_W = 200, FIG_MIN_H = 148, HEADER_H = 30, GAP = 4, ROW = 11;
	/** A worn-gear well's size and step down the box's sides, a Body row's height, a bottom-line row's height. */
	static final int WELL = 18, WELL_STEP = 22, BAR_ROW = 12, FOOT_ROW = 20;
	/** The page is in three columns (you, then two of panels) from this wide, in two from {@link #TWO_W}, else one. */
	static final int THREE_W = 480, TWO_W = 280;
	/** The bars' colours: the HUD body block's (pick c5), and experience in the look's green-teal. */
	static final int HEALTH = UiStyle.BAD, ARMOUR = UiStyle.DIM, FOOD = UiStyle.GOLD, WIND = UiStyle.TEXT, XP = UiStyle.GOOD, MASTERY = UiStyle.GOLD;

	/**
	 * A line of a list: a label and a value, a heading (label only), or one with a bar (the value its words, share 0-1);
	 * {@code tip} is its hover box's text, if it has one.
	 */
	private record Row(Component label, @Nullable Component value, float share, int color, @Nullable Component tip) {
		static Row of(Component label, Component value) {
			return new Row(label, value, -1.0F, PowerScreen.COLOR_TEXT, null);
		}

		static Row of(Component label, Component value, @Nullable Component tip) {
			return new Row(label, value, -1.0F, PowerScreen.COLOR_TEXT, tip);
		}

		static Row heading(Component label) {
			return new Row(label, null, -1.0F, PowerScreen.COLOR_GOLD, null);
		}
	}

	/** A bar of the Body panel: its label, its words, share 0-1, colour and hover text. */
	private record Meter(Component label, Component value, float share, int color, @Nullable Component tip) {
	}

	/** A button on the bottom line: a switch (left) or a page link (right), and where its label comes from. */
	private record Foot(Button button, Supplier<@Nullable Component> label, boolean link) {
	}

	/**
	 * How far down the body the player has scrolled, and the most it could go last frame. Only what is drawn is held to the
	 * page's height: the page grows and shrinks as rows come and go (a stamina row, another mod's rows missing for a frame),
	 * and cutting the scroll itself down then threw the player back to the top (Andy: "the panel up to top falls out
	 * often").
	 */
	private int scroll, maxScroll;
	/** The bottom line's buttons, which of the switches and links they are (to build them again when that changes), and its height. */
	private final List<Foot> foot = new ArrayList<>();
	private String footKey = "";
	private int footH = FOOT_ROW;
	/** What the mouse points at this frame: its hover box's title and text (null: nothing), or a worn item. */
	private @Nullable Component hoverTitle;
	private final List<Component> hoverText = new ArrayList<>();
	private ItemStack hoverStack = ItemStack.EMPTY;
	/** The mouse this frame, and the part of the page it can point into (a hover box only for what shows there). */
	private int mouseX, mouseY, viewTop, viewBottom;

	/** The H menu's raised window (the Map page's too). */
	static void frame(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
		UiStyle.window(graphics, x, y, w, h);
	}

	/** The H menu's sunken area. */
	static void recess(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
		UiStyle.recess(graphics, x, y, w, h);
	}

	public CharacterScreen() {
		super(Component.translatable("menu.jaymospowers.tab.character"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		// the record reads the game's stats, which the server only sends when asked
		if (this.minecraft.getConnection() != null) {
			this.minecraft.getConnection().send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.REQUEST_STATS));
		}
		this.foot.clear();
		Button knockout = FlatButton.builder(NonLethalSetting.label(), b -> {
			NonLethalSetting.flip();
			NonLethalSetting.refresh(b);
		}).bounds(0, 0, 60, 16).build();
		NonLethalSetting.refresh(knockout);
		this.foot.add(new Foot(addRenderableWidget(knockout), NonLethalSetting::label, false));
		// the other switches (Kingdoms' Darkvision, where your weapons sit), then the page links
		for (MenuTabs.CharacterButton extra : MenuTabs.characterButtons()) {
			if (!shown(extra)) {
				continue;
			}
			Supplier<@Nullable Component> label = () -> safe(extra.label());
			Button button = FlatButton.builder(label(label), b -> {
				extra.press().run();
				b.setMessage(label(label));
			}).bounds(0, 0, 60, 16).build();
			this.foot.add(new Foot(addRenderableWidget(button), label, false));
		}
		for (var link : MenuTabs.characterLinks()) {
			Supplier<@Nullable Component> label = () -> safe(link.getKey());
			if (label.get() == null) {
				continue;
			}
			Button button = FlatButton.builder(label(label), b -> {
				try {
					link.getValue().run();
				} catch (RuntimeException | LinkageError e) {
					// another mod's page failed to open: stay on this one
				}
			}).bounds(0, 0, 60, 16).build();
			this.foot.add(new Foot(addRenderableWidget(button), label, true));
		}
		this.footKey = footKey();
		layoutFoot();
	}

	@Override
	public void tick() {
		super.tick();
		// a switch or a link that comes or goes (Reincarnate while you can choose it) builds the line again; the rest only
		// follow their labels (a switch the server answers a tick later)
		if (!footKey().equals(this.footKey)) {
			rebuildWidgets();
			return;
		}
		layoutFoot();
	}

	private static boolean shown(MenuTabs.CharacterButton button) {
		try {
			return button.shown().getAsBoolean();
		} catch (RuntimeException | LinkageError e) {
			return false;
		}
	}

	private static @Nullable Component safe(Supplier<Component> label) {
		try {
			return label.get();
		} catch (RuntimeException | LinkageError e) {
			return null;
		}
	}

	private static Component label(Supplier<@Nullable Component> label) {
		Component got = label.get();
		return got == null ? Component.empty() : got;
	}

	/** Which switches are shown and which links have a label now, as one word to compare. */
	private static String footKey() {
		StringBuilder key = new StringBuilder();
		for (MenuTabs.CharacterButton extra : MenuTabs.characterButtons()) {
			key.append(shown(extra) ? '1' : '0');
		}
		key.append('|');
		for (var link : MenuTabs.characterLinks()) {
			key.append(safe(link.getKey()) == null ? '0' : '1');
		}
		return key.toString();
	}

	/**
	 * Lays the bottom line out (Andy's pick c7): each button as wide as its label, in rows across the page; in a row the
	 * switches sit from the left and the links from the right, and a row that is full starts the next one up.
	 */
	private void layoutFoot() {
		int pw = pageW(), x = left();
		List<List<Foot>> rows = new ArrayList<>();
		List<Foot> row = new ArrayList<>();
		int used = 0;
		for (Foot f : this.foot) {
			Component label = label(f.label());
			if (!f.button().getMessage().equals(label)) {
				f.button().setMessage(label);
			}
			int w = Math.min(pw, Math.max(56, this.font.width(label) + 14));
			f.button().setWidth(w);
			if (!row.isEmpty() && used + 4 + w > pw) {
				rows.add(row);
				row = new ArrayList<>();
				used = 0;
			}
			used += (row.isEmpty() ? 0 : 4) + w;
			row.add(f);
		}
		if (!row.isEmpty()) {
			rows.add(row);
		}
		this.footH = Math.max(1, rows.size()) * FOOT_ROW;
		int top = bottom() - this.footH;
		for (int r = 0; r < rows.size(); r++) {
			int by = top + r * FOOT_ROW + (FOOT_ROW - 16);
			int lx = x, rx = x + pw;
			for (Foot f : rows.get(r)) {
				if (!f.link()) {
					f.button().setPosition(lx, by);
					lx += f.button().getWidth() + 4;
				}
			}
			List<Foot> links = rows.get(r).stream().filter(Foot::link).toList();
			for (int i = links.size() - 1; i >= 0; i--) {
				Button b = links.get(i).button();
				rx -= b.getWidth();
				b.setPosition(rx, by);
				rx -= 4;
			}
		}
	}

	private int pageW() {
		return Math.min(MAX_W, this.width - MenuTabs.SIDE - 20);
	}

	private int left() {
		return MenuTabs.centreX(this.width, pageW() + 12) + 6;
	}

	private int top() {
		return Math.max(MenuTabs.ROOM, 6) + 6;
	}

	/** The window's inside bottom edge. */
	private int bottom() {
		return this.height - 6 - 6;
	}

	/** The page's top-left corner, where the menu's tabs hang. */
	int[] corner() {
		return new int[] {left(), top()};
	}

	private static Component t(String key, Object... args) {
		return Component.translatable("menu.jaymospowers.character." + key, args);
	}

	/** The hover text of {@code key} ({@code menu.jaymospowers.character.<key>.tip}). */
	private static Component tip(String key, Object... args) {
		return t(key + ".tip", args);
	}

	/** Points the hover box at {@code title} with {@code text}, if the mouse is in {@code x, y, w, h} (and in the page's view). */
	private void point(int x, int y, int w, int h, Component title, @Nullable Component... text) {
		if (UiStyle.over(this.mouseX, this.mouseY, x, y, w, h) && this.mouseY >= this.viewTop && this.mouseY < this.viewBottom) {
			this.hoverTitle = title;
			this.hoverText.clear();
			for (Component part : text) {
				if (part != null) {
					this.hoverText.add(part);
				}
			}
		}
	}

	private static Component num(int value) {
		return Component.literal(Integer.toString(value));
	}

	private static Component of(int value, int max) {
		return t("of", value, max);
	}

	private static float share(float value, float max) {
		return max <= 0.0F ? 0.0F : Mth.clamp(value / max, 0.0F, 1.0F);
	}

	/** Who you are, one line: the values of the header's rows (heritage, class, career, title) between dots. */
	private static Component identity() {
		net.minecraft.network.chat.MutableComponent out = Component.empty();
		boolean first = true;
		for (Component[] r : MenuTabs.characterRows("header")) {
			if (r.length >= 2) {
				if (!first) {
					out.append(" · ");
				}
				out.append(r[1]);
				first = false;
			}
		}
		return out;
	}

	/** The rows another mod gives {@code panel}: each {label}, {label, value} or {label, value, hover text}. */
	private static List<Row> rows(String panel) {
		List<Row> rows = new ArrayList<>();
		for (Component[] r : MenuTabs.characterRows(panel)) {
			if (r.length == 1) {
				rows.add(Row.heading(r[0]));
			} else if (r.length >= 2) {
				rows.add(Row.of(r[0], r[1], r.length >= 3 ? r[2] : null));
			}
		}
		return rows;
	}

	private List<Row> attributes(LocalPlayer player) {
		List<Row> rows = new ArrayList<>();
		rows.add(Row.of(t("max_health"), num(Mth.ceil(player.getMaxHealth())), tip("max_health")));
		rows.add(Row.of(t("damage"), Component.literal(String.format("%.1f", player.getAttributeValue(Attributes.ATTACK_DAMAGE))), tip("damage")));
		rows.add(Row.of(t("speed"), Component.literal(String.format("%.0f%%", player.getAttributeValue(Attributes.MOVEMENT_SPEED) / 0.1 * 100.0)),
			tip("speed")));
		rows.add(Row.of(t("luck"), Component.literal(String.format("%.0f", player.getAttributeValue(Attributes.LUCK))), tip("luck")));
		rows.addAll(rows("attributes"));
		return rows;
	}

	private List<Row> resistances(LocalPlayer player) {
		List<Row> rows = new ArrayList<>();
		// vanilla's armour rule: what the armour and its toughness take off a blow
		double armour = player.getArmorValue(), toughness = player.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
		double blows = Math.min(20.0, Math.max(armour / 5.0, armour - 4.0 / (2.0 + toughness / 4.0))) / 25.0;
		rows.add(new Row(t("blows"), Component.literal(Math.round(blows * 100.0) + "%"), (float)blows * 4.0F / 3.0F, ARMOUR,
			tip("blows", (int)Math.round(armour), String.format("%.1f", toughness))));
		double knock = player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
		rows.add(new Row(t("knockback"), Component.literal(Math.round(knock * 100.0) + "%"), (float)knock, ARMOUR, tip("knockback")));
		rows.addAll(rows("resistances"));
		return rows;
	}

	private List<Row> record(LocalPlayer player) {
		List<Row> rows = new ArrayList<>();
		var stats = player.getStats();
		rows.add(Row.of(t("felled"), num(stats.getValue(Stats.CUSTOM.get(Stats.MOB_KILLS))), tip("felled")));
		rows.add(Row.of(t("fallen"), num(stats.getValue(Stats.CUSTOM.get(Stats.DEATHS))), tip("fallen")));
		rows.add(Row.of(t("days"), num(stats.getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) / 24000), tip("days")));
		// what keeps part of the wind bar from you (how much shows; what would give it back is in the hover box)
		Feathers.View stamina = Feathers.view(player);
		if (stamina.heat() > 0) {
			rows.add(Row.of(t("stamina.heat"), t("stamina.less", stamina.heat()), t("stamina.heat.fix")));
		}
		if (stamina.water() > 0) {
			rows.add(Row.of(t("stamina.water"), t("stamina.less", stamina.water()), t("stamina.water.fix")));
		}
		if (stamina.hunger() > 0) {
			rows.add(Row.of(t("stamina.hunger"), t("stamina.less", stamina.hunger()), t("stamina.hunger.fix")));
		}
		if (stamina.wounds() > 0) {
			rows.add(Row.of(t("stamina.wounds"), t("stamina.less", stamina.wounds()), t("stamina.wounds.fix")));
		}
		if (stamina.cold()) {
			rows.add(Row.of(t("stamina.cold"), t("stamina.slow"), t("stamina.cold.fix")));
		}
		rows.addAll(rows("record"));
		return rows;
	}

	/**
	 * The Body panel's bars, the HUD body block's words and colours (picks c4, c5): health, armour, food, wind; vanilla
	 * experience when the top shows the character level instead (pick c3); then the reserves a power or magic keeps (a Z
	 * Fighter's ki, Kingdoms' mana).
	 */
	private static List<Meter> body(LocalPlayer player, boolean xpRow) {
		List<Meter> out = new ArrayList<>();
		Feathers.View stamina = Feathers.view(player);
		out.add(new Meter(t("health"), of(Mth.ceil(player.getHealth()), Mth.ceil(player.getMaxHealth())), share(player.getHealth(), player.getMaxHealth()),
			HEALTH, tip("health")));
		out.add(new Meter(t("armour"), num(player.getArmorValue()), share(player.getArmorValue(), 20.0F), ARMOUR, tip("armour")));
		out.add(new Meter(t("hunger"), of(player.getFoodData().getFoodLevel(), 20), share(player.getFoodData().getFoodLevel(), 20.0F), FOOD,
			tip("hunger")));
		out.add(new Meter(t("stamina"), of(stamina.feathers(), stamina.cap()), share(stamina.feathers(), stamina.cap()), WIND, tip("stamina")));
		if (xpRow) {
			int needed = player.getXpNeededForNextLevel();
			out.add(new Meter(t("experience"), t("level", player.experienceLevel), player.experienceProgress, XP,
				tip("experience", needed - Mth.floor(player.experienceProgress * needed))));
		}
		if (Powers.has(player, ZFighterPower.INSTANCE)) {
			ZFighterState ki = ZFighterPower.state(player);
			out.add(new Meter(t("ki"), of(ki.ki(), ki.maxKi()), share(ki.ki(), Math.max(1, ki.maxKi())), 0xFF000000 | ZFighterPower.INSTANCE.color(), tip("ki")));
		}
		for (Object[] r : MenuTabs.bars()) {
			out.add(new Meter((Component)r[0], (Component)r[1], (Float)r[2], (Integer)r[3], r.length >= 5 && r[4] instanceof Component tip ? tip : null));
		}
		return out;
	}

	private int rowHeight(Row r, int width) {
		int room = width - 16;
		int value = r.value() == null ? 0 : this.font.width(r.value()) + 6;
		int lines = this.font.split(r.label(), Math.max(1, room - (value > room / 2 ? 0 : value))).size();
		if (value > room / 2) {
			lines += this.font.split(r.value(), room).size();
		}
		return Math.max(1, lines) * ROW + (r.share() >= 0 ? 5 : 1);
	}

	private int listHeight(List<Row> rows, int width) {
		int height = 24;
		for (Row r : rows) {
			height += rowHeight(r, width);
		}
		return height;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		this.scroll = Mth.clamp(this.scroll - (int)Math.signum(scrollY) * ROW * 2, 0, this.maxScroll);
		return true;
	}

	/**
	 * A panel's box, the same for every panel (pick c5): on the vanilla looks their sunken area, on the Reason look the dark
	 * well inside the kit's bronze line and corner ticks.
	 */
	private static void box(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
		if (UiStyle.GREY) {
			UiStyle.recess(graphics, x, y, w, h);
			return;
		}
		graphics.fill(x, y, x + w, y + h, UiStyle.WINDOW_CANVAS);
		UiStyle.frame(graphics, x, y, w, h, UiStyle.GOLD);
	}

	/** A titled list in a box; returns its height. */
	private int list(GuiGraphicsExtractor graphics, int x, int y, int w, Component title, List<Row> rows) {
		int h = listHeight(rows, w);
		box(graphics, x, y, w, h);
		int inner = w - 16;
		UiStyle.line(graphics, this.font, title, x + 8, y + 6, inner, PowerScreen.COLOR_GOLD);
		int ry = y + 20;
		for (Row r : rows) {
			int height = rowHeight(r, w);
			if (r.tip() != null) {
				point(x + 4, ry, w - 8, height, r.label(), r.tip());
			}
			int value = r.value() == null ? 0 : this.font.width(r.value()) + 6;
			boolean stacked = value > inner / 2;
			int ty = ry + 1;
			for (var line : this.font.split(r.label(), Math.max(1, inner - (stacked ? 0 : value)))) {
				graphics.text(this.font, line, x + 8, ty, r.value() == null ? r.color() : PowerScreen.COLOR_DIM);
				ty += ROW;
			}
			if (r.value() != null) {
				// (the words in ink: colour is only for the bars)
				if (stacked) {
					for (var line : this.font.split(r.value(), inner)) {
						graphics.text(this.font, line, x + 8, ty, PowerScreen.COLOR_TEXT);
						ty += ROW;
					}
				} else {
					graphics.text(this.font, r.value(), x + w - 8 - value + 6, ry + 1, PowerScreen.COLOR_TEXT);
				}
			}
			if (r.share() >= 0) {
				UiStyle.bar(graphics, x + 8, ry + height - 5, inner, 3, Mth.clamp(r.share(), 0.0F, 1.0F), r.color());
			}
			ry += height;
		}
		return h;
	}

	/** The Power panel's height. */
	private static final int POWER_H = 52;

	private void power(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w) {
		box(graphics, x, y, w, POWER_H);
		Power power = Powers.of(player);
		point(x, y, w, POWER_H, power == null ? t("no_power") : power.name(), power == null ? tip("no_power") : power.description(),
			power == null || player.isCreative() ? null : tip("mastery"));
		int inner = w - 16;
		UiStyle.line(graphics, this.font, t("power_heading"), x + 8, y + 6, inner, PowerScreen.COLOR_GOLD);
		if (power == null) {
			UiStyle.line(graphics, this.font, t("no_power"), x + 8, y + 19, inner, PowerScreen.COLOR_DIM);
			return;
		}
		Component mastery = player.isCreative() ? null : Component.translatable("screen.jaymospowers.mastery.count", Mastery.unlocked(player), Mastery.ALL);
		int mw = mastery == null ? 0 : Math.min(inner / 2, this.font.width(mastery));
		UiStyle.line(graphics, this.font, power.name(), x + 8, y + 19, inner - mw - 6, PowerScreen.COLOR_TEXT);
		if (mastery != null) {
			UiStyle.lineRight(graphics, this.font, mastery, x + w - 8, y + 19, mw, PowerScreen.COLOR_DIM);
			float progress = Mastery.progress(player);
			UiStyle.bar(graphics, x + 8, y + 30, inner, 3, progress >= 0.0F ? progress : share(Mastery.unlocked(player), Mastery.ALL), MASTERY);
		}
		Component fate = Component.translatable(Fate.isAscended(player)
			? Fate.isCorrupted(player) ? "screen.jaymospowers.badge.ascended_corrupted" : "screen.jaymospowers.badge.ascended"
			: Fate.isCorrupted(player) ? "screen.jaymospowers.badge.corrupted" : "screen.jaymospowers.badge.mortal");
		UiStyle.line(graphics, this.font, t("fate", fate), x + 8, y + 37, inner, PowerScreen.COLOR_DIM);
	}

	private static int bodyHeight(List<Meter> meters) {
		return 20 + meters.size() * BAR_ROW + 2;
	}

	/** The Body panel: a row a bar, its label on the left, its numbers on the right and the bar between. */
	private void body(GuiGraphicsExtractor graphics, List<Meter> meters, int x, int y, int w) {
		int h = bodyHeight(meters);
		box(graphics, x, y, w, h);
		UiStyle.line(graphics, this.font, t("body"), x + 8, y + 6, w - 16, PowerScreen.COLOR_GOLD);
		int labelW = 0, valueW = 0;
		for (Meter m : meters) {
			labelW = Math.max(labelW, this.font.width(m.label()));
			valueW = Math.max(valueW, this.font.width(m.value()));
		}
		int room = w - 16;
		labelW = Math.min(labelW, room / 3);
		valueW = Math.min(valueW, room / 3);
		int barX = x + 8 + labelW + 6, barW = Math.max(8, room - labelW - valueW - 12);
		int ry = y + 20;
		for (Meter m : meters) {
			if (m.tip() != null) {
				point(x + 4, ry - 1, w - 8, BAR_ROW, m.label(), m.value(), m.tip());
			}
			UiStyle.line(graphics, this.font, m.label(), x + 8, ry + 1, labelW, PowerScreen.COLOR_DIM);
			UiStyle.bar(graphics, barX, ry + 4, barW, 3, Mth.clamp(m.share(), 0.0F, 1.0F), m.color());
			UiStyle.lineRight(graphics, this.font, m.value(), x + w - 8, ry + 1, valueW, PowerScreen.COLOR_TEXT);
			ry += BAR_ROW;
		}
	}

	private void well(GuiGraphicsExtractor graphics, int x, int y, ItemStack stack) {
		UiStyle.well(graphics, x, y, WELL, WELL);
		if (!stack.isEmpty()) {
			graphics.item(stack, x + 1, y + 1);
			graphics.itemDecorations(this.font, stack, x + 1, y + 1);
			// a worn thing shows its own tooltip, as in the inventory
			if (UiStyle.over(this.mouseX, this.mouseY, x, y, WELL, WELL) && this.mouseY >= this.viewTop && this.mouseY < this.viewBottom) {
				this.hoverStack = stack;
			}
		}
	}

	/** A flat dark oval for the shadow under the feet. */
	private static void shadow(GuiGraphicsExtractor graphics, int cx, int cy, int rx, int ry) {
		for (int dy = -ry; dy <= ry; dy++) {
			int half = (int)(rx * Math.sqrt(1.0 - (double)dy * dy / ((double)ry * ry)));
			graphics.fill(cx - half, cy + dy, cx + half, cy + dy + 1, 0x58000000);
		}
	}

	/** You in your box, what you wear down both sides (no glow behind you any more: pick c6). */
	private void figure(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int h) {
		box(graphics, x, y, w, h);
		int areaTop = y + 8, areaBottom = y + h - 8;
		EquipmentSlot[] left = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		for (int i = 0; i < 4; i++) {
			well(graphics, x + 4, areaTop + i * WELL_STEP, player.getItemBySlot(left[i]));
		}
		List<ItemStack> worn = Baubles.worn(player);
		ItemStack[] right = {player.getMainHandItem(), player.getOffhandItem(), worn.isEmpty() ? ItemStack.EMPTY : worn.get(0),
			worn.size() > Baubles.BELT_SLOT ? worn.get(Baubles.BELT_SLOT) : ItemStack.EMPTY};
		for (int i = 0; i < 4; i++) {
			well(graphics, x + w - 4 - WELL, areaTop + i * WELL_STEP, right[i]);
		}
		int innerL = x + 4 + WELL + 2, innerR = x + w - 4 - WELL - 2;
		int size = Mth.clamp((areaBottom - areaTop) / 3, 18, 64);
		shadow(graphics, x + w / 2, areaBottom - 6, Math.max(8, size * 2 / 3), 3);
		if (innerR - innerL >= 24) {
			InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, innerL, areaTop, innerR, areaBottom, size, 0.0625F, this.mouseX, this.mouseY,
				player);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		LocalPlayer player = this.minecraft.player;
		int pw = pageW(), x = left(), y = top(), bottom = bottom();
		this.mouseX = mouseX;
		this.mouseY = mouseY;
		this.hoverTitle = null;
		this.hoverStack = ItemStack.EMPTY;
		UiStyle.window(graphics, x - 6, y - 6, pw + 12, bottom - y + 12);
		if (player == null) {
			return;
		}
		this.viewTop = y - 2;
		this.viewBottom = y + HEADER_H;
		// the top: the level on the right, the character level with Kingdoms (pick c3), else the experience level
		List<Object[]> given = MenuTabs.bars("level");
		List<Component[]> givenRow = MenuTabs.characterRows("level");
		int needed = player.getXpNeededForNextLevel(), have = Mth.floor(player.experienceProgress * needed);
		Component levelLabel = t("level_word"), levelValue = num(player.experienceLevel);
		float levelShare = player.experienceProgress;
		@Nullable Component levelTip = tip("experience", needed - have), levelMore = t("xp", have, needed);
		boolean xpRow = false;
		if (!given.isEmpty()) {
			Object[] bar = given.getFirst();
			levelLabel = (Component)bar[0];
			levelValue = (Component)bar[1];
			levelShare = (Float)bar[2];
			levelTip = bar.length >= 5 && bar[4] instanceof Component tip ? tip : null;
			levelMore = null;
			xpRow = true;
		} else if (!givenRow.isEmpty() && givenRow.getFirst().length >= 2) {
			// (a Kingdoms without the bar: its level, no bar)
			levelLabel = givenRow.getFirst()[0];
			levelValue = givenRow.getFirst()[1];
			levelShare = -1.0F;
			levelTip = null;
			levelMore = null;
			xpRow = true;
		}
		int lw = Math.clamp(pw / 4, 96, 180), lx = x + pw - lw;
		int valueW = this.font.width(levelValue);
		UiStyle.line(graphics, this.font, levelLabel, lx, y + 3, lw - valueW - 6, PowerScreen.COLOR_DIM);
		UiStyle.lineRight(graphics, this.font, levelValue, x + pw, y + 3, valueW, PowerScreen.COLOR_GOLD);
		if (levelShare >= 0.0F) {
			UiStyle.bar(graphics, lx, y + 15, lw, 3, Mth.clamp(levelShare, 0.0F, 1.0F), PowerScreen.COLOR_GOLD);
		}
		point(lx, y - 2, lw, 22, levelLabel, levelMore, levelTip);
		// your name in the title lettering, and who you are under it (pick c2)
		int nameW = pw - lw - 12;
		UiStyle.title(graphics, this.font, Component.literal(Names.plain(player)), x, y, nameW, PowerScreen.COLOR_TEXT);
		UiStyle.line(graphics, this.font, identity(), x, y + 14, nameW, PowerScreen.COLOR_DIM);
		UiStyle.rule(graphics, x, x + pw, y + HEADER_H - 5);
		// the body scrolls between the top and the bottom line
		int bodyTop = y + HEADER_H, bodyBottom = bottom - this.footH - 4, view = Math.max(1, bodyBottom - bodyTop);
		UiStyle.rule(graphics, x, x + pw, bottom - this.footH - 1);
		this.viewTop = bodyTop;
		this.viewBottom = bodyBottom;
		int columns = pw >= THREE_W ? 3 : pw >= TWO_W ? 2 : 1;
		int figW = columns == 1 ? pw : Math.clamp(columns == 3 ? pw * 28 / 100 : pw / 3, 100, FIG_W);
		int restX = columns == 1 ? x : x + figW + GAP * 2, restW = columns == 1 ? pw : pw - figW - GAP * 2;
		int colW = columns == 3 ? (restW - GAP * 2) / 2 : restW;
		List<Meter> meters = body(player, xpRow);
		List<Row> attributes = attributes(player), resistances = resistances(player), record = record(player);
		int[] heights = {POWER_H, bodyHeight(meters), listHeight(attributes, colW), listHeight(resistances, colW), listHeight(record, colW)};
		// with two columns of panels, the Power ... Record run splits where the taller column is shortest, in reading order
		int split = heights.length;
		if (columns == 3) {
			int best = Integer.MAX_VALUE;
			for (int k = 1; k < heights.length; k++) {
				int tall = Math.max(stack(heights, 0, k), stack(heights, k, heights.length));
				if (tall < best || tall == best && k == 2) {
					best = tall;
					split = k;
				}
			}
		}
		int panelsH = Math.max(stack(heights, 0, split), stack(heights, split, heights.length));
		int figH = columns == 1 ? FIG_MIN_H : Math.max(FIG_MIN_H, view);
		int total = columns == 1 ? GAP + figH + GAP + panelsH + GAP : Math.max(figH, GAP + panelsH + GAP);
		this.maxScroll = Math.max(0, total - view);
		int scroll = Math.min(this.scroll, this.maxScroll);
		graphics.enableScissor(x - 4, bodyTop, x + pw + 4, bodyBottom);
		// you (beside the panels, it stays in view as they scroll)
		int fy = columns == 1 ? bodyTop + GAP - scroll : bodyTop + GAP - Math.min(scroll, figH - view);
		figure(graphics, player, x, fy, figW, columns == 1 ? figH : figH - GAP * 2);
		int py = columns == 1 ? fy + figH + GAP : bodyTop + GAP - scroll;
		int cx = restX, cy = py;
		for (int i = 0; i < heights.length; i++) {
			if (i == split) {
				cx = restX + colW + GAP * 2;
				cy = py;
			}
			switch (i) {
				case 0 -> power(graphics, player, cx, cy, colW);
				case 1 -> body(graphics, meters, cx, cy, colW);
				case 2 -> list(graphics, cx, cy, colW, t("attributes"), attributes);
				case 3 -> list(graphics, cx, cy, colW, t("resistances"), resistances);
				default -> list(graphics, cx, cy, colW, t("record"), record);
			}
			cy += heights[i] + GAP;
		}
		graphics.disableScissor();
		if (total > view) {
			UiStyle.scrollbar(graphics, x + pw + 1, bodyTop, view, view, total, scroll);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		if (!this.hoverStack.isEmpty()) {
			graphics.setTooltipForNextFrame(this.font, this.hoverStack, mouseX, mouseY);
		} else if (this.hoverTitle != null) {
			UiStyle.hover(graphics, this.font, this.hoverTitle, this.hoverText, mouseX, mouseY);
		}
	}

	/** The height of panels {@code from} to {@code to} stacked with gaps between. */
	private static int stack(int[] heights, int from, int to) {
		int h = 0;
		for (int i = from; i < to; i++) {
			h += heights[i] + (i > from ? GAP : 0);
		}
		return h;
	}
}
