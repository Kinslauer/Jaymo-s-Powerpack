package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.power.zfighter.ZFighterGrowth;
import com.jaymospowers.power.zfighter.ZFighterLineage;
import com.jaymospowers.power.zfighter.ZFighterNet;
import com.jaymospowers.power.zfighter.ZFighterPower;
import com.jaymospowers.power.zfighter.ZFighterSlots;
import com.jaymospowers.power.zfighter.ZFighterTeleport;
import com.jaymospowers.power.zfighter.ZFighterTraining;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.jaymospowers.client.ui.FlatButton;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/**
 * The training screen (X): Training Points to spend on the five stats, the forms past Super (each with its mastery and
 * what it still needs) and Limit Break's tiers. Everything is checked again on the server.
 */
public class ZFighterTrainingScreen extends Screen {
	private static final int MAX_W = 340;
	private static final int H = 200;
	private static final int ROW = 16;
	private static final int FORM_ROW = 24;
	private static final int BUTTON_W = 54;
	/** (0.17.46) The small wheel button left of each technique's Use button. */
	private static final int WHEEL_W = 14;
	private static final int COLOR_PANEL = 0xD0101018;
	private static final int COLOR_ROW = 0x30FFFFFF;
	private static final int COLOR_TEXT = 0xFFFFFFFF;
	private static final int COLOR_DIM = 0xFFA8A8B8;
	private static final int COLOR_ACCENT = 0xFF000000 | ZFighterPower.COLOR;
	private static final int COLOR_GOLD = 0xFF000000 | ZFighterPower.SUPER_COLOR;
	private static final int COLOR_LIMIT = 0xFFFF6A50;
	// the stat list the server uses, so a new stat gets its row here without a second list to update
	private static final String[] STAT_KEYS = ZFighterTraining.STAT_KEYS;
	private static final String[] TAB_KEYS = {"tab_stats", "tab_forms", "tab_techniques"};
	private static final int STATS_PAGE = 0;
	private static final int FORMS_PAGE = 1;
	private static final int TECHNIQUES_PAGE = 2;

	private final List<Button> statButtons = new ArrayList<>();
	private final List<Button> critButtons = new ArrayList<>();
	private final List<Button> formButtons = new ArrayList<>();
	private final List<Button> techniqueButtons = new ArrayList<>();
	/** (0.17.46) Each technique's wheel button: on the technique wheel (Y) or off it. */
	private final List<Button> wheelButtons = new ArrayList<>();
	private final List<Button> tabButtons = new ArrayList<>();
	private Button limitButton;
	/** Which page is open (kept between openings). */
	private static int page;
	/** (0.17.45) The techniques page shows this many rows; the wheel scrolls the rest. */
	private static final int TECH_ROWS = 8;
	private static int techScroll;
	/** The hover box's title for the row under the mouse this frame, or null (then the title's box tells what the page is for). */
	private @org.jspecify.annotations.Nullable Component hoverTitle;

	public ZFighterTrainingScreen() {
		super(Component.translatable("screen.jaymospowers.zfighter.title"));
		// (Andy: "every new window should start you at the top of the scrolling list"; the page it was on is kept)
		techScroll = 0;
	}

	private int panelW() {
		return Math.min(MAX_W, this.width - 12);
	}

	private int left() {
		return (this.width - panelW()) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - H) / 2);
	}

	private static Component tabName(int page) {
		return Component.translatable("screen.jaymospowers.zfighter." + TAB_KEYS[page]);
	}

	private int buttonX() {
		return left() + panelW() - BUTTON_W - 6;
	}

	/** Where each page's rows start, under the title, TP and tabs. */
	private int contentY() {
		return top() + 52;
	}

	@Override
	protected void init() {
		statButtons.clear();
		formButtons.clear();
		techniqueButtons.clear();
		wheelButtons.clear();
		tabButtons.clear();
		int w = panelW();
		int tabW = (w - 16) / 3;
		for (int i = 0; i < 3; i++) {
			int tab = i;
			tabButtons.add(addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.zfighter." + TAB_KEYS[i]), b -> page = tab)
				.bounds(left() + 8 + i * (tabW + 0), top() + 30, tabW - 2, 16).build()));
		}
		for (int i = 0; i < ZFighterTraining.STATS; i++) {
			int stat = i;
			statButtons.add(addRenderableWidget(FlatButton.builder(Component.literal("+"), b -> send(ZFighterNet.BUY_STAT, stat))
				.bounds(left() + w - 26, contentY() + 12 + i * ROW - 3, 20, 14).build()));
		}
		// (0.19.x) critical blows: late TP buys for a chance of a much heavier blow
		for (int i = 0; i < 2; i++) {
			int crit = i;
			critButtons.add(addRenderableWidget(FlatButton.builder(Component.empty(), b -> send(crit == 0 ? ZFighterNet.BUY_CRIT_CHANCE : ZFighterNet.BUY_CRIT_DAMAGE, 0))
				.bounds(left() + 10, contentY() + 110 + i * 18, 110, 14).build()));
		}
		for (int form = 2; form <= ZFighterTraining.FORMS; form++) {
			int f = form;
			formButtons.add(addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.zfighter.learn"), b -> send(ZFighterNet.BUY_FORM, f))
				.bounds(buttonX(), contentY() + (form - 1) * FORM_ROW - 3, BUTTON_W, 14).build()));
		}
		// (0.17.60) the HUD editor, and the first-time tip
		addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.zfighter.hud_button"),
			b -> this.minecraft.gui.setScreen(new ZFighterHudEditor(this))).bounds(left() + 8, top() + 7, 44, 14).build());
		// the old Story button is gone: the story is the character menu's Story tab (Kingdoms' Retaking) for everyone
		// (0.18.94) the technique creator
		addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.zfighter_creator.button"),
			b -> this.minecraft.gui.setScreen(new ZFighterCreatorScreen(this))).bounds(left() + panelW() - 52, top() + 7, 44, 14).build());
		ZFighterTips.show(ZFighterTips.Tip.TRAINING);
		// (Z Fighter beat sheet, Andy's S1 note) the aura isn't picked any more: it follows the form (ZFighterKiAura#style)
		limitButton = addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.zfighter.learn"), b -> send(ZFighterNet.BUY_LIMIT, 0))
			.bounds(buttonX(), limitY() - 3, BUTTON_W, 14).build());
		for (int i = 0; i < ZFighterTraining.TECHNIQUES; i++) {
			int technique = i;
			techniqueButtons.add(addRenderableWidget(FlatButton.builder(Component.empty(), b -> techniqueAction(technique))
				.bounds(buttonX(), contentY() + i * ROW - 3, BUTTON_W, 14).build()));
			wheelButtons.add(addRenderableWidget(FlatButton.builder(Component.empty(), b -> send(ZFighterNet.WHEEL_SLOT, technique))
				.bounds(buttonX() - WHEEL_W - 2, contentY() + i * ROW - 3, WHEEL_W, 14).build()));
		}
	}

	/** (0.17.46) The aura style row, under the five stats. */
	private int auraY() {
		return contentY() + 12 + ZFighterTraining.STATS * ROW + 6;
	}

	private int limitY() {
		return contentY() + ZFighterTraining.FORMS * FORM_ROW + 8;
	}

	private void techniqueAction(int technique) {
		ZFighterTraining.Data data = ZFighterTraining.of(this.minecraft.player);
		if (technique == ZFighterTraining.KI_WEAPON && data.knows(technique) && data.quick() == technique) {
			// (0.17.45) the ki weapon's button picks its shape (and puts it on G)
			ClientPlayNetworking.send(new com.jaymospowers.power.zfighter.ZFighterCombat.Shape());
			return;
		}
		send(data.knows(technique) ? ZFighterNet.EQUIP_TECHNIQUE : ZFighterNet.BUY_TECHNIQUE, technique);
	}

	private static void send(int action, int index) {
		ClientPlayNetworking.send(new ZFighterNet.Train(action, index));
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (page == TECHNIQUES_PAGE && scrollY != 0.0) {
			techScroll = Math.max(0, Math.min(ZFighterTraining.TECHNIQUES - TECH_ROWS, techScroll - (int)Math.signum(scrollY)));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** One line of text, sliding inside {@code width} if too long. */
	private void line(GuiGraphicsExtractor graphics, Component text, int x, int y, int width, int color) {
		UiStyle.line(graphics, this.font, text, x, y, width, color);
	}

	private static boolean over(int mouseX, int mouseY, int x, int y, int w, int h) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
	}

	private static void show(List<Button> buttons, boolean visible) {
		for (Button button : buttons) {
			button.visible = visible;
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		LocalPlayer player = this.minecraft.player;
		if (player == null) {
			return;
		}
		ZFighterTraining.Data data = ZFighterTraining.of(player);
		boolean creative = player.isCreative();
		int x = left();
		int y = top();
		int w = panelW();
		graphics.fill(x, y, x + w, y + H, COLOR_PANEL);
		graphics.fill(x, y, x + w, y + 2, COLOR_ACCENT);
		graphics.centeredText(this.font, this.title, this.width / 2, y + 6, COLOR_ACCENT);
		graphics.centeredText(this.font, Component.translatable("screen.jaymospowers.zfighter.tp", data.tp()), this.width / 2, y + 18, COLOR_TEXT);
		show(statButtons, page == STATS_PAGE);
		show(critButtons, page == STATS_PAGE);
		show(formButtons, page == FORMS_PAGE);
		limitButton.visible = page == FORMS_PAGE;
		show(techniqueButtons, page == TECHNIQUES_PAGE);
		show(wheelButtons, page == TECHNIQUES_PAGE);
		for (int i = 0; i < tabButtons.size(); i++) {
			tabButtons.get(i).active = page != i;
		}
		hoverTitle = null;
		Component detail = switch (page) {
			case FORMS_PAGE -> forms(graphics, player, data, creative, x, w, mouseX, mouseY);
			case TECHNIQUES_PAGE -> techniques(graphics, player, data, x, w, mouseX, mouseY);
			default -> stats(graphics, player, data, x, w, mouseX, mouseY);
		};
		super.extractRenderState(graphics, mouseX, mouseY, a);
		// (Andy's menu picks, 2026-12-03) what the row under the mouse is and does is its hover box; what the page is
		// for (how TP is earned, how forms and techniques work) is the title's
		if (hoverTitle != null) {
			UiStyle.hover(graphics, this.font, hoverTitle, detail, mouseX, mouseY);
		} else if (over(mouseX, mouseY, x, y, w, 28)) {
			UiStyle.hover(graphics, this.font, tabName(page), detail, mouseX, mouseY);
		}
	}

	private Component stats(GuiGraphicsExtractor graphics, LocalPlayer player, ZFighterTraining.Data data, int x, int w, int mouseX, int mouseY) {
		int cost = ZFighterTraining.statCost(player);
		line(graphics, Component.translatable("screen.jaymospowers.zfighter.stats", cost), x + 8, contentY(), w - 16, COLOR_GOLD);
		ZFighterGrowth.Data growth = ZFighterGrowth.of(player);
		Component detail = Component.translatable("screen.jaymospowers.zfighter.earn");
		for (int i = 0; i < ZFighterTraining.STATS; i++) {
			int level = data.stat(i);
			int ry = contentY() + 12 + i * ROW;
			graphics.fill(x + 6, ry - 4, x + w - 6, ry + 11, i % 2 == 0 ? COLOR_ROW : 0x18FFFFFF);
			line(graphics, Component.translatable("stat.jaymospowers.zfighter." + STAT_KEYS[i]), x + 10, ry, 66, COLOR_TEXT);
			graphics.text(this.font, level + "/" + ZFighterTraining.STAT_CAP, x + 80, ry, COLOR_DIM);
			line(graphics, Component.translatable("stat.jaymospowers.zfighter." + STAT_KEYS[i] + ".effect", effect(i, level)), x + 118, ry, w - 118 - 32,
				COLOR_DIM);
			// the stat's own training bar: a thin line under the row
			float fill = level >= ZFighterTraining.STAT_CAP ? 1.0F : Math.min(1.0F, growth.progress(i) / ZFighterGrowth.bar(level));
			int barW = w - 10 - 32;
			graphics.fill(x + 10, ry + 9, x + 10 + barW, ry + 10, 0xFF303030);
			graphics.fill(x + 10, ry + 9, x + 10 + Math.round(barW * fill), ry + 10, COLOR_ACCENT);
			statButtons.get(i).active = level < ZFighterTraining.STAT_CAP && data.tp() >= cost;
			if (over(mouseX, mouseY, x + 6, ry - 4, w - 38, ROW - 1)) {
				detail = growthDetail(player, growth, i, level, fill);
				hoverTitle = Component.translatable("stat.jaymospowers.zfighter." + STAT_KEYS[i]);
			}
		}
		// (0.19.x) critical blows: late TP buys
		ZFighterTraining.CritData cd = ZFighterTraining.crit(player);
		int ccost = ZFighterTraining.CRIT_CHANCE_COST + ZFighterTraining.CRIT_CHANCE_STEP * cd.chance();
		int dcost = ZFighterTraining.CRIT_DAMAGE_COST + ZFighterTraining.CRIT_DAMAGE_STEP * cd.damage();
		critButtons.get(0).setMessage(Component.translatable("screen.jaymospowers.zfighter.crit_chance").append(Component.literal(" (" + ccost + " TP)")));
		critButtons.get(1).setMessage(Component.translatable("screen.jaymospowers.zfighter.crit_damage").append(Component.literal(" (" + dcost + " TP)")));
		critButtons.get(0).active = cd.chance() < ZFighterTraining.CRIT_CHANCE_MAX && data.tp() >= ccost;
		critButtons.get(1).active = cd.damage() < ZFighterTraining.CRIT_DAMAGE_MAX && data.tp() >= dcost;
		// (0.17.46) the aura style row: what his ki looks like when it flares
		int style = ZFighterKiAura.style(player, player.getAttachedOrElse(com.jaymospowers.power.zfighter.ZFighterPower.FORM, 0));
		int ay = auraY();
		graphics.fill(x + 6, ay - 4, x + w - 6, ay + 11, COLOR_ROW);
		line(graphics, Component.translatable("screen.jaymospowers.zfighter_aura.label"), x + 10, ay, 66, COLOR_TEXT);
		line(graphics, Component.translatable("screen.jaymospowers.zfighter_aura." + com.jaymospowers.power.zfighter.ZFighterAura.KEYS[style]), buttonX(), ay, BUTTON_W, COLOR_TEXT);
		if (over(mouseX, mouseY, x + 6, ay - 4, w - 12, ROW - 1)) {
			detail = Component.translatable("screen.jaymospowers.zfighter_aura." + com.jaymospowers.power.zfighter.ZFighterAura.KEYS[style] + ".desc");
			hoverTitle = Component.translatable("screen.jaymospowers.zfighter_aura." + com.jaymospowers.power.zfighter.ZFighterAura.KEYS[style]);
		}
		return detail;
	}

	/** A stat's own training: how far its bar is, and how fresh each of its methods still is today. */
	private static Component growthDetail(LocalPlayer player, ZFighterGrowth.Data growth, int stat, int level, float fill) {
		Component name = Component.translatable("stat.jaymospowers.zfighter." + STAT_KEYS[stat]);
		var text = level >= ZFighterTraining.STAT_CAP ? Component.translatable("screen.jaymospowers.zfighter.growth_max", name).copy()
			: Component.translatable("screen.jaymospowers.zfighter.growth", name, String.format(Locale.ROOT, "%.1f", fill * 100.0F)).copy();
		long day = ZFighterGrowth.day(player);
		boolean first = true;
		for (int m = 0; m < ZFighterGrowth.METHODS; m++) {
			if (ZFighterGrowth.METHOD_STAT[m] != stat) {
				continue;
			}
			text.append(first ? " " : ", ").append(Component.translatable("screen.jaymospowers.zfighter.growth_method",
				Component.translatable("training.jaymospowers.zfighter." + ZFighterGrowth.METHOD_KEYS[m]), Math.round(growth.factor(m, day) * 100.0F)));
			first = false;
		}
		return text;
	}

	private Component forms(GuiGraphicsExtractor graphics, LocalPlayer player, ZFighterTraining.Data data, boolean creative, int x, int w, int mouseX,
		int mouseY) {
		Component detail = Component.translatable("screen.jaymospowers.zfighter.forms_hint");
		int textW = w - BUTTON_W - 24;
		if (!ZFighterLineage.hasFormLadder(player)) {
			for (Button button : formButtons) {
				button.visible = false;
			}
			line(graphics, Component.translatable("screen.jaymospowers.zfighter.no_super_forms"), x + 10, contentY() + FORM_ROW, w - 20, COLOR_DIM);
		} else {
		int open = ZFighterTraining.formsOpen(player);
		for (int form = 1; form <= ZFighterTraining.FORMS; form++) {
			int ry = contentY() + (form - 1) * FORM_ROW;
			graphics.fill(x + 6, ry - 4, x + w - 6, ry + FORM_ROW - 6, form % 2 == 1 ? COLOR_ROW : 0x18FFFFFF);
			Component name = Component.translatable(ZFighterLineage.formKey(player, form));
			line(graphics, name, x + 10, ry, 90, form <= open ? COLOR_GOLD : COLOR_DIM);
			Component need = form == 1 ? Component.translatable("screen.jaymospowers.zfighter.super_how")
				: Component.translatable("screen.jaymospowers.zfighter.form_needs", ZFighterTraining.FORM_TP[form],
					ZFighterTraining.NEXT_FORM_MASTERY / 100, Component.translatable(ZFighterLineage.formKey(player, form - 1)),
					ZFighterTraining.FORM_HARDSHIP[form], ZFighterPower.hardship(player));
			if (form <= open) {
				int mastery = data.mastery(form);
				line(graphics, Component.translatable("screen.jaymospowers.zfighter.mastery", String.format(Locale.ROOT, "%.1f", mastery / 100.0)),
					x + 104, ry, textW - 98, COLOR_TEXT);
				int bar = Math.min(120, textW - 98);
				graphics.fill(x + 104, ry + 10, x + 104 + bar, ry + 12, 0xFF303030);
				graphics.fill(x + 104, ry + 10, x + 104 + bar * mastery / ZFighterTraining.MASTERY_MAX, ry + 12, COLOR_GOLD);
			} else {
				line(graphics, Component.translatable("screen.jaymospowers.zfighter.locked_short"), x + 104, ry, textW - 98, COLOR_DIM);
			}
			if (over(mouseX, mouseY, x + 6, ry - 4, w - 12, FORM_ROW - 2)) {
				detail = form <= open ? Component.translatable("screen.jaymospowers.zfighter.form_open", name)
					: need.copy().withColor(UiStyle.LOCKED_WHY);
				hoverTitle = name;
			}
			if (form >= 2) {
				Button button = formButtons.get(form - 2);
				button.visible = form > open;
				button.active = form == open + 1 && data.tp() >= ZFighterTraining.FORM_TP[form]
					&& (ZFighterTraining.formBlocker(player, form) == null || creative && open >= 1);
			}
		}
		}

		// Limit Break
		int ly = limitY();
		int limit = data.limit();
		graphics.fill(x + 6, ly - 4, x + w - 6, ly + 20, 0x30FF6A50);
		line(graphics, Component.translatable("screen.jaymospowers.zfighter.limit", limit), x + 10, ly, textW, COLOR_LIMIT);
		boolean more = limit + 1 < ZFighterTraining.LIMIT_TP.length;
		if (more) {
			line(graphics, Component.translatable("screen.jaymospowers.zfighter.limit_next", limit + 1, ZFighterTraining.limitCost(player, limit + 1)),
				x + 10, ly + 10, textW, COLOR_DIM);
		}
		limitButton.visible = more;
		limitButton.active = more && data.tp() >= ZFighterTraining.limitCost(player, limit + 1);
		if (over(mouseX, mouseY, x + 6, ly - 4, w - 12, 24)) {
			detail = Component.translatable("screen.jaymospowers.zfighter.limit_how", ZFighterInputClient.keyLabel(this.minecraft));
			hoverTitle = Component.translatable("screen.jaymospowers.zfighter.limit", limit);
		}
		return detail;
	}

	/** The techniques page: each one, its key, its price or where it is; hover one for what it does. */
	private Component techniques(GuiGraphicsExtractor graphics, LocalPlayer player, ZFighterTraining.Data data, int x, int w, int mouseX,
		int mouseY) {
		Component detail = Component.translatable("screen.jaymospowers.zfighter.techniques_hint");
		int statusX = x + 136;
		// scrollbar for the rows past the first screenful
		int track = TECH_ROWS * ROW;
		graphics.fill(x + w - 4, contentY() - 4, x + w - 3, contentY() - 4 + track, 0x30FFFFFF);
		int thumb = track * TECH_ROWS / ZFighterTraining.TECHNIQUES;
		int thumbY = contentY() - 4 + (track - thumb) * techScroll / Math.max(1, ZFighterTraining.TECHNIQUES - TECH_ROWS);
		graphics.fill(x + w - 4, thumbY, x + w - 3, thumbY + thumb, COLOR_ACCENT);
		for (int i = 0; i < ZFighterTraining.TECHNIQUES; i++) {
			int row = i - techScroll;
			if (row < 0 || row >= TECH_ROWS) {
				techniqueButtons.get(i).visible = false;
				wheelButtons.get(i).visible = false;
				continue;
			}
			int ry = contentY() + row * ROW;
			techniqueButtons.get(i).setY(ry - 3);
			String key = ZFighterLineage.techniqueKey(player, i);
			boolean known = data.knows(i);
			boolean spirit = i == ZFighterTraining.SPIRIT_BOMB;
			// (0.17.45) Instant Teleport lives on B, in place of Flash Step
			boolean teleport = i == ZFighterTraining.TELEPORT;
			boolean equipped = teleport ? ZFighterTeleport.equipped(player) : !spirit && (ZFighterTraining.charged(i) ? data.charged() == i : data.quick() == i);
			String slot = spirit ? "C" : teleport ? "B" : ZFighterTraining.charged(i) ? "V" : "G";
			graphics.fill(x + 6, ry - 4, x + w - 6, ry + 11, i % 2 == 0 ? COLOR_ROW : 0x18FFFFFF);
			graphics.text(this.font, slot, x + 10, ry, COLOR_ACCENT);
			line(graphics, Component.translatable(key), x + 22, ry, statusX - x - 26, known ? COLOR_GOLD : COLOR_TEXT);
			Component status;
			if (equipped) {
				status = Component.translatable("screen.jaymospowers.zfighter.on_key", slot);
			} else if (known) {
				status = Component.translatable(spirit ? "screen.jaymospowers.zfighter.spirit_known" : "screen.jaymospowers.zfighter.known");
			} else {
				status = Component.translatable("screen.jaymospowers.zfighter.tp_cost", ZFighterTraining.techniqueCost(player, i));
			}
			line(graphics, status, statusX, ry, buttonX() - WHEEL_W - 2 - statusX - 4, COLOR_DIM);
			Button wheel = wheelButtons.get(i);
			wheel.setY(ry - 3);
			wheel.visible = known && ZFighterSlots.fits(i);
			boolean onWheel = ZFighterSlots.of(player).contains(i);
			wheel.setMessage(Component.literal(onWheel ? "-" : "+").withColor(onWheel ? COLOR_GOLD : 0xFFFFFFFF));
			Button button = techniqueButtons.get(i);
			String blocker = null;
			if (!known) {
				blocker = ZFighterTraining.techniqueBlocker(player, i);
				button.setMessage(Component.translatable("screen.jaymospowers.zfighter.learn"));
				button.active = blocker == null;
			} else {
				button.setMessage(Component.translatable(teleport && equipped ? "screen.jaymospowers.zfighter_senses.flash_step" : "screen.jaymospowers.zfighter.equip"));
				button.visible = teleport || !spirit && !equipped;
				button.active = true;
				if (i == ZFighterTraining.KI_WEAPON && equipped) {
					// (0.17.45) on G, the ki weapon's button is its shape
					button.setMessage(Component.translatable("technique.jaymospowers.zfighter.ki_weapon."
						+ com.jaymospowers.power.zfighter.ZFighterKiWeapon.SHAPE_KEYS[com.jaymospowers.power.zfighter.ZFighterKiWeapon.shape(player)]));
					button.visible = true;
				}
			}
			if (wheel.visible && wheel.isHovered()) {
				detail = Component.translatable(onWheel ? "screen.jaymospowers.zfighter_wheel.take_off" : "screen.jaymospowers.zfighter_wheel.add");
				hoverTitle = Component.translatable(key);
			} else if (over(mouseX, mouseY, x + 6, ry - 4, w - 12, ROW)) {
				Component desc = Component.translatable(key + ".desc");
				detail = blocker != null && !button.active ? desc.copy().append("\n").append(Component.translatable(blocker).withColor(UiStyle.LOCKED_WHY))
					: desc;
				hoverTitle = Component.translatable(key);
			}
		}
		return detail;
	}

	/** What {@code level} levels of stat {@code index} give, as shown. */
	private static String effect(int index, int level) {
		return switch (index) {
			case ZFighterTraining.STRENGTH -> String.format(Locale.ROOT, "%.1f", level * ZFighterTraining.STRENGTH_PER_LEVEL);
			case ZFighterTraining.TOUGHNESS -> String.format(Locale.ROOT, "%.1f", level * ZFighterTraining.TOUGHNESS_PER_LEVEL * 100.0);
			case ZFighterTraining.VITALITY -> String.format(Locale.ROOT, "%.1f", level * ZFighterTraining.VITALITY_PER_LEVEL / 2.0);
			case ZFighterTraining.KI_POWER -> String.format(Locale.ROOT, "%.1f", level * ZFighterTraining.KI_POWER_PER_LEVEL * 100.0);
			case ZFighterTraining.STRIKE -> String.format(Locale.ROOT, "%.1f", level * ZFighterTraining.STRIKE_PER_LEVEL);
			default -> Integer.toString(level * ZFighterTraining.ENERGY_PER_LEVEL);
		};
	}
}
