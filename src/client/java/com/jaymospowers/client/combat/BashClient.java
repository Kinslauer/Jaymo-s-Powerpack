package com.jaymospowers.client.combat;

import com.jaymospowers.client.finisher.FinisherClient;
import com.jaymospowers.client.hud.HudBars;
import com.jaymospowers.combat.Bash;
import com.jaymospowers.combat.Seize;
import com.jaymospowers.combat.ShieldBang;
import com.jaymospowers.combat.Shove;
import com.jaymospowers.combat.StanceAbility;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * The bash and the kick on this side ({@link Bash}). With the guard key (F) held:
 * <ul>
 * <li>attack tapped is the character's stance ability (the server's {@link StanceAbility}; the shove has its own key,
 * {@link ShoveClient}), and the guard stays down while its window holds ({@link #guardDown}). Held past {@link Seize#HOLD_TO_GRAB} ticks the hands draw
 * back and letting go is the grab ({@link Seize.Ready}; Andy, 2026-12-08: "it should be the shove unless you hold for more
 * than .5s you can hold as long as you want and it fires on release"; the stance ability took the shove's place). Sneaking at the press, held past
 * {@link Bash#CHARGE_MIN} ticks it's the charged bash instead, and letting go bashes. Either way the guard comes down
 * ({@link #charging}: {@code GuardKeyClient} lets the raise go, bare hands' block stands aside). Once a press starts
 * it's the bash's till the key is let go, F or no F.</li>
 * <li>right click is the kick.</li>
 * </ul>
 * In the Arsenal's Close stance the server makes the tap a throw and right click a blade spin or a relic's art
 * ({@code ArsenalClose}); the keys are read the same here, the tap's lunge is left out when it throws, and the guard stays
 * down while the blade spins ({@link #guardDown}).
 * The presses are taken before vanilla's (and the string's) tick reads them, so no swing, block hit or right click goes
 * with them; {@code HeldInput} and {@code FightingClient#yieldsAttack} keep the held key off every other swing, and
 * {@code HeldInputMixin} keeps right click held from using anything. A raised shield keeps its own clicks
 * ({@link ShieldBangClient}), and a power that owns F keeps it ({@link GuardKeyClient#powerOwns}).
 */
public final class BashClient {
	private static final String BAR = "bash_charge";

	/** Presses of attack and of use taken this tick. */
	private static int clicks, kicks;
	/** A press is the bash's (till the key is let go), how long it's been held, and whether the server was told it charges. */
	private static boolean holding, sentCharge, sentReady, bashing;
	private static int held;
	/** Ticks till the next stance ability or bash, and kick (the server's waits); ticks the guard stays down after a kick, and in a stance ability. */
	private static int wait, kickWait, kickDown, stanceDown;

	private BashClient() {
	}

	public static void init() {
		ClientTickEvents.START_CLIENT_TICK.register(FightingClient.BEFORE_CLASH, BashClient::take);
		ClientTickEvents.END_CLIENT_TICK.register(BashClient::tick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> {
			holding = false;
			sentCharge = false;
			sentReady = false;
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
			&& !ShieldBang.ready(player) && !GuardKeyClient.powerOwns(player)
			&& !com.jaymospowers.client.freerun.WeaponStabClient.owns(minecraft);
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
		return holding && (sentCharge || sentReady);
	}

	/** Whether the guard is let down just now: a bash charging, just after a kick ({@link Bash#KICK_RECOVERY}), or the Close stance's blade spin. */
	public static boolean guardDown() {
		return charging() || kickDown > 0 || stanceDown > 0 || spinning();
	}

	/** Whether this player's blade is spinning (the Arsenal's Close stance, {@link Bash#PROP}). */
	private static boolean spinning() {
		LocalPlayer player = Minecraft.getInstance().player;
		Bash.Move move = player == null ? null : player.getAttached(Bash.MOVE);
		return move != null && move.kind() == Bash.PROP && player.level().getGameTime() - move.start() < Bash.PROP_TICKS;
	}

	/** Before anyone reads the keys: F's presses of attack and use are ours. */
	private static void take(Minecraft minecraft) {
		if (minecraft.player == null || com.jaymospowers.client.TailHoldClient.active(minecraft) && !holding) {
			// (with an animal or a fish hung by the tail, attack is TailHoldClient's)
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
		if (stanceDown > 0) {
			stanceDown--;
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
				sentReady = false;
				// (Andy, 2026-12-08: the charged bash moved to sneak + F + M1; held without sneaking it's the grab)
				bashing = player.isShiftKeyDown();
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
			if (sentReady && ClientPlayNetworking.canSend(Seize.Ready.TYPE)) {
				ClientPlayNetworking.send(new Seize.Ready(Seize.Ready.DROP));
			}
			stop();
			return;
		}
		if (!bashing) {
			grab(player, down);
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
				// (Andy, 2026-12-08: no progress bars for combat actions: the charging body shows it)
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
		} else {
			tap(player);
		}
	}

	/** The press held without sneaking: a tap is the stance ability, held past {@link Seize#HOLD_TO_GRAB} it readies the grab, let go it fires. */
	private static void grab(LocalPlayer player, boolean down) {
		if (down) {
			held++;
			if (held == Seize.HOLD_TO_GRAB && ClientPlayNetworking.canSend(Seize.Ready.TYPE)) {
				sentReady = true;
				ClientPlayNetworking.send(new Seize.Ready(Seize.Ready.START));
			}
			// held as long as you like: it goes on the let-go
			return;
		}
		boolean ready = sentReady;
		stop();
		if (ready) {
			ClientPlayNetworking.send(new Seize.Ready(Seize.Ready.RELEASE));
			wait = Shove.COOLDOWN;
		} else if (held < Seize.HOLD_TO_GRAB) {
			tap(player);
		}
	}

	private static void tap(LocalPlayer player) {
		if (!ClientPlayNetworking.canSend(Bash.Tap.TYPE)) {
			return;
		}
		ClientPlayNetworking.send(Bash.Tap.INSTANCE);
		wait = Shove.COOLDOWN;
		Minecraft minecraft = Minecraft.getInstance();
		boolean other = com.jaymospowers.fishing.LiveFish.isFish(minecraft.crosshairPickEntity) || com.jaymospowers.core.TailHold.takes(minecraft.crosshairPickEntity)
			|| com.jaymospowers.core.Carry.isCarrying(player) || com.jaymospowers.power.arsenal.ArsenalClose.throwsOnTap(player);
		if (!other && StanceAbility.ready(player)) {
			// (the stance ability: the server moves the body, if it moves; the guard stays down while its window holds)
			wait = StanceAbility.of(player).cooldown();
			stanceDown = StanceAbility.window(player);
		}
	}

	private static void stop() {
		holding = false;
		if (sentCharge) {
			HudBars.clear(BAR);
		}
		sentCharge = false;
		sentReady = false;
	}
}
