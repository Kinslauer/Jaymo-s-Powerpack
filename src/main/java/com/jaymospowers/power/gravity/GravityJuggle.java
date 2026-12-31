package com.jaymospowers.power.gravity;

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
 * {@link #PER_BLOW} more for each blow you landed on it there, up to {@link #MOST}. Before any blow lands,
 * R+B is still the gut punch.
 */
public final class GravityJuggle {
	/** The slam's damage: the least, what each blow adds, and the most. */
	static final float LEAST = 6.0F, PER_BLOW = 1.5F, MOST = 15.0F;
	/** How long after a blow the next still counts with it, and the slam is still there to be used (ticks). */
	static final int LAPSE = 100;

	/** The creature (entity id) each player last struck while their Lift held it, when, and how many blows in a row it has had. */
	private record Struck(int target, long at, int blows) {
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
				landed(player, victim);
			}
		});
	}

	/** {@code player} has landed a blow on {@code target}, which their Lift holds: one more in the row, if the last wasn't too long ago. */
	static void landed(ServerPlayer player, LivingEntity target) {
		int before = struck(player, target) ? STRUCK.get(player.getUUID()).blows() : 0;
		STRUCK.put(player.getUUID(), new Struck(target.getId(), player.level().getGameTime(), before + 1));
	}

	/** Whether {@code player} has struck {@code target} while holding it, not too long ago. */
	static boolean struck(ServerPlayer player, LivingEntity target) {
		Struck struck = STRUCK.get(player.getUUID());
		return struck != null && struck.target() == target.getId() && player.level().getGameTime() - struck.at() <= LAPSE;
	}

	/** The slam's damage for the blows {@code player} has landed. */
	static float damage(ServerPlayer player) {
		Struck struck = STRUCK.get(player.getUUID());
		return Math.min(MOST, LEAST + PER_BLOW * (struck == null ? 0 : struck.blows()));
	}

	static void spent(ServerPlayer player) {
		STRUCK.remove(player.getUUID());
	}

	static void clear() {
		STRUCK.clear();
	}
}
