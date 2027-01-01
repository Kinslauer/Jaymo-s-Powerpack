package com.jaymospowers.client.fight;

import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Powers;
import com.jaymospowers.fight.GuardKey;
import com.jaymospowers.power.arsenal.ArsenalLeaning;
import com.jaymospowers.power.chrono.ChronoFlow;
import com.jaymospowers.power.darktide.DarktidePower;
import com.jaymospowers.power.darktide.DarktideWeapons;
import com.jaymospowers.power.web.WebCounter;
import com.jaymospowers.power.web.WebStrength;
import com.jaymospowers.power.zfighter.ZFighterPower;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;

/**
 * The guard key (F): it alone holds up your shield or your weapon's guard ({@link GuardClient}); right click raises neither. And the powers' own guards
 * and counters read it ({@link #down}, {@link #pressed}): Time Flow's counter, the web shield, the Z Fighter's and the Darktide guard, the
 * Arsenal's stance button, the nanite wall. It acts in combat mode only ({@link FightModeClient#active}), where it
 * keeps F from swapping your hands; out of combat mode F is vanilla's swap-hands and nothing else.
 */
public final class GuardKeyClient {
	private static @Nullable KeyMapping key;
	/** Presses of the key this tick, taken once at the start of the tick so every reader sees the same ones. */
	private static int presses;
	/** Whether the key was down at the start of last tick (a held key's auto-repeat isn't a press). */
	private static boolean keyWasDown;
	/** Whether the server was last told the key is held ({@link GuardKey}). */
	private static boolean sent;

	private GuardKeyClient() {
	}

	public static void init() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.guard", InputConstants.KEY_F, JaymosPowersClient.CATEGORY));
		// (before the clicks made with it are read: GrabKeyClient)
		ClientTickEvents.START_CLIENT_TICK.register(GrabKeyClient.FIRST, GuardKeyClient::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> sent = false);
	}

	private static void tick(Minecraft minecraft) {
		KeyMapping k = key;
		presses = 0;
		if (k == null) {
			return;
		}
		boolean held = k.isDown();
		while (k.consumeClick()) {
			if (!keyWasDown) {
				presses++;
			}
		}
		keyWasDown = held;
		if (live() && k.same(minecraft.options.keySwapOffhand)) {
			// (in combat mode F is the guard's, not the swap's)
			while (minecraft.options.keySwapOffhand.consumeClick()) {
				// dropped
			}
		}
		tell(minecraft.player);
	}

	/** Tells the server when the key goes down or up, for a guard that isn't in your hands ({@link GuardKey}). */
	private static void tell(@Nullable LocalPlayer player) {
		boolean held = player != null && player.isAlive() && down() && !powerOwns(player);
		if (held != sent && ClientPlayNetworking.canSend(GuardKey.Held.TYPE)) {
			sent = held;
			ClientPlayNetworking.send(new GuardKey.Held(held));
		}
	}

	/** Whether one of the powers has the guard key for a guard or counter of its own: a spirit's guard stays down for it. */
	private static boolean powerOwns(LocalPlayer player) {
		boolean bare = player.getMainHandItem().isEmpty();
		return ChronoFlow.on(player) || WebCounter.ready(player) || bare && player.getAttachedOrElse(WebStrength.FISTS, false)
			|| bare && Powers.has(player, ZFighterPower.INSTANCE) || ArsenalLeaning.ownsGuardKey(player)
			|| DarktidePower.has(player) && DarktideWeapons.canGuard(player);
	}

	/**
	 * Whether the guard key is your mana spirit's (or the Reaper's), not your hands': with one out the key is its guard
	 * whatever you hold, and while that guard is broken nothing comes up. Never while a power has the key for itself.
	 */
	static boolean spirits(LocalPlayer player) {
		return KingdomsCompat.spiritTakesGuard(player) && !powerOwns(player);
	}

	private static boolean live() {
		return Minecraft.getInstance().player != null && FightModeClient.active();
	}

	/** The key's mapping (hints name its binding), or null before {@link #init}. */
	public static @Nullable KeyMapping key() {
		return key;
	}

	/** Whether the guard key is held, where it acts. */
	public static boolean down() {
		KeyMapping k = key;
		return k != null && k.isDown() && live();
	}

	/** Whether the guard key went down this tick (for a counter: one press, one counter), where it acts. */
	public static boolean pressed() {
		return presses > 0 && live();
	}
}
