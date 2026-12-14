package com.jaymospowers.power.web;

import com.jaymospowers.compat.ClashMoveSet;
import com.jaymospowers.compat.ComboClashCompat;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * Webbed Fists ({@link WebStrength#fistsOn}) in Combo Clash's 4-hit string (Andy, 2026-11-29). Bare-handed with the
 * fists coated, each blow of the string is one of the five ({@link WebFistCombo}), posed as it starts: the first three
 * step through the jab, kick, uppercut and twist, each string picking up where the last left off, and the fourth is the
 * crush. Each lands as that blow does (the stick and its slowing, the third blow's cocoon, the extra damage and shove, a
 * webbed foe staggered), Combo Clash keeping the timing, reach, damage and its soft finisher throw. A blow out of a
 * forward dash is a lunge.
 */
public final class WebClash {
	/** The light blows (the first four of the five) and the crush, as {@link WebFistCombo#blow} numbers them. */
	static final int LIGHT_BLOWS = WebFistCombo.BLOWS - 1, CRUSH = WebFistCombo.BLOWS;

	private static final class State {
		int light;
		/** The blow under way (1 to 5; 0 for none) and the foes it has already landed on. */
		int blow;
		final Set<Integer> hit = new HashSet<>();
	}

	private static final Map<UUID, State> STATES = new HashMap<>();

	public static final ClashMoveSet SET = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			State state = STATES.get(player.getUUID());
			if (!WebStrength.fistsOn(player) || !player.getMainHandItem().isEmpty()) {
				if (state != null) {
					state.blow = 0;
				}
				return ComboClashCompat.NOT_OURS;
			}
			if (state == null) {
				state = new State();
				STATES.put(player.getUUID(), state);
			}
			state.blow = blow.fourth() ? CRUSH : Math.floorMod(state.light++, LIGHT_BLOWS) + 1;
			state.hit.clear();
			// (the Within: jab, kick, uppercut, twist, crush, combat.moves.MoveData)
			com.jaymospowers.combat.moves.MoveData.thrown(player, "power_strings", 5 + state.blow);
			WebFistCombo.pose(player, state.blow);
			return blow.outOfDash() && player.onGround() ? ComboClashCompat.LUNGE : ComboClashCompat.THROWN;
		}

		@Override
		public void cancelled(ServerPlayer player) {
			State state = STATES.get(player.getUUID());
			if (state != null && state.blow > 0) {
				state.blow = 0;
				WebFistCombo.unpose(player);
			}
		}

		@Override
		public void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
			State state = STATES.get(player.getUUID());
			if (state != null && state.blow > 0 && !state.hit.contains(target.getId()) && WebStrength.fistsOn(player)) {
				// the hit event didn't see it as a punch: the fists stick all the same
				WebStrength.clashHit(player, target);
			}
		}
	};

	private WebClash() {
	}

	static void init() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> STATES.remove(handler.player.getUUID()));
	}

	/**
	 * From {@link WebStrength}'s sticky hit: which of the five {@code player}'s blow on {@code target} is, when it's a blow
	 * of Combo Clash's string that hasn't yet landed on it (it's marked landed now); -1 if that blow already landed on it
	 * (nothing more to do); 0 when it isn't a blow of the string.
	 */
	static int blowOn(ServerPlayer player, LivingEntity target) {
		State state = STATES.get(player.getUUID());
		if (state == null || state.blow <= 0 || !ComboClashCompat.ownedBy(player, SET)) {
			return 0;
		}
		return state.hit.add(target.getId()) ? state.blow : -1;
	}
}
