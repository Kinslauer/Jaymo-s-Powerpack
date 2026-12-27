package com.jaymospowers.client.jump;

import com.jaymospowers.client.freerun.FreerunClient;
import com.jaymospowers.client.freerun.moves.CoyoteTimeClient;
import com.jaymospowers.client.freerun.moves.RunMovesClient;
import com.jaymospowers.freerun.moves.BulletJump;
import com.jaymospowers.freerun.moves.RunMoves;
import com.jaymospowers.stamina.Feathers;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;

/**
 * Sneak + a fresh Jump launches from the ground or a wall. In a slide the same chord winds up until release.
 * A wall grip allows another paid launch without restoring the air jump spent on the way there.
 * <p>
 * The other air jumps ask {@link #holds} before they take a press: the press that makes a bullet jump is its own, and
 * the air jump it spent stays spent till the feet touch down (a power's, a Sorcerer's through Kingdoms'
 * {@code SorcererJumpClient}, a core power's step, gravitite's or a cloud in a bottle's). A Wind user with more than
 * one hop keeps the rest.
 */
public final class BulletJumpClient {
	private static boolean wasJump, wasGround;
	/** The air jump the last bullet jump spent ({@link BulletJump#POWER} and the rest), -1 if none since the last landing. */
	private static int used = -1;
	private static int launchTick = -100;
	/** Ticks of a slide's wind-up so far, or -1 if none is under way. */
	private static int charge = -1;
	/** Ticks Jump has been held in this wind-up (past full too). */
	private static int held;

	private BulletJumpClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(BulletJumpClient::tick);
	}

	/** Whether {@code player}'s air jump {@code source} can't take this press: a bullet jump takes it, or spent that jump. */
	public static boolean holds(LocalPlayer player, int source) {
		return FreerunClient.clinging() || used == source || launchTick == player.tickCount || takes(player);
	}

	/** Whether the last bullet jump spent {@code player}'s air jump {@code source} (till the feet touch down). */
	public static boolean spent(int source) {
		return used == source;
	}

	/** For Kingdoms' sorcerers (looked up by name). */
	public static boolean holdsSorcerer(LocalPlayer player) {
		return holds(player, BulletJump.SORCERER);
	}

	/** Vanilla may already have taken the player off the ground by the end of this tick. */
	public static boolean takes(LocalPlayer player) {
		if (!Minecraft.getInstance().options.keyShift.isDown() || player.isInWater() || player.isInLava()
			|| player.getAbilities().flying || player.isPassenger() || player.onClimbable()
			|| RunMovesClient.barUp(player) || CoyoteTimeClient.justTook(player)) {
			return false;
		}
		if (FreerunClient.onLaunchWall()) {
			return (used < 0 || FreerunClient.clinging()) && ready(player, true);
		}
		return used < 0 && (player.onGround() || wasGround && player.getDeltaMovement().y > 0.0) && ready(player, false);
	}

	/** Whether a bullet jump went off this tick ({@code FreerunClient} leaves that press alone). */
	public static boolean launchedNow(LocalPlayer player) {
		return launchTick == player.tickCount;
	}

	/** Whether a bullet jump has gone off since the feet last touched down: the air roll keeps its speed after one. */
	public static boolean launchedThisAir() {
		return used >= 0;
	}

	/** Whether Jump in a slide winds up a bullet jump (the plain jump out of the slide doesn't come: {@code ChargeJumpMixin}). */
	public static boolean slideReady(LocalPlayer player) {
		return charge >= 0 || chordReady(player);
	}

	/** The ground charge jump yields to Sneak + Jump when a bullet launch is available (but not for one who takes off with it: {@code RunMovesClient#tickCharge}). */
	public static boolean chordReady(LocalPlayer player) {
		return Minecraft.getInstance().options.keyShift.isDown() && used < 0 && ready(player, true);
	}

	/** A slide's wind-up is under way. */
	public static boolean charging() {
		return charge >= 0;
	}

	/** Jump pressed in a slide: starts the wind-up, if {@code player} has a bullet jump. False: the plain jump out. */
	public static boolean startCharge(LocalPlayer player) {
		if (!slideReady(player)) {
			return false;
		}
		charge = 0;
		held = 0;
		return true;
	}

	/** Held past {@link BulletJump#CHARGE_HOLD_MAX}: the wind-up goes on its own. */
	public static boolean overheld() {
		return charge >= 0 && held > BulletJump.CHARGE_HOLD_MAX;
	}

	/** Jump still held in the slide: one more tick of wind-up, with a glint at the feet as it fills. */
	public static void charge(LocalPlayer player) {
		if (charge < 0) {
			return;
		}
		int was = charge;
		held++;
		charge = Math.min(BulletJump.CHARGE_TICKS, charge + 1);
		if (charge % 3 == 0 && charge >= BulletJump.CHARGE_MIN) {
			player.level().addParticle(ParticleTypes.CRIT, player.getX(), player.getY() + 0.2, player.getZ(), 0.0, 0.08, 0.0);
		}
		if (charge == BulletJump.CHARGE_TICKS && was < charge) {
			for (int i = 0; i < 6; i++) {
				player.level().addParticle(ParticleTypes.ENCHANTED_HIT, player.getX(), player.getY() + 0.3, player.getZ(),
					(player.getRandom().nextDouble() - 0.5) * 0.4, 0.15, (player.getRandom().nextDouble() - 0.5) * 0.4);
			}
		}
	}

	/** Jump let go (or the slide ran out) in a wind-up: the launch, as far as the feathers stretch. False if none went. */
	public static boolean release(LocalPlayer player) {
		int ticks = charge;
		charge = -1;
		if (ticks < 0) {
			return false;
		}
		while (ticks > 0 && !Feathers.canSpend(player, BulletJump.cost(ticks))) {
			ticks--;
		}
		return used < 0 && ready(player, true) && launch(player, true, ticks);
	}

	/**
	 * Free for one: a jump to spend, feathers, nothing else on the body. {@code held}: a held freerun move (a slide, a
	 * cling or a wall run) is what it launches out of.
	 */
	private static boolean ready(LocalPlayer player, boolean held) {
		return source(player) >= 0 && !player.isSpectator() && !PowerJumpClient.busy(player) && (held || !FreerunClient.active())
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
			wasGround = false;
			launchTick = -100;
			used = -1;
			charge = -1;
			return;
		}
		if (charge >= 0 && FreerunClient.move() != com.jaymospowers.freerun.Freerun.SLIDE) {
			// the slide ended some other way: the wind-up is lost
			charge = -1;
		}
		boolean jump = minecraft.options.keyJump.isDown() && minecraft.gui.screen() == null;
		boolean pressed = jump && !wasJump;
		wasJump = jump;
		if (grounded(player) && player.tickCount - launchTick > 2) {
			used = -1;
		}
		if (pressed && takes(player)) {
			launch(player, false, 0);
		}
		wasGround = player.onGround();
	}

	private static boolean launch(LocalPlayer player, boolean fromSlide, int ticks) {
		int source = source(player);
		if (source < 0) {
			return false;
		}
		player.setDeltaMovement(BulletJump.launch(player, FreerunClient.launchLook(player), fromSlide, ticks));
		player.resetFallDistance();
		used = source;
		launchTick = player.tickCount;
		ClientPlayNetworking.send(new RunMoves.Ask(RunMoves.BULLET_JUMP, BulletJump.arg(source, ticks)));
		return true;
	}

	private static boolean grounded(LocalPlayer player) {
		return player.onGround() || player.isInWater() || player.isInLava() || player.getAbilities().flying || player.isPassenger()
			|| player.onClimbable();
	}
}
