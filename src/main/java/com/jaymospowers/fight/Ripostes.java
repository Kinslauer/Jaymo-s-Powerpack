package com.jaymospowers.fight;

import com.jaymospowers.stamina.Feathers;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Only an answer parried by the same opponent continues a duel. An ordinary parry remains free. */
final class Ripostes {
	private record Answer(UUID opponent, int depth, int until) {
	}

	private static final WeakHashMap<LivingEntity, Answer> ANSWERS = new WeakHashMap<>();
	private static final WeakHashMap<LivingEntity, Integer> LOCKED = new WeakHashMap<>();

	static boolean locked(LivingEntity owner) {
		return FightModules.RIPOSTE_CHAINS && !owner.level().isClientSide() && owner.tickCount < LOCKED.getOrDefault(owner, 0);
	}

	static boolean ready(LivingEntity owner) {
		Answer answer = ANSWERS.get(owner);
		return answer != null && owner.tickCount <= answer.until;
	}

	static void take(Swing swing) {
		Answer answer = ANSWERS.remove(swing.owner);
		boolean live = answer != null && swing.owner.tickCount <= answer.until;
		swing.riposteDepth = live ? answer.depth : 0;
		swing.answerTo = live ? answer.opponent : null;
	}

	static boolean answer(LivingEntity defender, Swing attack) {
		if (!FightModules.RIPOSTE_CHAINS) {
			return true;
		}
		int depth = defender.getUUID().equals(attack.answerTo) ? attack.riposteDepth : 0;
		if (depth > 0 && defender instanceof ServerPlayer player && !Feathers.spend(player, 2 * depth)) {
			Posture.breakGuard(defender, attack.owner, false);
			return false;
		}
		ANSWERS.put(defender, new Answer(attack.owner.getUUID(), depth + 1, defender.tickCount + Guard.RIPOSTE_TICKS));
		LOCKED.put(attack.owner, attack.owner.tickCount + Guard.PARRY_TICKS);
		return true;
	}
}
