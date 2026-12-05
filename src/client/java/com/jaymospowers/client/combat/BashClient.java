package com.jaymospowers.client.combat;

import com.jaymospowers.client.compat.ComboClashClient;
import com.jaymospowers.client.finisher.FinisherClient;
import com.jaymospowers.client.hud.HudBars;
import com.jaymospowers.combat.Bash;
import com.jaymospowers.combat.ShieldBang;
import com.jaymospowers.combat.Shove;
import com.jaymospowers.core.HudBar;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * The bash and the kick on this side ({@link Bash}). With the guard key (F) held:
 * <ul>
 * <li>attack tapped is the shove (the server's {@link Shove}); held past {@link Bash#CHARGE_MIN} ticks a bar fills and the
 * guard comes down ({@link #charging}: {@code GuardKeyClient} lets the raise go, Combo Clash's block stands aside), and
 * letting go bashes. Once a press starts it's the bash's till the key is let go, F or no F.</li>
 * <li>right click is the kick.</li>
 * </ul>
 * The presses are taken before vanilla's (and Combo Clash's) tick reads them, so no swing, block hit or right click goes
 * with them; {@code HeldInput} and {@code ComboClashClient#yieldsAttack} keep the held key off every other swing, and
 * {@code HeldInputMixin} keeps right click held from using anything. A raised shield keeps its own clicks
 * ({@link ShieldBangClient}), and a power that owns F keeps it ({@link GuardKeyClient#powerOwns}).
 */
public final class BashClient {
	private static final String BAR = "bash_charge";

	/** Presses of attack and of use taken this tick. */
	private static int clicks, kicks;
	/** A press is the bash's (till the key is let go), how long it's been held, and whether the server was told it charges. */
	private static boolean holding, sentCharge;
	private static int held;
	/** Ticks till the next shove or bash, and kick (the server's waits, kept here so the step in isn't free); ticks the guard stays down after a kick. */
	private static int wait, kickWait, kickDown;

	private BashClient() {
	}

	public static void init() {
		ClientTickEvents.START_CLIENT_TICK.register(ComboClashClient.BEFORE_CLASH, BashClient::take);
		ClientTickEvents.END_CLIENT_TICK.register(BashClient::tick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> {
			holding = false;
			sentCharge = false;
			HudBars.clear(BAR);
		});
	}

	/**
	 * Whether F and its clicks are the bash's and the kick's just now: F held, nothing in the way (a screen, a raised shield,
	 * a power's own F). Right click (F + M2 kick) still works on a downed/helpless foe so you can kick them back down.
	 */
	public static boolean owns(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		return player != null && minecraft.gui.screen() == null && player.isAlive() && !player.isSpectator() && GuardKeyClient.down()
			&& !com.jaymospowers.combat.Seize.grappling(player)
			&& !ShieldBang.ready(player) && !GuardKeyClient.powerOwns(player);
	}

	/** Whether the attack key is the bash's just now (a press under way, or one F would take): no swing, no dig. */
	public static boolean holdsAttack(Minecraft minecraft) {
		return holding || (owns(minecraft) && !FinisherClient.aimingAtHelpless(minecraft));
	}

	/** Whether right click is the kick's just now: nothing is used with it. */
	public static boolean ownsUse(Minecraft minecraft) {
		return owns(minecraft) || holding;
	}

	/** Whether a bash is charging (the guard is let down for it). */
	public static boolean charging() {
		return holding && sentCharge;
	}

	/** Whether the guard is let down just now: a bash charging, or just after a kick ({@link Bash#KICK_RECOVERY}). */
	public static boolean guardDown() {
		return charging() || kickDown > 0;
	}

	/** Before anyone reads the keys: F's presses of attack and use are ours. */
	private static void take(Minecraft minecraft) {
		if (minecraft.player == null) {
			return;
		}
		boolean ours = owns(minecraft);
		if (holding || (ours && !FinisherClient.aimingAtHelpless(minecraft))) {
			while (minecraft.options.keyAttack.consumeClick()) {
				clicks++;
			}
		}
		if (ours) {
			while (minecraft.options.keyUse.consumeClick()) {
				kicks++;
			}
		}
	}

	private static void tick(Minecraft minecraft) {
		if (wait > 0) {
			wait--;
		}
		if (kickWait > 0) {
			kickWait--;
		}
		if (kickDown > 0) {
			kickDown--;
		}
		LocalPlayer player = minecraft.player;
		int pressed = clicks, kicked = kicks;
		clicks = 0;
		kicks = 0;
		if (player == null) {
			holding = false;
			return;
		}
		if (kicked > 0 && kickWait <= 0 && !holding && ClientPlayNetworking.canSend(Bash.Kick.TYPE)) {
			kickWait = Bash.KICK_COOLDOWN;
			kickDown = Bash.KICK_RECOVERY;
			ClientPlayNetworking.send(Bash.Kick.INSTANCE);
		}
		boolean down = minecraft.options.keyAttack.isDown();
		if (!holding) {
			if (pressed > 0 && wait <= 0 && Shove.ready(player)) {
				holding = true;
				sentCharge = false;
				held = 0;
			} else {
				return;
			}
		}
		if (minecraft.gui.screen() != null || !player.isAlive()) {
			// (a screen opened mid-hold: it's given up without a blow)
			if (sentCharge && ClientPlayNetworking.canSend(Bash.Charge.TYPE)) {
				ClientPlayNetworking.send(new Bash.Charge(Bash.Charge.DROP));
			}
			stop();
			return;
		}
		if (down) {
			held++;
			if (held == Bash.CHARGE_MIN && ClientPlayNetworking.canSend(Bash.Charge.TYPE)) {
				sentCharge = true;
				ClientPlayNetworking.send(new Bash.Charge(Bash.Charge.START));
			}
			if (sentCharge) {
				Bash.Move move = player.getAttached(Bash.MOVE);
				if (held > Bash.CHARGE_MIN + 4 && (move == null || !move.charging())) {
					// the server wouldn't have it, or the charge was lost (struck, or shoved, in it)
					stop();
					return;
				}
				float fill = Math.min(1.0F, (held - Bash.CHARGE_MIN) / (float) (Bash.CHARGE_FULL - Bash.CHARGE_MIN));
				HudBars.show(BAR, HudBar.style(HudBar.HOLD, HudBar.GREY, 0, true), fill, null, null);
			}
			if (held < Bash.CHARGE_MOST) {
				return;
			}
		}
		// let go (or held as long as it goes, which the server throws by itself)
		boolean charged = sentCharge;
		stop();
		if (charged) {
			if (held < Bash.CHARGE_MOST) {
				ClientPlayNetworking.send(new Bash.Charge(Bash.Charge.RELEASE));
			}
			wait = Bash.COOLDOWN;
		} else if (ClientPlayNetworking.canSend(Bash.Tap.TYPE)) {
			ClientPlayNetworking.send(Bash.Tap.INSTANCE);
			wait = Shove.COOLDOWN;
			if (player.onGround() && !player.isPassenger()) {
				Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
				player.setDeltaMovement(look.x * Shove.LUNGE, player.getDeltaMovement().y, look.z * Shove.LUNGE);
			}
		}
	}

	private static void stop() {
		holding = false;
		if (sentCharge) {
			HudBars.clear(BAR);
		}
		sentCharge = false;
	}
}
