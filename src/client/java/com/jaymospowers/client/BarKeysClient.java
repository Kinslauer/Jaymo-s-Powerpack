package com.jaymospowers.client;

import com.jaymospowers.core.BarKeys;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Powers' keys on the RPG skill bar (picks page "Rebind and takedowns windows"; {@link BarKeys}), worked from Jaymo's
 * Kingdoms' bar through two object shares: {@link #SHARE_READY} says whether a key belongs on the bar for the player now
 * (a power key only once its move is unlocked, as the ] Powers ring shows it), and {@link #SHARE_HOLD} is told each tick
 * whether that key's bar key is held. A power key works as its own key ({@link ReadyMove#bar}: tap, hold, charge, Sneak).
 * Each move's own key keeps working.
 * <p>
 * (Andy, 2026-12-31: "All player abilities from classes heritage or otherwise should be able to put on the skillbar") A move
 * with another key of its own has that key held for as long as the bar key is, bound or not; a slot of the ] wheel is made on
 * the press ({@link ActionWheelScreen#bar}).
 */
public final class BarKeysClient {
	public static final String SHARE_READY = "jaymospowers:bar_key_ready", SHARE_HOLD = "jaymospowers:bar_key_hold";
	private static final String POWERS_KEY = "key.jaymospowers.", NANITE_KEY = "key.jaymosnanites.";
	/** The bar keys held last tick, so a press is told from a hold. */
	private static final Set<String> HELD = new HashSet<>();
	/** The slots ({@link ReadyMove#SLOTS}) worked by a name that isn't a power key's letter. */
	private static final Map<String, Integer> SLOTS = new HashMap<>();
	/** {@code KeyMapping}'s press count, so a press counts; null if it can't be reached. */
	private static java.lang.reflect.@Nullable Field clicks;

	private BarKeysClient() {
	}

	static void init() {
		for (String move : BarKeys.AVATAR) {
			SLOTS.put(move, ReadyMove.index(move));
		}
		SLOTS.put(BarKeys.CINDERFALL, ReadyMove.CINDERFALL);
		var share = FabricLoader.getInstance().getObjectShare();
		share.put(SHARE_READY, (BiPredicate<Player, String>) BarKeysClient::ready);
		share.put(SHARE_HOLD, (BiConsumer<String, Boolean>) BarKeysClient::hold);
	}

	/** Whether bar key {@code name} belongs on {@code player}'s bar just now. */
	static boolean ready(Player player, String name) {
		if (name.startsWith(BarKeys.RIG_MOVE)) {
			// (a rig's moves are on the power keys only for someone with no power of their own)
			return com.jaymospowers.core.Powers.of(player) == null && KeyClashes.ours("rig", false, player);
		}
		int slot = slot(name);
		if (slot >= 0) {
			for (KeyGuide.Line line : ActionWheelScreen.keyLines(player)) {
				if (ReadyMove.index(line.slot()) == slot) {
					return true;
				}
			}
			return false;
		}
		if (name.startsWith(BarKeys.WHEEL)) {
			return ActionWheelScreen.barUsable(player, name.substring(BarKeys.WHEEL.length()));
		}
		String key = key(name);
		return key == null || KeyMapping.get(key) != null
			&& KeyClashes.ours(key.substring(key.indexOf('.', 4) + 1), key.startsWith(NANITE_KEY), player);
	}

	/** Bar key {@code name}'s key held ({@code down}) or not, this tick. */
	static void hold(String name, boolean down) {
		boolean pressed = down && HELD.add(name);
		if (!down) {
			HELD.remove(name);
		}
		int slot = slot(name);
		if (slot >= 0) {
			ReadyMove.bar(slot, down);
			return;
		}
		if (name.startsWith(BarKeys.WHEEL)) {
			Player player = Minecraft.getInstance().player;
			if (pressed && player != null) {
				ActionWheelScreen.bar(player, name.substring(BarKeys.WHEEL.length()));
			}
			return;
		}
		String key = key(name);
		KeyMapping mapping = key == null ? null : KeyMapping.get(key);
		if (mapping == null) {
			return;
		}
		if (down) {
			mapping.setDown(true);
			if (pressed) {
				press(mapping);
			}
		} else if (!HeldKeys.down(KeyMappingHelper.getBoundKeyOf(mapping))) {
			// (its own key may still be held)
			mapping.setDown(false);
		}
	}

	/** The key mapping's name bar key {@code name} holds, or null when it isn't one of those. */
	private static @Nullable String key(String name) {
		if (name.startsWith(BarKeys.NANITE)) {
			return NANITE_KEY + name.substring(BarKeys.NANITE.length());
		}
		if (BarKeys.RIG.contains(name)) {
			return POWERS_KEY + name;
		}
		for (java.util.List<String> keys : BarKeys.EXTRA.values()) {
			if (keys.contains(name)) {
				return POWERS_KEY + name;
			}
		}
		return null;
	}

	/** One press of {@code mapping}, as a press of its own key would count. */
	private static void press(KeyMapping mapping) {
		try {
			if (clicks == null) {
				clicks = KeyMapping.class.getDeclaredField("clickCount");
				clicks.setAccessible(true);
			}
			clicks.setInt(mapping, clicks.getInt(mapping) + 1);
		} catch (ReflectiveOperationException | RuntimeException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("A key on the skill bar couldn't be pressed", e);
		}
	}

	/** The power key slot ({@link ReadyMove#SLOTS}) bar key {@code name} works, or -1 if it isn't a power key's. */
	private static int slot(String name) {
		Integer own = SLOTS.get(name);
		if (own != null) {
			return own;
		}
		String letter = name.startsWith(BarKeys.POWER) ? name.substring(BarKeys.POWER.length())
			: name.startsWith(BarKeys.RIG_MOVE) ? name.substring(BarKeys.RIG_MOVE.length()) : null;
		if (letter == null) {
			return -1;
		}
		for (int i = 0; i < BarKeys.LETTERS.length; i++) {
			if (BarKeys.LETTERS[i].equals(letter)) {
				return i;
			}
		}
		return -1;
	}
}
