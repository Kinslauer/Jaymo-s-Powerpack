package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.power.zfighter.ZFighterNpcs;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * What the four at Longbone's dig say ({@link LongboneCrew}): before it wakes, when each of them knows a piece of it and only Wendle will
 * start the drill, and after, when nobody will. Words: {@code lang/parts/longbone_wakes.json}.
 */
public final class LongboneTalk {
	static final String KEY = "talk.jaymospowers.longbone.";
	/** What can be asked of each of them, before and after ("opt.<who>.<this>" and "<who>.<this>"). */
	static final List<String> BEFORE = List.of("one", "two"), AFTER = List.of("after.one", "after.two");
	/** What everyone opens with once somebody has run ("<who>.<this>"). */
	static final String RAN = "ran";
	/** And once it has held somebody ("<who>.<this>"). */
	static final String HELD = "held";
	/** And once the bit's out ("<who>.<this>"), and what can be asked of them then: the rest of what they had to say was about its being in. */
	static final String OUT = "out";
	static final List<String> SINCE = List.of("out.one");
	/** And once it has turned over. */
	static final String OVER = "over";
	static final List<String> LAST = List.of("over.one");

	private LongboneTalk() {
	}

	/** {@code player} talks to {@code npc}. False if they aren't one of the four. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		LongboneCrew.Who who = LongboneCrew.who(npc);
		if (who == null) {
			return false;
		}
		net.minecraft.server.MinecraftServer server = player.level().getServer();
		menu(player, npc, who, Component.translatable(KEY + who.key() + "." + (!LongboneDig.woken(server) ? "first" : LongboneTurn.turned(server) ? OVER : LongboneSplinter.out(server) ? OUT : LongboneShelter.held(server) ? HELD : LongboneRun.ran(server) ? RAN : "after")));
		return true;
	}

	private static void menu(ServerPlayer player, LivingEntity npc, LongboneCrew.Who who, Component words) {
		if (!npc.isAlive()) {
			return;
		}
		boolean woken = LongboneDig.woken(player.level().getServer());
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		boolean out = LongboneSplinter.out(player.level().getServer()), over = LongboneTurn.turned(player.level().getServer());
		for (String what : over ? LAST : out ? SINCE : woken ? AFTER : BEFORE) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt." + who.key() + "." + what, true, () -> menu(player, npc, who, Component.translatable(KEY + who.key() + "." + what))));
		}
		if (who == LongboneCrew.Who.WENDLE && !woken) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.start", true, () -> LongboneDig.wakes(player)));
		}
		boolean ran = LongboneRun.ran(player.level().getServer()), held = LongboneShelter.held(player.level().getServer());
		boolean busy = LongboneDig.busy();
		if (who == LongboneCrew.Who.WENDLE && woken && !ran && !held && !out && !busy) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.pull", true, () -> ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "wendle.pull"),
				List.of(ZFighterNpcs.Option.of(KEY + "opt.pull.go", true, () -> begins(player, npc, who, false)),
					ZFighterNpcs.Option.of(KEY + "opt.pull.no", true, () -> menu(player, npc, who, Component.translatable(KEY + "wendle.pull.no")))))));
		}
		if (who == LongboneCrew.Who.TATTER && ran && !held && !out && !busy) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.ask", true, () -> ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "tatter.ask"),
				List.of(ZFighterNpcs.Option.of(KEY + "opt.ask.go", true, () -> asks(player, npc, who, false)),
					ZFighterNpcs.Option.of(KEY + "opt.ask.no", true, () -> menu(player, npc, who, Component.translatable(KEY + "tatter.ask.no")))))));
		}
		if (who == LongboneCrew.Who.WENDLE && held && !out && !busy) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.splinter", true, () -> ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "wendle.splinter"),
				List.of(ZFighterNpcs.Option.of(KEY + "opt.splinter.go", true, () -> hauls(player, npc, who, false)),
					ZFighterNpcs.Option.of(KEY + "opt.splinter.no", true, () -> menu(player, npc, who, Component.translatable(KEY + "wendle.splinter.no")))))));
		}
		if (who == LongboneCrew.Who.WENDLE && out && !busy) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.splinter.again", true, () -> hauls(player, npc, who, true)));
		}
		if (who == LongboneCrew.Who.TATTER && out && !over) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.turn", true, () -> menu(player, npc, who, Component.translatable(KEY + "tatter.turn"))));
		}
		if (who == LongboneCrew.Who.TATTER && over && !LongboneTurn.waitsAgain()) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.turn.again", true, () -> {
				LongboneTurn.again();
				menu(player, npc, who, Component.translatable(KEY + "tatter.turn.again"));
			}));
		}
		if (who == LongboneCrew.Who.TATTER && held && !busy) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.hand.again", true, () -> asks(player, npc, who, true)));
		}
		if (who == LongboneCrew.Who.LATHE && ran) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.run.again", true, () -> begins(player, npc, who, true)));
		}
		if (who == LongboneCrew.Who.LATHE && woken) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.again", true, () -> {
				if (!LongboneDig.again(player)) {
					menu(player, npc, who, Component.translatable(KEY + "lathe.wait"));
				}
			}));
		}
		ZFighterNpcs.ask(player, npc, words, options);
	}

	private static void hauls(ServerPlayer player, LivingEntity npc, LongboneCrew.Who who, boolean alone) {
		if (!LongboneSplinter.begins(player, alone)) {
			menu(player, npc, who, Component.translatable(KEY + who.key() + ".wait"));
		}
	}

	private static void asks(ServerPlayer player, LivingEntity npc, LongboneCrew.Who who, boolean alone) {
		if (!LongboneShelter.begins(player, alone)) {
			menu(player, npc, who, Component.translatable(KEY + who.key() + ".wait"));
		}
	}

	private static void begins(ServerPlayer player, LivingEntity npc, LongboneCrew.Who who, boolean alone) {
		if (!LongboneRun.begins(player, alone)) {
			menu(player, npc, who, Component.translatable(KEY + who.key() + ".wait"));
		}
	}
}
