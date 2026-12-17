package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Followers;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Temperaments;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Kingdom Come pick t1 (2026-12-17): "The trainer coaches as you fight", and "real-fight companions call short
 * warnings too ("Behind you!", "Red, step out!")". Jaymo's Powers finds the moment and the cue ({@code combat.Coaching});
 * here is who says it and how:
 * <ul>
 * <li>A <b>coach</b> (a training partner, a drill veteran, a school master dueling their own student, a Valor teacher in a
 * spar, the Within's dummies and figures) says it in a bubble, plainly enough to follow in any tongue, in their
 * temperament's voice ({@link Voice}): warm (kindhearted, cheerful, devout), harsh (proud, hotheaded, spiteful), plain
 * for everyone else and the Within's figures.</li>
 * <li>A <b>warning</b> is shouted by the nearest companion of yours ({@link Followers#takesOrders}) within
 * {@link #WARN_RANGE} blocks, up and not the one swinging. With none near, nobody calls it.</li>
 * </ul>
 * Without Jaymo's Powers there are no cues, so nobody coaches.
 */
public final class Coaches {
	/** How near (blocks) a companion must be to call a warning. */
	static final double WARN_RANGE = 16.0;
	/** How many lines each cue has, in each voice; and each warning. */
	static final int LINES = 3;

	/** How a coach talks. */
	enum Voice {
		WARM, PLAIN, HARSH;

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** Master strikes: how often masters and veterans meet your blow with one, and how often they perfectly parry yours. */
	static final double MASTER_STRIKES = 0.25, VETERAN_STRIKES = 0.15;
	static final double MASTER_STOPS = 0.3, VETERAN_STOPS = 0.15, TRAINED_STOPS = 0.05;
	/** A blade bind's push: what each Valor rank adds, and as much again with the coat up. */
	static final double VALOR_TIP = 0.08;

	private Coaches() {
	}

	public static void register() {
		PowersCompat.onCoach(Coaches::speak);
		// (Andy's Kingdom Come pick m1) masters and veterans meet your blows with master strikes, and sometimes perfectly parry yours
		PowersCompat.masterStrikers(Coaches::masterStrikes, (npc, player) -> npc.getRandom().nextDouble() < masterStops(npc));
		// (Andy's Kingdom Come pick m3) in a blade bind NPCs push by their skill, and Valor tips anyone's push
		PowersCompat.bladeBinders(npc -> com.jaymoskingdoms.FightSkill.of(npc) / (double) com.jaymoskingdoms.FightSkill.MASTER,
			body -> com.jaymoskingdoms.Valor.has(body) ? VALOR_TIP * (com.jaymoskingdoms.Valor.rank(body) + 1)
				+ (com.jaymoskingdoms.Valor.armed(body) ? VALOR_TIP : 0.0) : 0.0);
	}

	/** How often {@code npc} meets a player's string blow with a master strike: school masters and the masterful most, veterans some. */
	static double masterStrikes(LivingEntity npc) {
		if (Schools.isMaster(npc) || com.jaymoskingdoms.FightSkill.atLeast(npc, com.jaymoskingdoms.FightSkill.MASTER)) {
			return MASTER_STRIKES;
		}
		return com.jaymoskingdoms.FightSkill.atLeast(npc, com.jaymoskingdoms.FightSkill.VETERAN) || GuardDrills.isVeteran(npc) ? VETERAN_STRIKES : 0.0;
	}

	/** How often {@code npc} perfectly parries a player's master strike. */
	static double masterStops(LivingEntity npc) {
		if (Schools.isMaster(npc) || com.jaymoskingdoms.FightSkill.atLeast(npc, com.jaymoskingdoms.FightSkill.MASTER)) {
			return MASTER_STOPS;
		}
		if (com.jaymoskingdoms.FightSkill.atLeast(npc, com.jaymoskingdoms.FightSkill.VETERAN) || GuardDrills.isVeteran(npc)) {
			return VETERAN_STOPS;
		}
		return com.jaymoskingdoms.FightSkill.atLeast(npc, com.jaymoskingdoms.FightSkill.TRAINED) ? TRAINED_STOPS : 0.0;
	}

	/** Says {@code call}'s cue to {@code player}: a coach's line, or a companion's warning. True if it was said. */
	static boolean speak(ServerPlayer player, Map.Entry<LivingEntity, String> call) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		LivingEntity who = call.getKey();
		String cue = call.getValue();
		if (cue.startsWith("warn.")) {
			Villager companion = companion(level, player, who);
			if (companion == null) {
				return false;
			}
			Component words = Component.translatable("coach.jaymoskingdoms." + cue + "." + level.getRandom().nextInt(LINES));
			Speech.sayPlainly(level, companion, player, words, Speech.YELLOW);
			return true;
		}
		if (!who.isAlive() || who.isRemoved() || who.level() != level || Downed.isDowned(who)) {
			return false;
		}
		// a cue with something to name in it: "line.high" is the line cue, naming the high line
		int dot = cue.indexOf('.');
		String base = dot < 0 ? cue : cue.substring(0, dot);
		String key = "coach.jaymoskingdoms." + base + "." + voiceOf(who).key() + "." + level.getRandom().nextInt(LINES);
		Component words = dot < 0 ? Component.translatable(key)
			: Component.translatable(key, Component.translatable("coach.jaymoskingdoms.side." + cue.substring(dot + 1)));
		Speech.sayPlainly(level, who, player, words, Speech.GOLD);
		// (Andy's Kingdom Come pick a2) and those watching may cheer or jeer
		com.jaymoskingdoms.YardLife.coached(level, player, who, cue);
		return true;
	}

	/** {@code coach}'s voice, by their temperament ({@link Temperaments}). */
	static Voice voiceOf(LivingEntity coach) {
		Temperaments.Temperament t = Temperaments.of(coach);
		if (t == null) {
			return Voice.PLAIN;
		}
		return switch (t) {
			case KINDHEARTED, CHEERFUL, DEVOUT -> Voice.WARM;
			case PROUD, HOTHEADED, SPITEFUL -> Voice.HARSH;
			default -> Voice.PLAIN;
		};
	}

	/** The nearest companion of {@code player}'s able to call out: up, awake, near, and not {@code attacker}. */
	private static @Nullable Villager companion(ServerLevel level, ServerPlayer player, LivingEntity attacker) {
		Villager best = null;
		double bestD = WARN_RANGE * WARN_RANGE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(WARN_RANGE),
			v -> v != attacker && v.isAlive() && !v.isSleeping() && !v.isBaby())) {
			double d = v.distanceToSqr(player);
			if (d < bestD && !Downed.isDowned(v) && Followers.takesOrders(v, player)) {
				best = v;
				bestD = d;
			}
		}
		return best;
	}
}
