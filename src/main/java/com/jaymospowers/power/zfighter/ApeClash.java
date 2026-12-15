package com.jaymospowers.power.zfighter;

import com.jaymospowers.compat.ClashMoveSet;
import com.jaymospowers.compat.ComboClashCompat;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;

/**
 * The Great Ape's swipes ({@link ApeMoves#swipe}) in Combo Clash's 4-hit string (Andy, 2026-11-29). Each of the first
 * three blows is a wide arm swipe, left and right in turn; the fourth is the two-handed overhead slam. Combo Clash's own
 * blow strikes the foe in its reach (its timing and damage, its soft finisher throw), and as it lands the swipe's sweep
 * catches everyone else across his front out to the swipe's reach, flung across the arc as a swipe flings them. His
 * held tap of the attack key is still the ape smash and grab ({@code ApeSmashClient}), not a held blow.
 */
public final class ApeClash {
	/** Whether each ape's blow under way swipes from the left arm. */
	private static final Map<UUID, Boolean> LEFT = new HashMap<>();

	public static final ClashMoveSet SET = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			if (!ZFighterLineage.ape(player) || !ApeMoves.able(player, ZFighterPower.live(player))) {
				return ComboClashCompat.NOT_OURS;
			}
			long now = player.level().getGameTime();
			boolean left = ApeMoves.nextLeft(player);
			LEFT.put(player.getUUID(), left);
			int kind = blow.fourth() ? ApeMoves.GROUND_SLAM : left ? ApeMoves.SWIPE_LEFT : ApeMoves.SWIPE_RIGHT;
			player.setAttached(ApeMoves.ACTION, new ApeMoves.Action(kind, now));
			com.jaymospowers.combat.moves.MoveData.thrown(player, "power_strings", blow.fourth() ? 1 : 0);
			return ComboClashCompat.THROWN;
		}

		@Override
		public void cancelled(ServerPlayer player) {
			if (LEFT.remove(player.getUUID()) != null) {
				player.removeAttached(ApeMoves.ACTION);
			}
		}

		@Override
		public void reach(ServerPlayer player) {
			Boolean left = LEFT.remove(player.getUUID());
			if (left != null && ZFighterLineage.ape(player)) {
				ApeMoves.swipeArc(player, ZFighterPower.live(player), left, ZFighterCombo.CLASH_REACH);
			}
		}
	};

	private ApeClash() {
	}

	static void init() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LEFT.remove(handler.player.getUUID()));
	}
}
