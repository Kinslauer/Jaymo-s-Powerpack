package com.jaymospowers.client.jump;

import com.jaymospowers.client.freerun.FreerunClient;
import com.jaymospowers.client.freerun.moves.CoyoteTimeClient;
import com.jaymospowers.freerun.moves.BulletJump;
import com.jaymospowers.freerun.moves.RunMoves;
import com.jaymospowers.stamina.Feathers;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * The bullet jump's client side ({@link BulletJump}): Jump, then Jump again while still rising off the ground (within
 * {@link #WINDOW} ticks, before any air jump takes a press), or Jump out of a slide ({@code FreerunClient} asks
 * {@link #fromSlide}), throws the body the way you look and spends the air jump you would have had.
 * <p>
 * The other air jumps ask {@link #holds} before they take a press: the press that makes a bullet jump is its own, and
 * the air jump it spent stays spent till the feet touch down (a power's, a Sorcerer's through Kingdoms'
 * {@code SorcererJumpClient}, a core power's step, gravitite's or a cloud in a bottle's). A Wind user with more than
 * one hop keeps the rest.
 */
public final class BulletJumpClient {
	/** Ticks after leaving the ground in a jump that a second press of Jump makes it a bullet jump (air jumps wait 5). */
	static final int WINDOW = 4;
	/** A hop off the ground rises at least this fast (blocks a tick): a jump, not a step off an edge. */
	static final double HOP_UP = 0.2;

	private static boolean wasJump, wasGround = true, hopped;
	/** The air jump the last bullet jump spent ({@link BulletJump#POWER} and the rest), -1 if none since the last landing. */
	private static int used = -1;
	private static int leftTick = -100, launchTick = -100;

	private BulletJumpClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(BulletJumpClient::tick);
	}

	/** Whether {@code player}'s air jump {@code source} can't take this press: a bullet jump takes it, or spent that jump. */
	public static boolean holds(LocalPlayer player, int source) {
		return used == source || launchTick == player.tickCount || takes(player);
	}

	/** Whether the last bullet jump spent {@code player}'s air jump {@code source} (till the feet touch down). */
	public static boolean spent(int source) {
		return used == source;
	}

	/** For Kingdoms' sorcerers (looked up by name). */
	public static boolean holdsSorcerer(LocalPlayer player) {
		return holds(player, BulletJump.SORCERER);
	}

	/** Whether a press of Jump now, in the air, makes a bullet jump (asked on a fresh press). */
	public static boolean takes(LocalPlayer player) {
		return used < 0 && hopped && player.tickCount - leftTick <= WINDOW && !grounded(player) && player.getDeltaMovement().y > 0.0
			&& ready(player) && !EnemyStepClient.takes(player) && !CoyoteTimeClient.justTook(player);
	}

	/** Jump in a slide: a bullet jump instead of the plain jump out, if {@code player} has one. */
	public static boolean fromSlide(LocalPlayer player) {
		return used < 0 && ready(player) && launch(player, true);
	}

	private static boolean ready(LocalPlayer player) {
		return source(player) >= 0 && !player.isSpectator() && !PowerJumpClient.busy(player) && !FreerunClient.active()
			&& Feathers.canSpend(player, BulletJump.COST) && ClientPlayNetworking.canSend(RunMoves.Ask.TYPE);
	}

	/** Which air jump it spends: a power's (or the Draught of Mettle's, client-side) first, then as {@link BulletJump#source}. */
	private static int source(LocalPlayer player) {
		return PowerJumpClient.takes(player) ? BulletJump.POWER : BulletJump.source(player);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			wasJump = false;
			wasGround = true;
			hopped = false;
			used = -1;
			return;
		}
		boolean jump = minecraft.options.keyJump.isDown() && minecraft.gui.screen() == null;
		boolean pressed = jump && !wasJump;
		wasJump = jump;
		if (grounded(player)) {
			wasGround = true;
			hopped = false;
			if (player.tickCount - launchTick > 2) {
				used = -1;
			}
			return;
		}
		if (wasGround) {
			wasGround = false;
			leftTick = player.tickCount;
			hopped = player.getDeltaMovement().y > HOP_UP;
		}
		if (pressed && takes(player)) {
			launch(player, false);
		}
	}

	private static boolean launch(LocalPlayer player, boolean fromSlide) {
		int source = source(player);
		if (source < 0) {
			return false;
		}
		player.setDeltaMovement(BulletJump.launch(player, player.getLookAngle(), fromSlide));
		player.resetFallDistance();
		used = source;
		launchTick = player.tickCount;
		hopped = false;
		ClientPlayNetworking.send(new RunMoves.Ask(RunMoves.BULLET_JUMP, source));
		return true;
	}

	private static boolean grounded(LocalPlayer player) {
		return player.onGround() || player.isInWater() || player.isInLava() || player.getAbilities().flying || player.isPassenger()
			|| player.onClimbable();
	}
}
