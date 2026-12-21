package com.jaymospowers.client.combat;

import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.combat.Guard;
import com.jaymospowers.combat.GuardKey;
import com.jaymospowers.combat.Tempo;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.chrono.ChronoFlow;
import com.jaymospowers.power.darktide.DarktidePower;
import com.jaymospowers.power.darktide.DarktideWeapons;
import com.jaymospowers.power.web.WebCounter;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.web.WebStrength;
import com.jaymospowers.power.zfighter.ZFighterPower;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import org.jspecify.annotations.Nullable;

/**
 * The guard key (F) on this side ({@link GuardKey}). Andy (2026-11-28): "move blocking to f as well", and "the counters
 * should move to f as well". Held, it raises what blocks in your hands (a shield in the off hand first, else the weapon),
 * through vanilla's own use, so the guard, parry and perfect parry are {@code combat.Guard}'s as before; let go, it comes
 * down. Vanilla lets a raised item down when right click is up; while F holds it, it stays ({@code GuardKeyHoldMixin}).
 * <p>
 * The powers' own guards and counters read it too, in place of right click ({@link #down}, {@link #pressed}): Chrono's
 * Time Flow counter, Spider-Sense's counter and the webbed fists' web shield, the Z Fighter's bare-handed guard (sneak
 * for the Full Counter), the Darktide guard. While one of them has it ({@link #powerOwns}) no weapon comes up, and Combo
 * Clash's own block (also on F) stands aside ({@code FightingClient}). In combat mode its block is F's
 * only for hands with nothing that blocks; a shield or a guarding weapon is ours in every mode ({@link GuardKey#guards}),
 * so the body raises what it holds, and the sparks, the parry and the shield moves work on it.
 * <p>
 * All of this waits for combat mode; out of it F is vanilla's swap-hands and nothing else
 * ({@link #live}, {@link #noSwap}).
 */
public final class GuardKeyClient {
	private static @Nullable KeyMapping key;
	/** Presses of the key this tick, taken once at the start of the tick so every reader sees the same ones. */
	private static int presses;
	/**
	 * Whether the key was down at the start of last tick. Andy (2026-12-20, his clip: the wheel's high and low guards
	 * fell back to the middle a moment later): the game counts a held key's auto-repeat (after about half a second, then
	 * some thirty times a second) as presses too, so holding F re-raised the guard on the middle line over and over, and
	 * fired the feint and the shaky block again with each. Only a press with the key up the tick before counts now.
	 */
	private static boolean keyWasDown;
	/** What we last told the server. */
	private static boolean sent;
	/** Whether the guard was held last tick, and whether it was put on the middle line this tick already. */
	private static boolean wasHeld;

	private GuardKeyClient() {
	}

	public static void init() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.guard", InputConstants.KEY_F, JaymosPowersClient.CATEGORY));
		ClientTickEvents.START_CLIENT_TICK.register(FightingClient.BEFORE_CLASH, minecraft -> {
			presses = 0;
			KeyMapping k = key;
			int clicks = 0;
			while (k != null && k.consumeClick()) {
				clicks++;
			}
			// (a held key's auto-repeat clicks are not presses: only one with the key up last tick is)
			presses = clicks > 0 && !keyWasDown ? 1 : 0;
			keyWasDown = k != null && k.isDown();
			// (Andy, 2026-11-30: "darktide are unable to block with their conjured weapon") vanilla's swap-hands left or put back
			// on the guard's key: it would swap the weapon out of the hand that guards (the blade of dark water is gone then)
			KeyMapping swap = minecraft.options.keySwapOffhand;
			if (noSwap(minecraft.player, k, swap)) {
				while (swap.consumeClick()) {
					// the guard's
				}
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(GuardKeyClient::tick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> {
			sent = false;
			wasHeld = false;
			keyWasDown = false;
			GuardKey.localHeld = false;
		});
	}

	/**
	 * Whether a press of vanilla's swap-hands is spent unused. Andy (2026-11-30): "f swap should not fire when in combat mode
	 * across the board": in combat mode always, whatever is held and whatever key it's on. Andy (2026-12-11): "F outside
	 * combat mode should always swap hands": out of it, it always swaps. A press is held back only where swap-hands is on the guard's
	 * key and something answers it (a shield or guarding weapon in hand, a power's own guard or counter, a Kingdoms spirit).
	 * Andy (2026-12-21): "hand swap should be disabled whenever you are in combat mode, manual or auto": with combat mode's
	 * switch back ({@link FightingClient#present}), the first rule holds again, however combat mode came on.
	 */
	private static boolean noSwap(@Nullable LocalPlayer player, @Nullable KeyMapping guard, KeyMapping swap) {
		if (player == null) {
			return false;
		}
		if (FightingClient.present()) {
			return FightingClient.active();
		}
		return guard != null && !guard.isUnbound() && swap.same(guard)
			&& (GuardKey.guards(player) || powerOwns(player) || com.jaymospowers.compat.KingdomsCompat.spiritOut(player));
	}

	/**
	 * Whether the guard key acts at all just now: only in combat mode . Andy
	 * (2026-12-11): "F outside combat mode should always swap hands". So out of combat mode nothing answers F but swap-hands:
	 * the guard, parry, feint, shaky block, bash, kick, grab and shield bang, the powers' own guards and counters
	 * ({@link #powerOwns}: Chrono's, Spider-Sense's and the web shield, the Z Fighter's, the Arsenal's, the Darktide guard)
	 * and a Kingdoms spirit's guard all wait for combat mode.
	 */
	private static boolean live(@Nullable LocalPlayer player) {
		return player != null && (FightingClient.active() || !FightingClient.present());
	}

	/** The key's mapping (hints name its binding), or null before {@link #init}. */
	public static @Nullable KeyMapping key() {
		return key;
	}

	/** Whether the guard key is held, where it acts ({@link #live}). */
	public static boolean down() {
		KeyMapping k = key;
		return k != null && k.isDown() && live(Minecraft.getInstance().player);
	}

	/** Whether the guard key went down this tick (for a counter: one press, one counter), where it acts ({@link #live}). */
	public static boolean pressed() {
		return presses > 0 && live(Minecraft.getInstance().player);
	}

	/** Whether one of the powers has the guard key just now (its own guard or counter, not a raised weapon). */
	public static boolean powerOwns(LocalPlayer player) {
		if (ChronoFlow.on(player)) {
			// Time Flow: F is the counter
			return true;
		}
		if (Powers.has(player, WebPower.INSTANCE) && WebCounter.ready(player)) {
			return true;
		}
		boolean bare = player.getMainHandItem().isEmpty();
		if (bare && Boolean.TRUE.equals(player.getAttached(WebStrength.FISTS))) {
			// webbed fists: F spins up the web shield
			return true;
		}
		if (bare && Powers.has(player, ZFighterPower.INSTANCE)) {
			return true;
		}
		if (com.jaymospowers.power.arsenal.ArsenalLeaning.ownsGuardKey(player)) {
			// the Arsenal's one stance button: the charged shot, the rift step, the rift arms (never in Close, where F guards)
			return true;
		}
		return DarktidePower.has(player) && DarktideWeapons.canGuard(player);
	}

	/** Until when (game time) a tap of the key keeps the guard up, through its windows (Andy's KingdomCome pick d1). */
	private static long tapUntil = Long.MIN_VALUE;

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		MultiPlayerGameMode gameMode = minecraft.gameMode;
		if (player == null || gameMode == null) {
			GuardKey.localHeld = false;
			return;
		}
		boolean middled = false;
		if (pressed() && minecraft.gui.screen() == null && (GuardKey.guards(player) || powerOwns(player)
			|| com.jaymospowers.boxing.Boxing.fists(player))) {
			// (Andy, 2026-12-17: "whenever players raise guard with F, they take the middle stance") every raise starts on the
			// middle line, whatever guard comes up (a weapon, a shield, bare fists and their style, a power's own guard)
			GuardLineScroll.raised(player);
			middled = true;
		}
		if (pressed() && !powerOwns(player)) {
			// (Andy's KingdomCome pick d1) a tap of F opens the windows as a hold does: the guard stays up through them
			Guard.Shown shown = player.getAttached(Guard.SHOWN);
			int keen = shown != null ? shown.keen() : 0;
			InteractionHand hand = GuardKey.guardHand(player);
			boolean shield = hand != null && com.jaymospowers.combat.ShieldCraft.isShield(player.getItemInHand(hand));
			tapUntil = player.level().getGameTime() + Guard.PARRY_TICKS[keen] + (shield ? Guard.SHIELD_PERFECT_BONUS : 0);
		}
		boolean panic = pressed() && !powerOwns(player) && Tempo.panicking(player, Tempo.SHAKY_WINDOW);
		if (pressed() && !panic && Tempo.guardLocked(player) && FightingClient.active() && !powerOwns(player)
			&& ClientPlayNetworking.canSend(Tempo.Feint.TYPE)) {
			// (mid wind-up, F is the feint: the swing is drawn back and the guard comes up; the server says whether it may)
			ClientPlayNetworking.send(new Tempo.Feint());
		}
		if (panic && ClientPlayNetworking.canSend(Tempo.Shaky.TYPE)) {
			// (a press just after a blow landed is a panic: the guard still comes up, but can't parry, combat.Tempo)
			ClientPlayNetworking.send(new Tempo.Shaky());
		}
		if (Tempo.shaky(player) && player.isUsingItem() && GuardKey.blocks(player.getUseItem())) {
			// (the server let it down: so do we)
			gameMode.releaseUsingItem(player);
		}
		// (Andy, 2026-12-14: "defense needs to be more responsive") F held through a swing or a flinch raises the guard the
		// moment it's free, with no parry window (combat.GuardKey); it used to wait for F to be let go and pressed again
		// (Kingdoms' spirit-stands b6) with a mana spirit out F is its guard, in combat mode too
		// (Andy, 2026-12-17: "I am unable to defend against any attack") bare fists in combat mode count too: without them the
		// key was never held for BareGuard (FightingClient sends Fighting.Block off this), so raised fists stopped nothing
		long time = player.level().getGameTime();
		boolean tapped = time < tapUntil && tapUntil - time <= Guard.PARRY_TICKS[Guard.PARRY_TICKS.length - 1] + Guard.SHIELD_PERFECT_BONUS;
		boolean held = ((down() || tapped && live(player)) && (!FightingClient.active() || GuardKey.guards(player) || com.jaymospowers.combat.BareGuard.can(player)
			|| com.jaymospowers.compat.KingdomsCompat.spiritOut(player))
			&& !powerOwns(player))
			&& minecraft.gui.screen() == null && !player.isSpectator() && player.isAlive()
			// (a bash charging lets the guard down for its wind-up, and a kick for its recovery: BashClient)
			&& !BashClient.guardDown()
			// (mid-fall by a wall with a blade, F drives it into the wall: WeaponStabClient)
			&& !com.jaymospowers.client.freerun.WeaponStabClient.owns(minecraft);
		if (held != sent && ClientPlayNetworking.canSend(GuardKey.Held.TYPE)) {
			sent = held;
			// told before the raise below, so the server's use goes the same way
			ClientPlayNetworking.send(new GuardKey.Held(held));
		}
		GuardKey.localHeld = held;
		if (held && !wasHeld && !middled) {
			// (Andy, 2026-12-20: "when guards are established with F there should always be an across the body middle guard")
			// a guard coming up without a fresh press (F held through a swing or a flinch, raised the moment it's free) starts
			// on the middle line too
			GuardLineScroll.raised(player);
		}
		wasHeld = held;
		if (held) {
			InteractionHand hand = GuardKey.guardHand(player);
			if (!GuardKey.raiseWorn(player) && hand != null && !player.isUsingItem() && !player.getCooldowns().isOnCooldown(player.getItemInHand(hand))) {
				gameMode.useItem(player, hand);
			}
		} else if (GuardKey.strayGuard(player)) {
			// let go of F (or a guard came up some other way): it comes down
			gameMode.releaseUsingItem(player);
		}
	}
}
