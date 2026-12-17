package com.jaymospowers.client.menu;

import com.jaymospowers.api.Power;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.client.PowerScreen;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.zfighter.ZFighterPower;
import com.jaymospowers.power.zfighter.ZFighterState;
import com.jaymospowers.stamina.Feathers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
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
 * The character menu's first page ({@link MenuTabs}), in the Codex's shape: a status header (level, who you are, the
 * experience bar), you in a tall box with what you wear down both sides, a soft glow behind you and a shadow under your
 * feet, your name and heritage under, and beside it panels of power, vitals, attributes, resistances and a record of what
 * is already tracked. Jaymo's Kingdoms adds to the header, the attributes and the record when it is loaded. The body
 * scrolls with the wheel when the window is too small for all of it.
 *
 * <p>Andy's menu picks (2026-12-03): the page shows names and the one number you need; what each thing is, what it
 * does and how to change it sit in hover boxes ({@link UiStyle#hover}): over a row, a bar, the power, a worn item.
 */
public class CharacterScreen extends Screen {
	/** The most the page is wide, the figure box's width and least height, the header's height, a gap, a list row's height. */
	static final int MAX_W = 760, FIG_W = 220, FIG_MIN_H = 148, HEADER_H = 20, GAP = 4, ROW = 11;
	/** A worn-gear well's size and step down the box's sides, and the room the name lines take under the figure. */
	static final int VITAL_ROW = 28, WELL = 18, WELL_STEP = 22;
	static final int GOLD_EDGE = 0xFFB89B3F, EDGE_DIM = 0x90B89B3F, POWER = 0xFF4FC3A8;
	static final int HEALTH = 0xFFC84040, HUNGER = 0xFFB8863C, STAMINA = 0xFFE08A30, ARMOUR = 0xFF8FA3B8, XP = 0xFF80D060, MASTERY = 0xFF6AA8FF,
		BLOWS = 0xFF6AA8FF;

	/**
	 * A line of a list: a label and a value, a heading (label only), or one with a bar (the value its words, share 0-1);
	 * {@code tip} is its hover box's text, if it has one.
	 */
	private record Row(Component label, Component value, float share, int color, @Nullable Component tip) {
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

	/**
	 * How far down the body the player has scrolled, and the most it could go last frame. Only what is drawn is held to the
	 * page's height: the page grows and shrinks as rows come and go (a stamina row, another mod's rows missing for a frame),
	 * and cutting the scroll itself down then threw the player back to the top (Andy: "the panel up to top falls out
	 * often").
	 */
	private int scroll, maxScroll, section, tabsHeight;
	private static final String[] SECTIONS = {"overview", "attributes", "resistances", "record"};
	/** A line of links' height, and the gap between two links. */
	static final int LINK_ROW = 12, LINK_GAP = 10;
	/** The links of the Record panel as last drawn: where each is, and what it opens. */
	private final List<int[]> linkAt = new ArrayList<>();
	private final List<Runnable> linkOpens = new ArrayList<>();
	/** What the mouse points at this frame: its hover box's title and text (null: nothing), or a worn item. */
	private @Nullable Component hoverTitle;
	private final List<Component> hoverText = new ArrayList<>();
	private ItemStack hoverStack = ItemStack.EMPTY;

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
		int columns = pageW() < 280 ? 2 : 4;
		this.tabsHeight = 18 * (SECTIONS.length / columns);
		for (int i = 0; i < SECTIONS.length; i++) {
			int index = i, col = i % columns;
			int x = left() + col * pageW() / columns;
			int width = left() + (col + 1) * pageW() / columns - x - 2;
			addRenderableWidget(com.jaymospowers.client.ui.FlatButton.builder(t(SECTIONS[i]), b -> {
				this.section = index;
				this.scroll = 0;
				this.linkAt.clear();
				this.linkOpens.clear();
			}).bounds(x, top() + HEADER_H + i / columns * 18, width, 16).build());
		}
		int w = Math.min(96, (pageW() + 4) / (MenuTabs.characterButtons().size() + 1) - 4);
		int bx = left() + pageW() - w;
		int by = this.height - 6 - 6 - 16;
		var toggle = com.jaymospowers.client.ui.FlatButton.builder(
			com.jaymospowers.client.wounds.NonLethalSetting.label(), b -> {
				com.jaymospowers.client.wounds.NonLethalSetting.flip();
				com.jaymospowers.client.wounds.NonLethalSetting.refresh(b);
			}).bounds(bx, by, w, 16).build();
		com.jaymospowers.client.wounds.NonLethalSetting.refresh(toggle);
		addRenderableWidget(toggle);
		// (what other mods add: Kingdoms' night vision switch and class ability) left of it, one after another
		for (MenuTabs.CharacterButton extra : MenuTabs.characterButtons()) {
			boolean shown;
			try {
				shown = extra.shown().getAsBoolean();
			} catch (RuntimeException e) {
				shown = false;
			}
			if (!shown) {
				continue;
			}
			bx -= w + 4;
			addRenderableWidget(com.jaymospowers.client.ui.FlatButton.builder(extra.label().get(), b -> {
				extra.press().run();
				if (this.minecraft.gui.screen() == this) {
					b.setMessage(extra.label().get());
				}
			}).bounds(bx, by, w, 16).build());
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

	/** The page's top-left corner, where the menu's tabs hang. */
	int[] corner() {
		return new int[] {left(), top()};
	}

	/**
	 * The bars beyond the five every player has: a Z Fighter's ki, and what Jaymo's Kingdoms adds (mana), each
	 * {label, value, share 0-1, colour}.
	 */
	private static List<Object[]> reserves(LocalPlayer player) {
		List<Object[]> out = new ArrayList<>();
		if (Powers.has(player, ZFighterPower.INSTANCE)) {
			ZFighterState ki = ZFighterPower.state(player);
			out.add(new Object[] {t("ki"), of(ki.ki(), ki.maxKi()), share(ki.ki(), Math.max(1, ki.maxKi())), 0xFF000000 | ZFighterPower.INSTANCE.color(),
				tip("ki")});
		}
		out.addAll(MenuTabs.bars());
		return out;
	}

	private static Component t(String key, Object... args) {
		return Component.translatable("menu.jaymospowers.character." + key, args);
	}

	/** The hover text of {@code key} ({@code menu.jaymospowers.character.<key>.tip}). */
	private static Component tip(String key, Object... args) {
		return t(key + ".tip", args);
	}

	/** Points the hover box at {@code title} with {@code text}, if the mouse is in {@code x, y, w, h} (and in the body's view). */
	private void point(int mouseX, int mouseY, int x, int y, int w, int h, Component title, Component... text) {
		if (UiStyle.over(mouseX, mouseY, x, y, w, h) && mouseY >= this.viewTop && mouseY < this.viewBottom) {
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

	/** The values of the header's rows: who you are, one line each (heritage, class, title). The level is the {@code level} panel's. */
	private static List<Component> identity() {
		List<Component> out = new ArrayList<>();
		for (Component[] r : MenuTabs.characterRows("header")) {
			if (r.length >= 2) {
				out.add(r[1]);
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
		rows.add(new Row(t("blows"), Component.literal(Math.round(blows * 100.0) + "%"), (float)blows * 4.0F / 3.0F, BLOWS,
			tip("blows", (int)Math.round(armour), String.format("%.1f", toughness))));
		double knock = player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
		rows.add(new Row(t("knockback"), Component.literal(Math.round(knock * 100.0) + "%"), (float)knock, BLOWS, tip("knockback")));
		rows.addAll(rows("resistances"));
		return rows;
	}

	private List<Row> record(LocalPlayer player) {
		List<Row> rows = new ArrayList<>();
		var stats = player.getStats();
		rows.add(Row.of(t("felled"), num(stats.getValue(Stats.CUSTOM.get(Stats.MOB_KILLS))), tip("felled")));
		rows.add(Row.of(t("fallen"), num(stats.getValue(Stats.CUSTOM.get(Stats.DEATHS))), tip("fallen")));
		rows.add(Row.of(t("days"), num(stats.getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) / 24000), tip("days")));
		// what keeps part of the stamina bar from you (how much shows; what would give it back is in the hover box)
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
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		for (int i = 0; i < linkAt.size(); i++) {
			int[] r = linkAt.get(i);
			if (event.x() >= r[0] && event.x() < r[0] + r[2] && event.y() >= r[1] && event.y() < r[1] + r[3] && event.y() >= r[4] && event.y() < r[5]) {
				try {
					linkOpens.get(i).run();
				} catch (RuntimeException | LinkageError e) {
					// another mod's page failed to open: stay on this one
				}
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		this.scroll = Mth.clamp(this.scroll - (int)Math.signum(scrollY) * ROW * 2, 0, this.maxScroll);
		return true;
	}

	/** A panel's box: a thin gold edge on a dark well, and a short accent tick over its top. */
	private static void box(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int accent) {
		UiStyle.recess(graphics, x, y, w, h);
		graphics.outline(x, y, w, h, EDGE_DIM);
		graphics.fill(x + 6, y, x + 30, y + 1, accent);
	}

	/** A titled list in a box, {@code extra} more room under its title (for lines of links); returns its height. */
	private int list(GuiGraphicsExtractor graphics, int x, int y, int w, Component title, int accent, List<Row> rows, int extra) {
		int h = listHeight(rows, w) + extra;
		box(graphics, x, y, w, h, accent);
		int inner = w - 16;
		UiStyle.line(graphics, this.font, title, x + 8, y + 6, inner, PowerScreen.COLOR_TEXT);
		int ry = y + 20 + extra;
		for (Row r : rows) {
			int height = rowHeight(r, w);
			if (r.tip() != null) {
				point(this.mouseX, this.mouseY, x + 4, ry, w - 8, height, r.label(), r.tip());
			}
			int value = r.value() == null ? 0 : this.font.width(r.value()) + 6;
			boolean stacked = value > inner / 2;
			int ty = ry + 1;
			for (var line : this.font.split(r.label(), Math.max(1, inner - (stacked ? 0 : value)))) {
				graphics.text(this.font, line, x + 8, ty, r.value() == null ? r.color() : PowerScreen.COLOR_DIM);
				ty += ROW;
			}
			if (stacked) {
				for (var line : this.font.split(r.value(), inner)) {
					graphics.text(this.font, line, x + 8, ty, r.color());
					ty += ROW;
				}
			} else if (r.value() != null) {
				graphics.text(this.font, r.value(), x + w - 8 - value + 6, ry + 1, r.color());
			}
			if (r.share() >= 0) {
				UiStyle.bar(graphics, x + 8, ry + height - 5, inner, 3, Mth.clamp(r.share(), 0.0F, 1.0F), r.color());
			}
			ry += height;
		}
		return h;
	}

	/** One underlined link with its top at {@code ly}, lit while pointed at; its place is kept for {@link #mouseClicked}. */
	private void link(GuiGraphicsExtractor graphics, Component label, Runnable opens, int lx, int ly, int mouseX, int mouseY, int bodyTop, int bodyBottom) {
		int lw = this.font.width(label);
		boolean over = mouseY >= ly && mouseY < ly + LINK_ROW && mouseX >= lx && mouseX < lx + lw && mouseY >= bodyTop && mouseY < bodyBottom;
		int color = over ? PowerScreen.COLOR_TEXT : PowerScreen.COLOR_GOLD;
		graphics.text(this.font, label, lx, ly + 2, color);
		graphics.fill(lx, ly + 11, lx + lw, ly + 12, color);
		linkAt.add(new int[] {lx, ly, lw, LINK_ROW, bodyTop, bodyBottom});
		linkOpens.add(opens);
	}

	/** A bar with its label and numbers over it; {@code tip}, if any, is its hover box's text. */
	private void meter(GuiGraphicsExtractor graphics, int left, int top, int w, int cols, int slot, Component label, Component value, float share, int color, @Nullable Component tip) {
		int x = left + slot % cols * (w + 8), y = top + slot / cols * VITAL_ROW;
		if (tip != null) {
			point(this.mouseX, this.mouseY, x - 2, y - 2, w + 4, VITAL_ROW - 4, label, value, tip);
		}
		UiStyle.line(graphics, this.font, label, x, y, w, PowerScreen.COLOR_DIM);
		UiStyle.line(graphics, this.font, value, x, y + 10, w, PowerScreen.COLOR_TEXT);
		UiStyle.bar(graphics, x, y + 20, w, 3, Mth.clamp(share, 0.0F, 1.0F), color);
	}

	/** A round soft patch of {@code color} ({@code 0xRRGGBB}) made of rings that fade out, centred on {@code cx, cy}. */
	private static void glow(GuiGraphicsExtractor graphics, int cx, int cy, int radius, int color) {
		int rings = 6;
		for (int i = 0; i < rings; i++) {
			int r = radius - radius * i / rings;
			int argb = (0x0C << 24) | color;
			for (int dy = -r; dy < r; dy++) {
				int half = (int)Math.sqrt((double)r * r - (double)dy * dy);
				graphics.fill(cx - half, cy + dy, cx + half, cy + dy + 1, argb);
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

	/** The mouse this frame, and the body's view (a hover box only for what shows in it). */
	private int mouseX, mouseY, viewTop, viewBottom;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		LocalPlayer player = this.minecraft.player;
		int pw = pageW(), x = left(), y = top(), bottom = this.height - 6 - 6;
		this.mouseX = mouseX;
		this.mouseY = mouseY;
		this.hoverTitle = null;
		this.hoverStack = ItemStack.EMPTY;
		UiStyle.window(graphics, x - 6, y - 6, pw + 12, bottom - y + 12);
		if (player == null) {
			return;
		}
		// the header: who you are, and how far to the next level
		List<Component> who = identity();
		// the level is the experience level, unless Jaymo's Kingdoms gives the character level
		List<Component[]> given = MenuTabs.characterRows("level");
		Component level = t("level", given.isEmpty() || given.getFirst().length < 2 ? num(player.experienceLevel) : given.getFirst()[1]);
		int xpNeeded = player.getXpNeededForNextLevel();
		Component xp = t("xp", Mth.floor(player.experienceProgress * xpNeeded), xpNeeded);
		int xpW = this.font.width(xp);
		UiStyle.line(graphics, this.font, level, x, y, pw - xpW - 8, PowerScreen.COLOR_GOLD);
		UiStyle.lineRight(graphics, this.font, xp, x + pw, y, xpW, PowerScreen.COLOR_DIM);
		UiStyle.bar(graphics, x, y + 12, pw, 3, share(player.experienceProgress, 1.0F), PowerScreen.COLOR_GOLD);
		this.viewTop = y - 2;
		this.viewBottom = y + 16;
		point(mouseX, mouseY, x, y - 2, pw, 18, level, tip("experience", xpNeeded - Mth.floor(player.experienceProgress * xpNeeded)));
		// the body scrolls under the header, leaving room for the footer toggle
		int columns = pw < 280 ? 2 : 4;
		int tabX = x + this.section % columns * pw / columns, tabY = y + HEADER_H + this.section / columns * 18 + 16;
		graphics.fill(tabX, tabY, tabX + pw / columns - 2, tabY + 1, PowerScreen.COLOR_GOLD);
		int bodyTop = y + HEADER_H + this.tabsHeight + GAP, bodyBottom = bottom - 20, view = Math.max(1, bodyBottom - bodyTop);
		this.viewTop = bodyTop;
		this.viewBottom = bodyBottom;
		int figW = Math.clamp(pw / 3, 80, FIG_W);
		List<Component> identity = new ArrayList<>();
		identity.add(player.getDisplayName());
		identity.addAll(who);
		int namesH = 6;
		for (Component name : identity) {
			namesH += this.font.split(name, figW - 12).size() * ROW;
		}
		int figH = Math.max(Math.max(FIG_MIN_H, namesH + 100), view);
		int rx = x + figW + GAP * 2, rw = pw - figW - GAP * 2;
		List<Row> details = switch (this.section) {
			case 1 -> attributes(player);
			case 2 -> resistances(player);
			case 3 -> record(player);
			default -> List.of();
		};
		List<Object[]> reserves = this.section == 0 ? reserves(player) : List.of();
		int cols = Math.clamp((rw - 8) / 78, 1, 3);
		int powerH = 58, vitalsH = 8 + VITAL_ROW * ((5 + reserves.size() + cols - 1) / cols);
		// links of other mods' pages (Kingdoms' papers, Reincarnate): right of the Record's title when they all fit there,
		// otherwise on lines of their own under it (four of them ran back over the title and out of the box)
		List<Component> linkLabels = new ArrayList<>();
		List<Runnable> linkRuns = new ArrayList<>();
		for (var link : MenuTabs.characterLinks()) {
			if (this.section != 3) {
				break;
			}
			try {
				Component label = link.getKey().get();
				if (label != null) {
					linkLabels.add(label);
					linkRuns.add(link.getValue());
				}
			} catch (RuntimeException | LinkageError e) {
				// another mod's link failed: leave it out
			}
		}
		int linksW = -LINK_GAP;
		for (Component label : linkLabels) {
			linksW += this.font.width(label) + LINK_GAP;
		}
		boolean beside = linkLabels.isEmpty() || linksW <= rw - 16 - this.font.width(t("record")) - 12;
		int linkLines = 0;
		if (!beside) {
			linkLines = 1;
			int used = 0;
			for (int i = linkLabels.size() - 1; i >= 0; i--) {
				int lw = this.font.width(linkLabels.get(i));
				if (used > 0 && used + lw > rw - 16) {
					linkLines++;
					used = 0;
				}
				used += lw + LINK_GAP;
			}
		}
		int linkExtra = linkLines * LINK_ROW;
		int rightH = this.section == 0 ? powerH + GAP + vitalsH : listHeight(details, rw) + linkExtra;
		int total = Math.max(figH, rightH);
		this.maxScroll = Math.max(0, total - view);
		int scroll = Math.min(this.scroll, this.maxScroll);
		graphics.enableScissor(x - 4, bodyTop, x + pw + 4, bodyBottom);
		int by = bodyTop - Math.min(scroll, figH - view);
		// you
		box(graphics, x, by, figW, figH, PowerScreen.COLOR_GOLD);
		int cx = x + figW / 2, areaTop = by + 8, areaBottom = by + figH - namesH - 6;
		int figTop = areaTop, figBottom = areaBottom;
		for (int i = 0; i < 4; i++) {
			EquipmentSlot slot = new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}[i];
			well(graphics, x + 4, areaTop + i * WELL_STEP, player.getItemBySlot(slot));
		}
		List<ItemStack> worn = Baubles.worn(player);
		ItemStack[] right = {player.getMainHandItem(), player.getOffhandItem(), worn.isEmpty() ? ItemStack.EMPTY : worn.get(0),
			worn.size() > Baubles.BELT_SLOT ? worn.get(Baubles.BELT_SLOT) : ItemStack.EMPTY};
		for (int i = 0; i < 4; i++) {
			well(graphics, x + figW - 4 - WELL, areaTop + i * WELL_STEP, right[i]);
		}
		int innerL = x + 4 + WELL + 2, innerR = x + figW - 4 - WELL - 2;
		int size = Mth.clamp((figBottom - figTop) / 3, 18, 64);
		int footY = figBottom - 6;
		glow(graphics, cx, (figTop + figBottom) / 2, Math.min((innerR - innerL) / 2 + 8, (figBottom - figTop) / 2), 0x6A8CFF);
		shadow(graphics, cx, footY, Math.max(8, size * 2 / 3), 3);
		if (innerR - innerL >= 24) {
			InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, innerL, figTop, innerR, figBottom, size, 0.0625F, mouseX, mouseY, player);
		}
		int ny = by + figH - namesH;
		for (int i = 0; i < identity.size(); i++) {
			for (var name : this.font.split(identity.get(i), figW - 12)) {
				graphics.centeredText(this.font, name, cx, ny, i == 0 ? PowerScreen.COLOR_TEXT : PowerScreen.COLOR_GOLD);
				ny += ROW;
			}
		}
		int ry = bodyTop - scroll;
		this.linkAt.clear();
		this.linkOpens.clear();
		if (this.section == 0) {
			box(graphics, rx, ry, rw, powerH, POWER);
			Power power = Powers.of(player);
			Component powerName = power == null ? t("no_power") : power.name();
			point(mouseX, mouseY, rx, ry, rw, powerH, power == null ? t("no_power") : power.name(), power == null ? tip("no_power") : power.description(),
				power == null || player.isCreative() ? null : tip("mastery"));
			UiStyle.line(graphics, this.font, t("power", powerName), rx + 8, ry + 6, rw - 16, power == null ? PowerScreen.COLOR_DIM : POWER);
			if (power != null) {
				Component fate = Component.translatable(Fate.isAscended(player)
					? Fate.isCorrupted(player) ? "screen.jaymospowers.badge.ascended_corrupted" : "screen.jaymospowers.badge.ascended"
					: Fate.isCorrupted(player) ? "screen.jaymospowers.badge.corrupted" : "screen.jaymospowers.badge.mortal");
				if (!player.isCreative()) {
					Component mastery = Component.translatable("screen.jaymospowers.mastery.count", Mastery.unlocked(player), Mastery.ALL);
					int mw = rw - 16;
					UiStyle.lineRight(graphics, this.font, mastery, rx + rw - 8, ry + 18, mw, PowerScreen.COLOR_DIM);
					float progress = Mastery.progress(player);
					UiStyle.bar(graphics, rx + 8, ry + 30, rw - 16, 4, progress >= 0.0F ? progress : share(Mastery.unlocked(player), Mastery.ALL), MASTERY);
				}
				UiStyle.line(graphics, this.font, t("fate", fate), rx + 8, ry + 40, rw - 16, PowerScreen.COLOR_DIM);
			}
			ry += powerH + GAP;
			// vitals
			box(graphics, rx, ry, rw, vitalsH, HEALTH);
			int colW = (rw - 8) / cols - 8;
			Feathers.View stamina = Feathers.view(player);
			meter(graphics, rx + 8, ry + 6, colW, cols, 0, t("health"), of(Mth.ceil(player.getHealth()), Mth.ceil(player.getMaxHealth())),
				share(player.getHealth(), player.getMaxHealth()), HEALTH, tip("health"));
			meter(graphics, rx + 8, ry + 6, colW, cols, 1, t("hunger"), of(player.getFoodData().getFoodLevel(), 20),
				share(player.getFoodData().getFoodLevel(), 20.0F), HUNGER, tip("hunger"));
			meter(graphics, rx + 8, ry + 6, colW, cols, 2, t("stamina"), of(stamina.feathers(), stamina.cap()),
				share(stamina.feathers(), stamina.cap()), STAMINA, tip("stamina"));
			meter(graphics, rx + 8, ry + 6, colW, cols, 3, t("armour"), num(player.getArmorValue()), share(player.getArmorValue(), 20.0F), ARMOUR,
				tip("armour"));
			meter(graphics, rx + 8, ry + 6, colW, cols, 4, t("experience"), t("level", player.experienceLevel), player.experienceProgress, XP,
				tip("experience", xpNeeded - Mth.floor(player.experienceProgress * xpNeeded)));
			// the reserves a power or magic keeps (ki, mana), after the rest
			for (int i = 0; i < reserves.size(); i++) {
				Object[] r = reserves.get(i);
				int slot = 5 + i;
				meter(graphics, rx + 8, ry + 6, colW, cols, slot, (Component)r[0], (Component)r[1], (Float)r[2], (Integer)r[3],
					r.length >= 5 && r[4] instanceof Component tip ? tip : null);
			}
		} else {
			list(graphics, rx, ry, rw, t(SECTIONS[this.section]), this.section == 1 ? POWER : this.section == 2 ? BLOWS : PowerScreen.COLOR_GOLD, details, linkExtra);
		}
		if (beside) {
			// right to left from the box's right edge, the first link rightmost (as they have always sat)
			int lx = rx + rw - 8;
			for (int i = 0; i < linkLabels.size(); i++) {
				lx -= this.font.width(linkLabels.get(i));
				link(graphics, linkLabels.get(i), linkRuns.get(i), lx, ry + 4, mouseX, mouseY, bodyTop, bodyBottom);
				lx -= LINK_GAP;
			}
		} else {
			// the same order read left to right, wrapping inside the box
			int lx = rx + 8, ly = ry + 18;
			for (int i = linkLabels.size() - 1; i >= 0; i--) {
				int lw = this.font.width(linkLabels.get(i));
				if (lx > rx + 8 && lx + lw > rx + rw - 8) {
					lx = rx + 8;
					ly += LINK_ROW;
				}
				link(graphics, linkLabels.get(i), linkRuns.get(i), lx, ly, mouseX, mouseY, bodyTop, bodyBottom);
				lx += lw + LINK_GAP;
			}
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
}
