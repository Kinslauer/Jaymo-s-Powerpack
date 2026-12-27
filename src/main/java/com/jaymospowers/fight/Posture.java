package com.jaymospowers.fight;

import com.jaymospowers.stamina.Feathers;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Wear survives lowering the guard. Recover after a quiet second, without ticking idle fighters. */
final class Posture {
	static final int BREAK_TICKS = 40;
	static final float CAPACITY = 30;
	private static final Map<LivingEntity, Posture> STANCES = new com.google.common.collect.MapMaker().weakKeys().makeMap();
	private float wear;
	private int last, brokenUntil;

	static boolean broken(LivingEntity body) {
		Posture stance = STANCES.get(body);
		return stance != null && body.tickCount < stance.brokenUntil;
	}

	static float wear(LivingEntity body) {
		Posture stance = STANCES.get(body);
		return stance == null ? 0 : Math.max(0, stance.wear - Math.max(0, body.tickCount - stance.last - 20) * 0.5F);
	}

	static void strain(LivingEntity body, LivingEntity attacker, float force, boolean heavy, boolean block) {
		if (broken(body)) {
			return;
		}
		// (on one leg, they're easier to put down: Andy's Branching pick, 2026-12-17)
		float load = Math.max(1, force) * (heavy ? 1.5F : 1) * (Fists.kicking(body) ? Fists.MID_KICK_POSTURE : 1);
		boolean spent = block && FightModules.GUARD_COST && body instanceof ServerPlayer player
			&& (!Feathers.spend(player, Math.max(1, Math.round(load * 0.6F * Fists.blockCost(body)))) || Feathers.exhausted(player));
		if (!FightModules.POSTURE && !spent) {
			return;
		}
		Posture stance = STANCES.computeIfAbsent(body, key -> new Posture());
		stance.wear = wear(body) + load;
		stance.last = body.tickCount;
		if (spent || stance.wear >= CAPACITY) {
			breakGuard(body, attacker, heavy);
		}
	}

	static void breakGuard(LivingEntity body, LivingEntity attacker, boolean heavy) {
		Posture stance = STANCES.computeIfAbsent(body, key -> new Posture());
		stance.wear = 0;
		stance.brokenUntil = body.tickCount + BREAK_TICKS;
		Opening.broke(body, attacker, BREAK_TICKS);
		Guard.drop(body);
		Stagger.fall(body, attacker, heavy);
	}
}
