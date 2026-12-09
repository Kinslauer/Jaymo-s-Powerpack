package com.jaymospowers.power.gravity;

import com.jaymospowers.combat.HitStreak;
import com.jaymospowers.core.Powers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * Power parity 4 (Andy's picks, 2026-12-09), "Hit them while they float": a foe held by Lift takes your blows where it
 * hangs (no knockback while lifted, {@code mixin.LiftedStillMixin}), and once you've landed one on it, B no longer yanks
 * it in for the gut punch but slams it down ({@link GravityPower#juggleSlam}): {@link #LEAST} damage and
 * {@link #PER_BLOW} more for each blow in your streak ({@link HitStreak}), up to {@link #MOST}. Before any blow lands,
 * R+B is still the gut punch.
 */
public final class GravityJuggle {
	/** The slam's damage: the least, what each blow in the streak adds, and the most. */
	static final float LEAST = 6.0F, PER_BLOW = 1.5F, MOST = 15.0F;

	/** The creature (entity id) each player last struck while their Lift held it, and when. */
	private record Struck(int target, long at) {
	}

	private static final Map<UUID, Struck> STRUCK = new HashMap<>();

	private GravityJuggle() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (!(source.getEntity() instanceof ServerPlayer player) || source.getDirectEntity() != player || victim == player
				|| GravityPower.crushing || !Powers.has(player, GravityPower.INSTANCE)) {
				return;
			}
			Integer grip = player.getAttached(GravityPower.GRIP);
			if (grip != null && grip == victim.getId() && victim.getAttached(GravityPower.LIFTED) != null) {
				STRUCK.put(player.getUUID(), new Struck(victim.getId(), player.level().getGameTime()));
			}
		});
	}

	/** Whether {@code player} has struck {@code target} while holding it, with the streak still running. */
	static boolean struck(ServerPlayer player, LivingEntity target) {
		Struck struck = STRUCK.get(player.getUUID());
		return struck != null && struck.target() == target.getId() && player.level().getGameTime() - struck.at() <= HitStreak.LAPSE_TICKS
			&& HitStreak.count(player) > 0;
	}

	/** The slam's damage for {@code player}'s streak just now. */
	static float damage(ServerPlayer player) {
		return Math.min(MOST, LEAST + PER_BLOW * HitStreak.count(player));
	}

	static void spent(ServerPlayer player) {
		STRUCK.remove(player.getUUID());
	}

	static void clear() {
		STRUCK.clear();
	}
}
