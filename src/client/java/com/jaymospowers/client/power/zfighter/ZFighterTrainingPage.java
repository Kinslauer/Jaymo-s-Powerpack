package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.level.LevelPages;
import com.jaymospowers.client.level.RowsPage;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.zfighter.ZFighterAura;
import com.jaymospowers.power.zfighter.ZFighterCombat;
import com.jaymospowers.power.zfighter.ZFighterGrowth;
import com.jaymospowers.power.zfighter.ZFighterKiWeapon;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The Z Fighter's training (X), as a tab of the leveling window beside his power (Andy's leveling picks, 2026-12-26: "bring Z
 * Fighter into the new window"): Training Points to spend on the stats and critical blows, the forms past Super (each with
 * its mastery and what it still needs) and Limit Break's tiers, and the techniques, with the same prices and rules as the
 * training screen it takes the place of. Everything is checked again on the server.
 */
public final class ZFighterTrainingPage extends RowsPage {
	private static final String ID = "training";
	private static final int STATS = 0, FORMS = 1;
	private static final String[] LISTS = {"tab_stats", "tab_forms", "tab_techniques"};
	private static final int GOLD = 0xFF000000 | ZFighterPower.SUPER_COLOR, LIMIT = 0xFFFF6A50;

	private ZFighterTrainingPage() {
	}

	static void register() {
		new ZFighterTrainingPage().register(ID, 1, () -> new ItemStack(Items.BLAZE_POWDER), Component.translatable("screen.jaymospowers.zfighter.title"),
			() -> ZFighterPower.COLOR,
			() -> Minecraft.getInstance().player != null && Powers.has(Minecraft.getInstance().player, ZFighterPower.INSTANCE),
			() -> Component.translatable("screen.jaymospowers.zfighter_creator.long"),
			() -> Minecraft.getInstance().gui.setScreen(new ZFighterCreatorScreen(Minecraft.getInstance().gui.screen())));
	}

	/** X: the leveling window on this tab. */
	static void open() {
		LevelPages.open(ID);
	}

	private static void send(int action, int index) {
		ClientPlayNetworking.send(new ZFighterNet.Train(action, index));
	}

	private static Component text(String key, Object... args) {
		return Component.translatable("screen.jaymospowers.zfighter." + key, args);
	}

	@Override
	protected List<Component> lists() {
		List<Component> out = new ArrayList<>();
		for (String list : LISTS) {
			out.add(text(list));
		}
		return out;
	}

	@Override
	protected Component help(LocalPlayer player, int list) {
		return text(list == STATS ? "earn" : list == FORMS ? "forms_hint" : "techniques_hint");
	}

	@Override
	protected Component purse(LocalPlayer player, int list) {
		return text("tp", ZFighterTraining.of(player).tp());
	}

	@Override
	protected List<Act> extras(LocalPlayer player, int list) {
		return List.of(new Act(text("hud_button"), true,
			() -> Minecraft.getInstance().gui.setScreen(new ZFighterHudEditor(Minecraft.getInstance().gui.screen()))));
	}

	@Override
	protected List<Row> rows(LocalPlayer player, int list) {
		ZFighterTips.show(ZFighterTips.Tip.TRAINING);
		ZFighterTraining.Data data = ZFighterTraining.of(player);
		return list == STATS ? stats(player, data) : list == FORMS ? forms(player, data) : techniques(player, data);
	}

	private static Act buy(int cost, boolean active, int action, int index) {
		return new Act(text("tp_cost", cost), active, () -> send(action, index));
	}

	private static List<Row> stats(LocalPlayer player, ZFighterTraining.Data data) {
		List<Row> rows = new ArrayList<>();
		int cost = ZFighterTraining.statCost(player);
		ZFighterGrowth.Data growth = ZFighterGrowth.of(player);
		for (int i = 0; i < ZFighterTraining.STATS; i++) {
			int level = data.stat(i);
			String key = "stat.jaymospowers.zfighter." + ZFighterTraining.STAT_KEYS[i];
			boolean top = level >= ZFighterTraining.STAT_CAP;
			// (the bar is the stat's own training, toward its next level)
			float fill = top ? 1.0F : Math.min(1.0F, growth.progress(i) / ZFighterGrowth.bar(level));
			Component effect = Component.translatable(key + ".effect", effect(i, level));
			rows.add(new Row("stat" + i, Component.empty().append(Component.translatable(key)).append(Component.literal("  " + level + "/" + ZFighterTraining.STAT_CAP)),
				UiStyle.TEXT, effect, fill, growthDetail(player, growth, i, level, fill), List.of(buy(cost, !top && data.tp() >= cost, ZFighterNet.BUY_STAT, i))));
		}
		// (0.19.x) critical blows: late TP buys for a chance of a much heavier blow
		ZFighterTraining.CritData crit = ZFighterTraining.crit(player);
		int chance = ZFighterTraining.CRIT_CHANCE_COST + ZFighterTraining.CRIT_CHANCE_STEP * crit.chance();
		int damage = ZFighterTraining.CRIT_DAMAGE_COST + ZFighterTraining.CRIT_DAMAGE_STEP * crit.damage();
		rows.add(new Row("crit_chance", text("crit_chance"), UiStyle.TEXT, Component.literal(crit.chance() + "/" + ZFighterTraining.CRIT_CHANCE_MAX), -1.0F,
			text("crit_chance.desc"), List.of(buy(chance, crit.chance() < ZFighterTraining.CRIT_CHANCE_MAX && data.tp() >= chance, ZFighterNet.BUY_CRIT_CHANCE, 0))));
		rows.add(new Row("crit_damage", text("crit_damage"), UiStyle.TEXT, Component.literal(crit.damage() + "/" + ZFighterTraining.CRIT_DAMAGE_MAX), -1.0F,
			text("crit_damage.desc"), List.of(buy(damage, crit.damage() < ZFighterTraining.CRIT_DAMAGE_MAX && data.tp() >= damage, ZFighterNet.BUY_CRIT_DAMAGE, 0))));
		// (0.17.46) what his ki looks like when it flares: it follows the form, so there's nothing to buy
		String aura = "screen.jaymospowers.zfighter_aura." + ZFighterAura.KEYS[ZFighterKiAura.style(player, player.getAttachedOrElse(ZFighterPower.FORM, 0))];
		rows.add(new Row("aura", Component.translatable("screen.jaymospowers.zfighter_aura.label"), UiStyle.TEXT, Component.translatable(aura), -1.0F,
			Component.translatable(aura + ".desc"), List.of()));
		return rows;
	}

	/** A stat's own training: how far its bar is, and how fresh each of its methods still is today. */
	private static Component growthDetail(LocalPlayer player, ZFighterGrowth.Data growth, int stat, int level, float fill) {
		Component name = Component.translatable("stat.jaymospowers.zfighter." + ZFighterTraining.STAT_KEYS[stat]);
		var text = level >= ZFighterTraining.STAT_CAP ? text("growth_max", name).copy()
			: text("growth", name, String.format(Locale.ROOT, "%.1f", fill * 100.0F)).copy();
		long day = ZFighterGrowth.day(player);
		boolean first = true;
		for (int m = 0; m < ZFighterGrowth.METHODS; m++) {
			if (ZFighterGrowth.METHOD_STAT[m] != stat) {
				continue;
			}
			text.append(first ? " " : ", ").append(text("growth_method",
				Component.translatable("training.jaymospowers.zfighter." + ZFighterGrowth.METHOD_KEYS[m]), Math.round(growth.factor(m, day) * 100.0F)));
			first = false;
		}
		return text;
	}

	private static List<Row> forms(LocalPlayer player, ZFighterTraining.Data data) {
		List<Row> rows = new ArrayList<>();
		if (!ZFighterLineage.hasFormLadder(player)) {
			rows.add(new Row("none", text("no_super_forms"), UiStyle.DIM, Component.empty(), -1.0F, text("no_super_forms"), List.of()));
		} else {
			int open = ZFighterTraining.formsOpen(player);
			for (int form = 1; form <= ZFighterTraining.FORMS; form++) {
				Component name = Component.translatable(ZFighterLineage.formKey(player, form));
				if (form <= open) {
					int mastery = data.mastery(form);
					rows.add(new Row("form" + form, name, GOLD, text("mastery", String.format(Locale.ROOT, "%.1f", mastery / 100.0)),
						mastery / (float)ZFighterTraining.MASTERY_MAX, text("form_open", name), List.of()));
					continue;
				}
				Component need = form == 1 ? text("super_how") : text("form_needs", ZFighterTraining.FORM_TP[form], ZFighterTraining.NEXT_FORM_MASTERY / 100,
					Component.translatable(ZFighterLineage.formKey(player, form - 1)), ZFighterTraining.FORM_HARDSHIP[form], ZFighterPower.hardship(player));
				boolean can = form >= 2 && form == open + 1 && data.tp() >= ZFighterTraining.FORM_TP[form]
					&& (ZFighterTraining.formBlocker(player, form) == null || player.isCreative() && open >= 1);
				rows.add(new Row("form" + form, name, UiStyle.DIM, text("locked_short"), -1.0F, need.copy().withColor(UiStyle.LOCKED_WHY),
					form < 2 ? List.of() : List.of(buy(ZFighterTraining.FORM_TP[form], can, ZFighterNet.BUY_FORM, form))));
			}
		}
		int limit = data.limit();
		boolean more = limit + 1 < ZFighterTraining.LIMIT_TP.length;
		int cost = more ? ZFighterTraining.limitCost(player, limit + 1) : 0;
		rows.add(new Row("limit", text("limit", limit), LIMIT, more ? text("limit_next", limit + 1, cost) : Component.empty(), -1.0F,
			text("limit_how", ZFighterInputClient.keyLabel(Minecraft.getInstance())),
			more ? List.of(buy(cost, data.tp() >= cost, ZFighterNet.BUY_LIMIT, 0)) : List.of()));
		return rows;
	}

	/** Each technique: the key it goes on, whether it's there, and its buttons (learn it, use it, on or off the wheel). */
	private static List<Row> techniques(LocalPlayer player, ZFighterTraining.Data data) {
		List<Row> rows = new ArrayList<>();
		for (int i = 0; i < ZFighterTraining.TECHNIQUES; i++) {
			int technique = i;
			String key = ZFighterLineage.techniqueKey(player, i);
			boolean known = data.knows(i), spirit = i == ZFighterTraining.SPIRIT_BOMB;
			// (0.17.45) Instant Teleport lives on B, in place of Flash Step
			boolean teleport = i == ZFighterTraining.TELEPORT;
			boolean equipped = teleport ? ZFighterTeleport.equipped(player) : !spirit && (ZFighterTraining.charged(i) ? data.charged() == i : data.quick() == i);
			String slot = spirit ? "C" : teleport ? "B" : ZFighterTraining.charged(i) ? "V" : "G";
			int cost = ZFighterTraining.techniqueCost(player, i);
			Component status = equipped ? text("on_key", slot) : known ? text(spirit ? "spirit_known" : "known") : text("goes_on", slot);
			Component detail = Component.translatable(key + ".desc");
			List<Act> acts = new ArrayList<>();
			if (!known) {
				String blocker = ZFighterTraining.techniqueBlocker(player, i);
				if (blocker != null) {
					detail = detail.copy().append("\n").append(Component.translatable(blocker).withColor(UiStyle.LOCKED_WHY));
				}
				acts.add(buy(cost, blocker == null, ZFighterNet.BUY_TECHNIQUE, technique));
			} else {
				if (ZFighterSlots.fits(i)) {
					boolean on = ZFighterSlots.of(player).contains(i);
					acts.add(new Act(Component.translatable("screen.jaymospowers.zfighter_wheel." + (on ? "minus" : "plus")), true, () -> send(ZFighterNet.WHEEL_SLOT, technique)));
				}
				if (i == ZFighterTraining.KI_WEAPON && equipped) {
					// (0.17.45) on G, the ki weapon's button is its shape
					acts.add(new Act(Component.translatable("technique.jaymospowers.zfighter.ki_weapon." + ZFighterKiWeapon.SHAPE_KEYS[ZFighterKiWeapon.shape(player)]),
						true, () -> ClientPlayNetworking.send(new ZFighterCombat.Shape())));
				} else if (teleport || !spirit && !equipped) {
					acts.add(new Act(teleport && equipped ? Component.translatable("screen.jaymospowers.zfighter_senses.flash_step") : text("equip"), true,
						() -> send(ZFighterNet.EQUIP_TECHNIQUE, technique)));
				}
			}
			rows.add(new Row("technique" + i, Component.translatable(key), known ? GOLD : UiStyle.TEXT, status, -1.0F, detail, acts));
		}
		return rows;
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
