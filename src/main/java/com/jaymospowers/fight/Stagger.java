package com.jaymospowers.fight;

import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.web.KitchenCompat;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

final class Stagger {
	// The same per-fighter clock as Swing and Guard, including when a test advances a bout by hand.
	private static final WeakHashMap<LivingEntity, Integer> REEL = new WeakHashMap<>();

	static boolean reeling(LivingEntity body) {
		// Dodge checks eligibility on both sides. Only the server owns the combat timers.
		if (body.level().isClientSide()) {
			return DarktideStatus.stunned(body);
		}
		return Posture.broken(body) || body.tickCount < REEL.getOrDefault(body, 0);
	}

	static void hit(Swing swing, LivingEntity body, int part) {
		if (!body.isAlive()) {
			return;
		}
		if (Posture.broken(body)) {
			if (Unparryable.heavy(swing) && limp(body, swing.owner)) {
				Tripped.clear(body);
			}
			return;
		}
		if (!FightModules.STAGGER) {
			return;
		}
		float weight = BladeSweep.power(swing);
		int ticks = Math.clamp(Math.round(weight * 0.6F), 2, 10);
		switch (part) {
			case Dismember.HEAD -> ticks += ticks / 2;
			case Dismember.LEFT_ARM, Dismember.RIGHT_ARM -> {
				Guard.drop(body);
				Swing.cut(body);
				ticks = Math.max(1, ticks / 2);
			}
			case Dismember.LEFT_LEG, Dismember.RIGHT_LEG -> {
				body.setSprinting(false);
				body.setDeltaMovement(body.getDeltaMovement().multiply(0.35, 1, 0.35));
				body.syncVelocity = true;
			}
			default -> { }
		}
		REEL.merge(body, body.tickCount + ticks, Math::max);
		DarktideStatus.stun(body, ticks);
	}

	static void fall(LivingEntity body, LivingEntity attacker, boolean heavy) {
		Swing.cut(body);
		if (heavy && limp(body, attacker)) {
			DarktideStatus.stun(body, Posture.BREAK_TICKS);
		} else if (FightModules.STAGGER && !Tripped.knockDown(body, Posture.BREAK_TICKS)) {
			DarktideStatus.stun(body, Posture.BREAK_TICKS);
		}
	}

	private static boolean limp(LivingEntity body, LivingEntity attacker) {
		if (!FightModules.RAGDOLLS) {
			return false;
		}
		Vec3 push = body.position().subtract(attacker.position()).multiply(1, 0, 1).normalize().scale(0.55);
		if (body instanceof ServerPlayer player) {
			return KitchenCompat.knockedLimp(player, push.x, 0.22, push.z);
		}
		return body instanceof Mob mob && KitchenCompat.knockBackLimp(mob, push.x, 0.22, push.z);
	}
}
