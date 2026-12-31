package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.compat.KingdomsCompat;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * What a body can do now, for the leveling window's page about it (Andy's Solmeri picks, 2026-12-26: "The hardest block you break,
 * the heaviest thing you lift and what you can outrun"). Everything here is worked out from the rules the moves themselves go by,
 * and works on both sides.
 */
public final class Feats {
	/** Blocks a second walked for each point of movement speed (a tenth of a point is a person's 4.3), and how much faster a sprint is. */
	private static final double A_POINT = 43.17, SPRINT = 1.3;
	/** The moves that break what they hit, hardest first where they are as strong. */
	private static final GravitasMove[] BREAKING = {GravitasMove.SONIC_PUNCH, GravitasMove.DASH, GravitasMove.THUNDERCLAP};

	private Feats() {
	}

	/** Whether {@code player} has the gold in their arms, and what goes with it. */
	public static boolean golden(Player player) {
		return GravitasKit.has(player);
	}

	/** The move of {@code player}'s that breaks the hardest blocks; null with none that breaks any. */
	public static @Nullable GravitasMove breaker(Player player) {
		GravitasMove best = null;
		for (GravitasMove move : BREAKING) {
			if (golden(player) && GravitasKit.of(player).knows(move) && (best == null || GravitasKit.strength(player, move) > GravitasKit.strength(player, best))) {
				best = move;
			}
		}
		return best;
	}

	/** The hardness {@code player}'s {@code move} goes through; 0 for a move they don't know. */
	public static float hardest(Player player, @Nullable GravitasMove move) {
		if (move == null || !golden(player) || !GravitasKit.of(player).knows(move)) {
			return 0.0F;
		}
		float strength = GravitasKit.strength(player, move);
		// (a boulder torn out: stone from the first day)
		return move == GravitasMove.GRAB ? Boulders.hardest(strength) : GravitasActs.HARDEST * strength;
	}

	/** The hardness the hardest blows go through at full strength. */
	public static float mostHardness() {
		return GravitasActs.HARDEST;
	}

	/** Blocks a second {@code player} sprints now, with Super Speed on if they know it. */
	public static double onFoot(Player player) {
		AttributeInstance walk = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (walk == null) {
			return 0.0;
		}
		double speed = player.isSprinting() ? walk.getValue() / SPRINT : walk.getValue();
		if (golden(player) && !walk.hasModifier(GravitasActs.SPEED_ID) && GravitasKit.of(player).knows(GravitasMove.SUPER_SPEED)) {
			speed += GravitasActs.SPEED * GravitasKit.strength(player, GravitasMove.SUPER_SPEED);
		}
		return speed * A_POINT * SPRINT;
	}

	/** Blocks a second {@code player} flies at the most, on the Solmeri's own flight (Jaymo's Kingdoms); 0 without it. */
	public static double inAir(Player player) {
		return golden(player) ? KingdomsCompat.solmeriTop(player) * 20.0 : 0.0;
	}
}
