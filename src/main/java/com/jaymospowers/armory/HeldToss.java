package com.jaymospowers.armory;

import com.jaymospowers.ground.ThrownRocks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Things thrown from the hand by holding use and letting go, with a rock's wind-up (Andy: oils, bombs, the oil sash and
 * throwing cards should be "hold click, with a windup animation like rocks", one throw input for everything): use draws
 * the main arm back ({@link ThrownRocks#hurling}, drawn for everyone by RockThrowPose), and letting go once it's back
 * ({@link #WIND_TICKS}) throws, a little harder the longer it was held ({@link ThrowPower}); let go sooner and the arm
 * comes back down with nothing thrown. Each item asks this from its {@code use}, {@code onUseTick} and {@code releaseUsing}.
 */
public final class HeldToss {
	/** The wind-up: the shortest hold that throws (ticks). */
	public static final int WIND_TICKS = 8;
	/** How long the use may be held. */
	public static final int USE_TICKS = 72000;

	private HeldToss() {
	}

	/** Use pressed: the hold begins and the arm draws back. */
	public static InteractionResult start(Player player, InteractionHand hand) {
		player.startUsingItem(hand);
		if (player instanceof ServerPlayer server) {
			ThrownRocks.hurling(server, WIND_TICKS);
		}
		return InteractionResult.CONSUME;
	}

	/** Each tick held ({@code held} ticks so far): the arm stays back; a click when the throw is fully drawn. */
	public static void tick(LivingEntity user, int held) {
		if (user instanceof ServerPlayer server) {
			ThrownRocks.hurlKept(server);
			ThrowPower.drawing(server, held, WIND_TICKS);
		}
	}

	/**
	 * Use let go after {@code held} ticks: the draw to throw with (0 at the wind-up, 1 fully drawn), the arm whipping
	 * through; or -1 when it was let go before the wind-up (the arm comes back down, nothing thrown).
	 */
	public static float release(LivingEntity user, int held) {
		if (held < WIND_TICKS) {
			if (user instanceof ServerPlayer server) {
				ThrownRocks.hurlDropped(server);
			}
			return -1.0F;
		}
		if (user instanceof ServerPlayer server) {
			ThrownRocks.hurled(server);
		}
		return ThrowPower.charge(held, WIND_TICKS);
	}

	/** The throw's speed, times the item's own, for {@code charge} ({@link #release}). */
	public static float speed(Player player, float charge) {
		return ThrowPower.speed(player, charge);
	}
}
