package com.jaymospowers.power.cryo;

import com.jaymospowers.compat.KitchenSnow;
import com.jaymospowers.core.Powers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/**
 * V held in Snow mode, the snowball barrage (Andy's pick, 2026-12-24): after the tap's fan of five, snowballs made from the
 * cold fly from alternate hands for as long as V is held, coating whoever they hit and never hurting. It costs hunger a
 * throw and stops when you're too hungry. Kitchen throws the balls ({@link KitchenSnow}).
 */
public final class CryoBarrage {
	/** Held this long (ticks) before the first ball, then a ball every this many ticks, from the other hand each time. */
	static final int HOLD_FOR = 8, EVERY = 4;
	/** Hunger a ball; at or below this food it stops. */
	static final float EXHAUSTION = 0.12F;
	static final int MIN_FOOD = 6;

	private static final class Hold {
		long next;
		boolean left;
	}

	private static final Map<UUID, Hold> HOLDS = new HashMap<>();

	private CryoBarrage() {
	}

	/** V went down in Snow mode. */
	static void hold(ServerPlayer player) {
		if (!KitchenSnow.present() || CryoPower.spent(player, MIN_FOOD)) {
			return;
		}
		Hold hold = new Hold();
		hold.next = player.level().getGameTime() + HOLD_FOR;
		HOLDS.put(player.getUUID(), hold);
	}

	/** V came up (or the power went). */
	static void release(ServerPlayer player) {
		HOLDS.remove(player.getUUID());
	}

	static void tick(ServerPlayer player) {
		Hold hold = HOLDS.get(player.getUUID());
		if (hold == null) {
			return;
		}
		if (!player.isAlive() || player.isSpectator() || !Powers.has(player, CryoPower.INSTANCE) || !CryoPower.snow(player)
			|| CryoPower.spent(player, MIN_FOOD)) {
			release(player);
			return;
		}
		long now = player.level().getGameTime();
		if (now < hold.next) {
			return;
		}
		hold.next = now + EVERY;
		KitchenSnow.barrage(player, hold.left);
		hold.left = !hold.left;
		player.causeFoodExhaustion(EXHAUSTION);
	}

	static void clear() {
		HOLDS.clear();
	}
}
