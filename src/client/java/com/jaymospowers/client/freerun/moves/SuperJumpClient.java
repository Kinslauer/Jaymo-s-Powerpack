package com.jaymospowers.client.freerun.moves;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.freerun.moves.RunMoves;
import com.jaymospowers.mortal.gravitas.SuperJump;
import com.jaymospowers.power.zfighter.solmere.SolmereArms;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Moves your own body in the Solmeri's launch ({@link SuperJump}): at an even pace the way you looked until it has gone as far as
 * it is driven, then it coasts. A block that hasn't given yet only holds it a moment; one too hard ends it, and so does flying.
 */
final class SuperJumpClient {
	/** Held up this many ticks by something that doesn't give, it's over. */
	private static final int HELD_UP = 6;
	private static Vec3 way = Vec3.ZERO, last = Vec3.ZERO;
	private static double pace, left;
	private static int stuck;

	private SuperJumpClient() {
	}

	/** The bar let go {@code share} full: {@code player} launches. False if they can't. */
	static boolean start(LocalPlayer player, float share) {
		if (!ClientPlayNetworking.canSend(RunMoves.Ask.TYPE) || !KingdomsCompat.launch(player, share)) {
			return false;
		}
		ClientPlayNetworking.send(new RunMoves.Ask(RunMoves.SUPER_JUMP, SuperJump.pack(share, player.getXRot(), player.getYRot())));
		double high = SuperJump.high(player, share);
		way = SuperJump.way(player.getXRot(), player.getYRot());
		pace = SuperJump.pace(high);
		left = SuperJump.driven(high);
		last = player.position();
		stuck = 0;
		player.setDeltaMovement(way.scale(pace));
		return true;
	}

	static void tick(LocalPlayer player) {
		if (left <= 0.0) {
			return;
		}
		if (!player.isAlive() || player.isPassenger() || SolmereArms.flying(player) || player.position().distanceToSqr(last) > 100.0) {
			left = 0.0;
			return;
		}
		double went = player.position().subtract(last).dot(way);
		last = player.position();
		left -= Math.max(0.0, went);
		stuck = went < pace * 0.2 ? stuck + 1 : 0;
		player.resetFallDistance();
		if (stuck > HELD_UP) {
			left = 0.0;
			return;
		}
		player.setDeltaMovement(way.scale(pace));
	}

	static void stop() {
		left = 0.0;
	}
}
