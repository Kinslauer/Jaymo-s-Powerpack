package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterNpcs.Option;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;

/**
 * Talking to the {@link Solmeri}: they look down on whoever asks, give away as little as they can, and let slip that a warrior
 * will fight for the right to stay ({@link SolmereDuel}). A warrior is asked for that duel here, the ruler for the throne
 * ({@link SolmereThrone}). To whoever holds it they speak otherwise.
 */
public final class SolmereTalk {
	private SolmereTalk() {
	}

	/** {@code npc}'s talk screen for {@code player}; always true. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (!(npc instanceof PathfinderMob mob)) {
			return false;
		}
		if (SolmereVisitors.crossed(player)) {
			ask(player, mob, "talk.crossed", 2, List.of());
			return true;
		}
		if (Solmeri.child(npc)) {
			ask(player, mob, "talk.child", 4, List.of());
			return true;
		}
		int standing = Solmeri.standing(npc);
		if (SolmereThrone.holds(player)) {
			List<Option> options = new ArrayList<>();
			if (standing == Solmeri.RULER) {
				options.add(answer(player, mob, "horn"));
				options.add(answer(player, mob, "rivals"));
			}
			ask(player, mob, standing == Solmeri.RULER ? "talk.kneels" : "talk.obeys", standing == Solmeri.RULER ? 2 : 4, options);
			return true;
		}
		boolean earned = SolmereVisitors.of(player).earned();
		List<Option> options = new ArrayList<>();
		if (standing == Solmeri.RULER) {
			if (earned) {
				options.add(Option.of("talk.jaymospowers.solmeri.ask.throne", SolmereThrone.mayAsk(player, npc), () -> {
					if (SolmereThrone.mayAsk(player, npc)) {
						Solmeri.say(npc, Solmeri.line(npc, "throne.asked", 2));
						SolmereThrone.begin(player, mob);
					}
				}));
			}
			ask(player, mob, earned ? "talk.ruler" : "talk.ruler_stranger", 2, options);
			return true;
		}
		options.add(answer(player, mob, "who"));
		options.add(answer(player, mob, "hidden"));
		if (!earned) {
			options.add(answer(player, mob, "stay"));
			if (standing == Solmeri.WARRIOR) {
				options.add(Option.of("talk.jaymospowers.solmeri.ask.duel", SolmereDuel.mayAsk(player, npc), () -> {
					if (SolmereDuel.mayAsk(player, npc)) {
						SolmereDuel.begin(player, mob);
						Solmeri.say(npc, Solmeri.line(npc, "duel.asked", 3));
					}
				}));
			}
		}
		ask(player, mob, earned ? "talk.earned" : standing == Solmeri.WARRIOR ? "talk.warrior" : "talk.stranger", 4, options);
		return true;
	}

	/** Something {@code player} can ask {@code npc}, and what they get for it. */
	private static Option answer(ServerPlayer player, PathfinderMob npc, String about) {
		return Option.of("talk.jaymospowers.solmeri.ask." + about, true, () -> ZFighterNpcs.ask(player, npc, Solmeri.line(npc, "answer." + about, 3),
			List.of(Option.of("talk.jaymospowers.zfighter.back", true, () -> talk(player, npc)))));
	}

	private static void ask(ServerPlayer player, PathfinderMob npc, String key, int n, List<Option> options) {
		Component words = Solmeri.line(npc, key, n);
		ZFighterNpcs.ask(player, npc, words, options);
	}
}
