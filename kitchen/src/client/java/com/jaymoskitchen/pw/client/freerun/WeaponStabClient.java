package com.jaymoskitchen.pw.client.freerun;

import com.jaymoskitchen.pw.client.LedgeClient;
import com.jaymoskitchen.pw.client.combat.GuardKeyClient;
import com.jaymoskitchen.pw.core.Ledge;
import com.jaymoskitchen.pw.freerun.WallSlide;
import com.jaymoskitchen.pw.freerun.WeaponStab;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The local player's wall stab (see {@link WeaponStab} for the rules and the numbers): falling with a wall in reach and
 * a blade in the main hand, right-click or the guard key held drives it into the wall (the wall ahead first, then the
 * one at your left or right). The bite cuts the fall hard, then you grind down at {@link WeaponStab#GRIND_SPEED}. You
 * can look around freely; the blade stays in the wall. Mid-fall by a wall the stab beats the weapon's own right-click
 * move and the guard ({@link #owns}). It ends when both are let go, you land, the wall ends, or the blade changes or
 * breaks; a fresh Jump at a ledge's top pulls you up as the ledge grab does.
 */
public final class WeaponStabClient {
	private static @Nullable Direction wall;
	private static boolean jumpWas;

	private WeaponStabClient() {
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(WeaponStabClient::tick);
	}

	/** The local player's blade is in a wall (the clicks and the guard key are the stab's). */
	public static boolean stabbing() {
		return wall != null;
	}

	/** The wall the local player's blade is in, or null. */
	public static @Nullable Direction wall() {
		return wall;
	}

	/**
	 * Whether right-click and the guard key are the stab's just now: dug in, or about to bite (held while falling with a
	 * wall in reach and a blade in hand). Then no item is used with right-click and the guard isn't raised.
	 */
	public static boolean owns(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		return player != null && (wall != null || triggerHeld(minecraft) && ready(minecraft, player) && findWall(player) != null);
	}

	private static boolean triggerHeld(Minecraft minecraft) {
		return minecraft.options.keyUse.isDown() || GuardKeyClient.down();
	}

	/** Free to bite: no screen, a blade in hand, falling, and no other freerun move under way. */
	private static boolean ready(Minecraft minecraft, LocalPlayer player) {
		return minecraft.gui.screen() == null && WeaponStab.canStab(player) && !player.isFallFlying() && !LedgeClient.active()
			&& !FreerunClient.active() && !WallSlideClient.sliding() && player.getDeltaMovement().y <= -WallSlide.MIN_FALL;
	}

	private static @Nullable Direction findWall(LocalPlayer player) {
		Direction ahead = Direction.fromYRot(player.getYRot());
		for (Direction side : new Direction[] {ahead, ahead.getCounterClockWise(), ahead.getClockWise()}) {
			if (WeaponStab.biteWall(player.level(), player, side, WeaponStab.REACH)) {
				return side;
			}
		}
		return null;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			wall = null;
			return;
		}
		boolean jump = minecraft.options.keyJump.isDown();
		boolean freshJump = jump && !jumpWas;
		jumpWas = jump;
		Direction face = wall;
		if (face != null) {
			if (freshJump && pullUp(player, face)) {
				return;
			}
			if (!triggerHeld(minecraft) || minecraft.gui.screen() != null || !WeaponStab.canStab(player) || player.isFallFlying()
				|| LedgeClient.active() || player.getDeltaMovement().y > 0.0
				|| !WeaponStab.biteWall(player.level(), player, face, WeaponStab.HOLD_REACH)) {
				stop();
				return;
			}
			grind(player, face);
			return;
		}
		if (!triggerHeld(minecraft) || !ready(minecraft, player)) {
			return;
		}
		Direction side = findWall(player);
		if (side == null) {
			return;
		}
		wall = side;
		ClientPlayNetworking.send(new WeaponStab.Stab(side.get2DDataValue()));
		// the bite: most of the fall's speed is gone at once
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(v.x * 0.3, v.y * WeaponStab.BITE_KEEP, v.z * 0.3);
		grind(player, side);
	}

	/** Brake toward the grind's speed and keep pressed to the wall (the look stays free). */
	private static void grind(LocalPlayer player, Direction face) {
		Vec3 v = player.getDeltaMovement();
		double excess = -WeaponStab.GRIND_SPEED - v.y;
		double vy = excess <= 0.0 ? v.y : excess < WallSlide.SNAP ? -WeaponStab.GRIND_SPEED : v.y + excess * WeaponStab.BRAKE;
		player.setDeltaMovement(v.x * 0.5 + face.getStepX() * WeaponStab.HUG, vy, v.z * 0.5 + face.getStepZ() * WeaponStab.HUG);
	}

	/** At a ledge's top, Jump lets go of the blade and catches the edge, pulling up as the ledge grab does. */
	private static boolean pullUp(LocalPlayer player, Direction face) {
		float yRot = player.getYRot();
		player.setYRot(face.toYRot());
		Ledge.Spot spot = Ledge.find(player);
		if (spot == null || !Ledge.canHang(player)) {
			player.setYRot(yRot);
			return false;
		}
		player.setYHeadRot(face.toYRot());
		stop();
		LedgeClient.catchFromClimb(player, spot);
		return true;
	}

	private static void stop() {
		wall = null;
		if (ClientPlayNetworking.canSend(WeaponStab.Stab.TYPE)) {
			ClientPlayNetworking.send(new WeaponStab.Stab(-1));
		}
	}
}
