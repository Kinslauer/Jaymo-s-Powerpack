package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterNpcs.Option;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import org.jspecify.annotations.Nullable;

/**
 * Talking to the {@link Solmeri}: they look down on whoever asks, give away as little as they can, and let slip that a warrior
 * will fight for the right to stay ({@link SolmereDuel}). A warrior is asked for that duel here, the ruler for the throne
 * ({@link SolmereThrone}); to whoever holds it they speak otherwise. A kind word about their golden arms is the one thing any of
 * them will warm to ({@link SolmereArms}).
 */
public final class SolmereTalk {
	private SolmereTalk() {
	}

	/** {@code npc}'s talk screen for {@code player}; always true. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (!(npc instanceof PathfinderMob mob)) {
			return false;
		}
		if (SolmereScouts.talk(player, mob) || SolmereChild.talk(player, mob) || SolmereBell.talk(player, mob) || SolmereCameDown.talk(player, mob) || SolmereTesters.talk(player, mob) || SolmereCampaign.talk(player, mob)) {
			return true;
		}
		if (SolmereVisitors.crossed(player)) {
			ask(player, mob, "talk.crossed", 2, List.of());
			return true;
		}
		// (Andy's story picks, 2026-12-25) one who thinks you may be the child they lost
		if (SolmereReturn.talk(player, mob)) {
			return true;
		}
		SolmereReturn.Words kin = SolmereReturn.words(player, mob);
		if (Solmeri.child(npc)) {
			Component rang = SolmereBell.after(player, mob);
			if (rang != null) {
				ZFighterNpcs.ask(player, mob, rang, List.of(arms(player, mob, "hands", "child")));
				return true;
			}
			ask(player, mob, kin != null ? kin.key() : "talk.child", 4, List.of(arms(player, mob, "hands", "child")));
			return true;
		}
		int standing = Solmeri.standing(npc);
		if (SolmereThrone.holds(player)) {
			List<Option> options = new ArrayList<>();
			seal(player, mob, options);
			SolmereWatch.taken(player, mob, options);
			if (standing == Solmeri.RULER) {
				if (SolmereCampaign.asksOf(player, mob)) {
					return true;
				}
				SolmereCampaign.keptOptions(player, mob, options);
				options.add(answer(player, mob, "horn"));
				options.add(answer(player, mob, "rivals"));
			}
			options.add(arms(player, mob, "arms", null));
			measure(player, mob, options);
			ask(player, mob, standing == Solmeri.RULER ? "talk.kneels" : "talk.obeys", standing == Solmeri.RULER ? 2 : 4, options);
			return true;
		}
		boolean earned = SolmereVisitors.earned(player);
		List<Option> options = new ArrayList<>();
		seal(player, mob, options);
		// ((Andy's pick m2) one of the blood is believed here, whoever they tell)
		SolmereWatch.taken(player, mob, options);
		if (standing == Solmeri.RULER) {
			if (earned) {
				options.add(Option.of("talk.jaymospowers.solmeri.ask.throne", SolmereThrone.mayAsk(player, npc), () -> {
					if (SolmereThrone.mayAsk(player, npc)) {
						Solmeri.say(npc, Solmeri.line(npc, "throne.asked", 2));
						SolmereThrone.begin(player, mob);
					}
				}));
				options.add(arms(player, mob, "arms", null));
			}
			ask(player, mob, kin != null ? kin.key() : earned ? "talk.ruler" : "talk.ruler_stranger", kin != null ? kin.ways() : 2, options);
			return true;
		}
		// (Andy: "another talk option to ask what they are doing there")
		boolean aboard = Solmeri.sails(npc) && npc.isPassenger();
		options.add(answer(player, mob, "here", aboard ? "here.ship" : player.level().dimension() == Solmere.LEVEL ? "here.home" : "here.away"));
		options.add(answer(player, mob, "who"));
		options.add(answer(player, mob, "hidden"));
		// (Andy, 2026-12-24: they scoff at anyone who would call what others have "power" at all)
		options.add(answer(player, mob, "powers"));
		// (Andy's picks, 2026-12-24) the lodestones: their due, but it does not count for pride; only the gold counts
		options.add(answer(player, mob, "lodestones"));
		options.add(arms(player, mob, "arms", null));
		measure(player, mob, options);
		if (!earned) {
			options.add(answer(player, mob, "stay"));
		}
		// (one born to the blood has leave to stay, and may still want to have won it)
		if (standing == Solmeri.WARRIOR && !SolmereVisitors.of(player).earned()) {
			options.add(Option.of("talk.jaymospowers.solmeri.ask.duel", SolmereDuel.mayAsk(player, npc), () -> {
				if (SolmereDuel.mayAsk(player, npc)) {
					SolmereDuel.begin(player, mob);
					Solmeri.say(npc, Solmeri.line(npc, "duel.asked", 3));
				}
			}));
		}
		if (aboard) {
			// (one of a ship's crew, at their post: asked what they do up here, they say so first)
			ask(player, mob, "talk.aboard", 4, options);
			return true;
		}
		Component letter = SolmereHearing.after(player, mob);
		if (letter == null) {
			letter = SolmereBell.after(player, mob);
		}
		if (letter != null) {
			ZFighterNpcs.ask(player, mob, letter, options);
			return true;
		}
		// (what is on everyone's mind: that you turned one of them away, or that you're one of theirs from elsewhere)
		String said = SolmereTesters.refused(player) && npc.getRandom().nextBoolean() ? "talk.refused" : null;
		if (said == null) {
			// ((Andy's pick m2) a camp beaten under the scouts' eyes, or one run from: everyone has heard)
			said = SolmereWatch.said(player, mob);
		}
		if (said == null && kin != null) {
			ask(player, mob, kin.key(), kin.ways(), options);
			return true;
		}
		ask(player, mob, said != null ? said : earned ? "talk.earned" : standing == Solmeri.WARRIOR ? "talk.warrior" : "talk.stranger", 4, options);
		return true;
	}

	/** The unanswered letter, held up by whoever carries it. */
	private static void seal(ServerPlayer player, PathfinderMob npc, List<Option> options) {
		Option seal = SolmereHearing.seal(player, npc);
		if (seal != null) {
			options.add(seal);
		}
	}

	/** Measuring arms, offered to a player who has the gold too. */
	private static void measure(ServerPlayer player, PathfinderMob npc, List<Option> options) {
		if (SolmereArms.strong(player)) {
			options.add(Option.of("talk.jaymospowers.solmeri.ask.measure", SolmereArms.mayMeasure(player, npc), () -> SolmereArms.measure(player, npc)));
		}
	}

	/** Something {@code player} can ask {@code npc}, and what they get for it. */
	private static Option answer(ServerPlayer player, PathfinderMob npc, String about) {
		return answer(player, npc, about, about);
	}

	/** {@link #answer}, where what they say ({@code said}) goes by more than what was asked. */
	private static Option answer(ServerPlayer player, PathfinderMob npc, String about, String said) {
		return Option.of("talk.jaymospowers.solmeri.ask." + about, true, () -> ZFighterNpcs.ask(player, npc, Solmeri.line(npc, "answer." + said, 3),
			List.of(Option.of("talk.jaymospowers.zfighter.back", true, () -> talk(player, npc)))));
	}

	/**
	 * A kind word about {@code npc}'s arms: they hold them out, the gold catches the light, and what they say goes by how far it
	 * reaches ({@code as}: this, however far).
	 */
	private static Option arms(ServerPlayer player, PathfinderMob npc, String asked, @Nullable String as) {
		return Option.of("talk.jaymospowers.solmeri.ask." + asked, SolmereArms.reach(npc) >= 0, () -> {
			SolmereArms.glint(npc);
			SolmereArms.kindWord(player, npc);
			ZFighterNpcs.ask(player, npc, Solmeri.line(npc, "answer.arms." + (as != null ? as : SolmereArms.broken(npc) ? "broken" : Math.max(0, SolmereArms.reach(npc))), 3),
				List.of(Option.of("talk.jaymospowers.zfighter.back", true, () -> talk(player, npc))));
		});
	}

	private static void ask(ServerPlayer player, PathfinderMob npc, String key, int n, List<Option> options) {
		// (one with a broken plate has it on their mind, whatever they are asked)
		boolean gripes = !key.equals("talk.crossed") && SolmereArms.broken(npc) && npc.getRandom().nextBoolean();
		Component words = gripes ? Solmeri.line(npc, "arms.broken", 8) : Solmeri.line(npc, key, n);
		ZFighterNpcs.ask(player, npc, words, options);
	}
}
