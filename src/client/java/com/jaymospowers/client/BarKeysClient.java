package com.jaymospowers.client;

import com.jaymospowers.client.combat.StanceWheelScreen;
import com.jaymospowers.combat.BarKeys;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.player.Player;

/**
 * Powers' keys on the RPG skill bar (picks page "Rebind and takedowns windows"; {@link BarKeys}), worked from Jaymo's
 * Kingdoms' bar through two object shares: {@link #SHARE_READY} says whether a key belongs on the bar for the player now
 * (a power key only once its move is unlocked, as the ] Powers ring shows it), and {@link #SHARE_HOLD} is told each tick
 * whether that key's bar key is held. A power key works as its own key ({@link ReadyMove#bar}: tap, hold, charge, Sneak);
 * the Takedowns window opens (or closes) on the press; a stance is put on on the press. Each move's own key keeps working.
 */
public final class BarKeysClient {
	public static final String SHARE_READY = "jaymospowers:bar_key_ready", SHARE_HOLD = "jaymospowers:bar_key_hold";
	/** The Takedowns window's own key ({@code client.finisher.TakedownsClient}), pressed by name. */
	static final String TAKEDOWNS_KEY = "key.jaymospowers.takedowns";
	/** {@code KeyMapping}'s press count, so a press counts with nothing bound; null if it can't be reached. */
	private static java.lang.reflect.@org.jspecify.annotations.Nullable Field clicks;

	/** The bar keys held last tick, so a press is told from a hold. */
	private static final java.util.Set<String> HELD = new java.util.HashSet<>();

	private BarKeysClient() {
	}

	static void init() {
		var share = FabricLoader.getInstance().getObjectShare();
		share.put(SHARE_READY, (BiPredicate<Player, String>) BarKeysClient::ready);
		share.put(SHARE_HOLD, (BiConsumer<String, Boolean>) BarKeysClient::hold);
	}

	/** Whether bar key {@code name} belongs on {@code player}'s bar just now. */
	static boolean ready(Player player, String name) {
		int slot = slot(name);
		if (slot >= 0) {
			for (KeyGuide.Line line : ActionWheelScreen.keyLines(player)) {
				if (ReadyMove.index(line.slot()) == slot) {
					return true;
				}
			}
			return false;
		}
		return true;
	}

	/** Bar key {@code name}'s key held ({@code down}) or not, this tick. */
	static void hold(String name, boolean down) {
		boolean was = down ? !HELD.add(name) : !HELD.remove(name);
		int slot = slot(name);
		if (slot >= 0) {
			ReadyMove.bar(slot, down);
			return;
		}
		if (!down || was) {
			return;
		}
		if (BarKeys.TAKEDOWNS.equals(name)) {
			// (one press of the Takedowns window's own key: it opens the window, or closes it)
			press(net.minecraft.client.KeyMapping.get(TAKEDOWNS_KEY));
		} else if (name.startsWith(BarKeys.STANCE)) {
			try {
				int place = Integer.parseInt(name.substring(BarKeys.STANCE.length())) - 1;
				if (place >= 0 && place < com.jaymospowers.combat.StringStances.MAX) {
					StanceWheelScreen.wear(place);
				}
			} catch (NumberFormatException e) {
				// (not one of ours)
			}
		}
	}

	/** One press of {@code key}, as a press of its own key would count, bound or not. */
	static void press(net.minecraft.client.@org.jspecify.annotations.Nullable KeyMapping key) {
		if (key == null) {
			return;
		}
		try {
			if (clicks == null) {
				clicks = net.minecraft.client.KeyMapping.class.getDeclaredField("clickCount");
				clicks.setAccessible(true);
			}
			clicks.setInt(key, clicks.getInt(key) + 1);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (a press that can't be counted: nothing happens)
		}
	}

	/** The power key slot ({@link ReadyMove#SLOTS}) bar key {@code name} works, or -1 if it isn't a power key's. */
	private static int slot(String name) {
		if (!name.startsWith(BarKeys.POWER)) {
			return -1;
		}
		String letter = name.substring(BarKeys.POWER.length());
		for (int i = 0; i < BarKeys.LETTERS.length; i++) {
			if (BarKeys.LETTERS[i].equals(letter)) {
				return i;
			}
		}
		return -1;
	}
}
