package com.jaymospowers.client.level;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.PackWeight;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Rested;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.ToughBones;
import com.jaymospowers.core.wounds.Treatment;
import com.jaymospowers.core.wounds.Wounds;
import com.jaymospowers.mortal.gravitas.Feats;
import com.jaymospowers.mortal.gravitas.GravitasKit;
import com.jaymospowers.mortal.gravitas.GravitasMove;
import com.jaymospowers.power.web.KitchenCompat;
import com.jaymospowers.power.zfighter.ZFighterTraining;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * A tab of the leveling window about your body (Andy's Solmeri picks, 2026-12-26: "A page that says what you can do. The hardest block
 * you break, the heaviest thing you lift and what you can outrun, in the leveling window"): what it can do now and what comes next, how
 * often each bone has mended ({@link ToughBones}), and what the day's practice will bring once you sleep ({@link Rested}).
 */
final class BodyPage extends RowsPage {
	private static final int COLOUR = 0xF0B72F, FEATS = 0, BONES = 1;
	private static final String[] LISTS = {"feats", "bones", "sleep"};
	/** Blocks to measure a blow by, softest first. */
	private static final Block[] LADDER = {Blocks.DIRT, Blocks.SANDSTONE, Blocks.STONE, Blocks.BRICKS, Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE, Blocks.IRON_BLOCK,
		Blocks.HEAVY_CORE};
	private static final BodyPart[] LIMBS = {BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG};

	/** Something to outrun, and how many blocks a second it does. */
	private record Runner(String key, double speed) {
		Component name() {
			return text("runner." + this.key);
		}
	}

	/** Slowest first. */
	private static final Runner[] RUNNERS = {new Runner("walker", 4.4), new Runner("sprinter", 5.7), new Runner("cart", 8.0), new Runner("horse", 9.7),
		new Runner("best_horse", 14.3), new Runner("rocket", 33.5), new Runner("arrow", 60.0), new Runner("bolt", 63.0)};

	private BodyPage() {
	}

	static void register() {
		new BodyPage().register("body", 5, () -> new ItemStack(Items.ARMOR_STAND), text("title"), () -> COLOUR, BodyPage::shown, () -> text("wounds"),
			() -> ClientPlayNetworking.send(new Treatment.LookBody()));
	}

	/** Yours with the gold or a power, or once there's anything to say of your bones or your training. */
	private static boolean shown() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && (Feats.golden(player) || Powers.of(player) != null || !Rested.all(player).isEmpty() || player.hasAttached(ToughBones.MENDED));
	}

	private static Component text(String key, Object... args) {
		return Component.translatable("screen.jaymospowers.body_page." + key, args);
	}

	private static Row row(String id, Component name, Component value, float bar, Component detail) {
		return new Row(id, name, UiStyle.TEXT, value, bar, detail, List.of());
	}

	@Override
	protected List<Component> lists() {
		List<Component> out = new ArrayList<>();
		for (String list : LISTS) {
			out.add(text("list." + list));
		}
		return out;
	}

	@Override
	protected Component help(LocalPlayer player, int list) {
		return text("help." + LISTS[list]);
	}

	@Override
	protected Component purse(LocalPlayer player, int list) {
		return text("foot." + LISTS[list]);
	}

	@Override
	protected List<Row> rows(LocalPlayer player, int list) {
		return list == FEATS ? feats(player) : list == BONES ? bones(player) : sleep(player);
	}

	// ---- what you can do --------------------------------------------------------------------------------------------------

	private static List<Row> feats(LocalPlayer player) {
		List<Row> rows = new ArrayList<>();
		if (Feats.golden(player)) {
			rows.add(breaking(player));
		}
		rows.add(lifting(player));
		PackWeight.Load load = PackWeight.load(player);
		if (load != null) {
			rows.add(row("pack", text("pack"), text("pack.kg", Math.round(load.bearable() / 10.0F), Math.round(load.carriedKg())), -1.0F, text("pack.detail")));
		}
		rows.add(outrunning("foot", Feats.onFoot(player), "outrun.foot_how"));
		double air = Feats.inAir(player);
		if (air > 0.0) {
			rows.add(outrunning("air", air, "outrun.air_how"));
		}
		return rows;
	}

	/** The hardest of the {@link #LADDER} that a blow of {@code hardness} goes through; -1 for none. */
	private static int through(float hardness) {
		int best = -1;
		for (int i = 0; i < LADDER.length; i++) {
			if (LADDER[i].defaultDestroyTime() <= hardness + 1.0E-3F) {
				best = i;
			}
		}
		return best;
	}

	private static Row breaking(LocalPlayer player) {
		GravitasMove move = Feats.breaker(player);
		float hardness = Feats.hardest(player, move);
		int at = through(hardness);
		Component value = move == null || at < 0 ? text("break.none") : text("break.with", LADDER[at].getName(), GravitasKit.name(move));
		Component next = at == LADDER.length - 1 ? text("break.top")
			: text("break.next", LADDER[at + 1].getName(), Math.round(LADDER[at + 1].defaultDestroyTime() / Feats.mostHardness() * 100.0F));
		return row("break", text("break"), value, hardness / Feats.mostHardness(), Component.empty().append(next).append(" ").append(text("break.how")));
	}

	private static Row lifting(LocalPlayer player) {
		int points = Carry.FREE_ARMOUR + Carry.ARMOUR_PER_BRAWN * KitchenCompat.brawn(player);
		Component arms = text("lift.detail", points);
		float hardness = Feats.hardest(player, GravitasMove.GRAB);
		int at = through(hardness);
		if (at >= 0) {
			return row("lift", text("lift"), text("lift.boulder", LADDER[at].getName()), hardness / Feats.mostHardness(),
				Component.empty().append(text("lift.boulder.detail")).append(arms));
		}
		String armour = points >= 32 ? "netherite" : points >= 28 ? "diamond" : points >= 15 ? "iron" : "chain";
		return row("lift", text("lift"), text("lift.arms", text("armour." + armour)), Math.min(1.0F, points / 32.0F), arms);
	}

	private static Row outrunning(String id, double speed, String how) {
		Runner past = RUNNERS[0], next = null;
		for (Runner runner : RUNNERS) {
			if (runner.speed() <= speed) {
				past = runner;
			} else {
				next = runner;
				break;
			}
		}
		return row(id, text(id), text("outrun", past.name(), Math.round(speed)), (float)Math.min(1.0, speed / RUNNERS[RUNNERS.length - 1].speed()),
			Component.empty().append(text(how)).append(next == null ? text("outrun.top") : text("outrun.next", next.name(), Math.round(next.speed()))));
	}

	// ---- bones ------------------------------------------------------------------------------------------------------------

	private static List<Row> bones(LocalPlayer player) {
		List<Row> rows = new ArrayList<>();
		for (BodyPart limb : LIMBS) {
			int times = ToughBones.mended(player, limb);
			boolean broken = Wounds.isBroken(player, limb);
			Component value = broken ? text("bone.broken")
				: times == 0 ? text("bone.never") : text("bone.times", times, ToughBones.MOST, Math.round(times * ToughBones.HARDER * 100.0F));
			rows.add(new Row(limb.name(), limb.displayName(), broken ? UiStyle.BAD : UiStyle.TEXT, value, times / (float)ToughBones.MOST, text("bone.detail"), List.of()));
		}
		return rows;
	}

	// ---- what waits for the night -----------------------------------------------------------------------------------------

	private static List<Row> sleep(LocalPlayer player) {
		List<Row> rows = new ArrayList<>();
		for (Map.Entry<String, Float> entry : new TreeMap<>(Rested.all(player)).entrySet()) {
			float share = Rested.share(player, entry.getKey());
			Component value = share < 0.0F ? text("list.sleep") : share >= 0.995F ? text("sleep.full") : text("sleep.share", Math.max(1, Math.round(share * 100.0F)));
			rows.add(row(entry.getKey(), waits(entry.getKey()), value, share, text("sleep.detail")));
		}
		if (rows.isEmpty()) {
			rows.add(row("none", text("sleep.none"), Component.empty(), -1.0F, text("sleep.none.detail")));
		}
		return rows;
	}

	/** What training {@code id} ({@code kind} or {@code kind/which}) is called. */
	private static Component waits(String id) {
		int slash = id.indexOf('/');
		String kind = slash < 0 ? id : id.substring(0, slash), which = slash < 0 ? "" : id.substring(slash + 1);
		switch (kind) {
			case GravitasKit.WAITS_MOVE -> {
				GravitasMove move = GravitasMove.byId(which);
				return move == null ? text("waits.other") : GravitasKit.name(move);
			}
			case "zfighter_stat" -> {
				for (int i = 0; i < ZFighterTraining.STAT_KEYS.length; i++) {
					if (which.equals(String.valueOf(i))) {
						return Component.translatable("stat.jaymospowers.zfighter." + ZFighterTraining.STAT_KEYS[i]);
					}
				}
				return text("waits.other");
			}
			case "kingdoms_attribute" -> {
				return Component.translatable("stat.jaymoskingdoms." + which);
			}
			case "mastery", "boxing", "gravitas_learn", "zfighter_tp", "zfighter_form", "kingdoms_wings", "kingdoms_weights", "kingdoms_school", "kingdoms_discipline",
				"kingdoms_form" -> {
				return text("waits." + kind);
			}
			default -> {
				return text("waits.other");
			}
		}
	}
}
