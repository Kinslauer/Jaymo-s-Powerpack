package com.jaymospowers.fight;

import com.jaymospowers.stamina.Feathers;
import java.util.UUID;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Only an answer parried by the same opponent continues a duel. An ordinary parry remains free. */
final class Ripostes {
	private record Answer(UUID opponent, int depth, int until) {
	}

	private static final Map<LivingEntity, Answer> ANSWERS = new com.google.common.collect.MapMaker().weakKeys().makeMap();
	private static final Map<LivingEntity, Integer> LOCKED = new com.google.common.collect.MapMaker().weakKeys().makeMap();

	private static java.lang.ref.WeakReference<LivingEntity> predicted = new java.lang.ref.WeakReference<>(null);
	private static int predictedUntil;

	static void predict(LivingEntity player) {
		predicted = new java.lang.ref.WeakReference<>(player);
		predictedUntil = player.tickCount + Guard.PARRY_TICKS;
	}

	static boolean locked(LivingEntity owner) {
		if (owner.level().isClientSide()) {
			return owner == predicted.get() && owner.tickCount < predictedUntil;
		}
		Integer until = LOCKED.get(owner);
		if (until != null && owner.tickCount >= until) {
			LOCKED.remove(owner);
			return false;
		}
		return FightModules.RIPOSTE_CHAINS && until != null;
	}

	static boolean ready(LivingEntity owner) {
		Answer answer = ANSWERS.get(owner);
		return answer != null && owner.tickCount <= answer.until;
	}

	/** {@code owner} may answer {@code opponent} at once, {@code depth} deep in their exchange: a partner asked to, whose blow was just parried. */
	static void ready(LivingEntity owner, LivingEntity opponent, int depth) {
		LOCKED.remove(owner);
		ANSWERS.put(owner, new Answer(opponent.getUUID(), depth, owner.tickCount + Guard.RIPOSTE_TICKS));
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
