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

	private LongboneTalk() {
	}

	/** {@code player} talks to {@code npc}. False if they aren't one of the four. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		LongboneCrew.Who who = LongboneCrew.who(npc);
		if (who == null) {
			return false;
		}
		menu(player, npc, who, Component.translatable(KEY + who.key() + (LongboneDig.woken(player.level().getServer()) ? ".after" : ".first")));
		return true;
	}

	private static void menu(ServerPlayer player, LivingEntity npc, LongboneCrew.Who who, Component words) {
		if (!npc.isAlive()) {
			return;
		}
		boolean woken = LongboneDig.woken(player.level().getServer());
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (String what : woken ? AFTER : BEFORE) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt." + who.key() + "." + what, true, () -> menu(player, npc, who, Component.translatable(KEY + who.key() + "." + what))));
		}
		if (who == LongboneCrew.Who.WENDLE && !woken) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.start", true, () -> LongboneDig.wakes(player)));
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
}
