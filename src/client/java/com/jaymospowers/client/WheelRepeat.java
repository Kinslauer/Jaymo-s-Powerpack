package com.jaymospowers.client;

import java.util.function.BiConsumer;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/**
 * What was picked inside a menu that the ] wheel opens (Andy, 2026-12-10: a tap of ] "should always get you the last action";
 * his pick: a tap repeats "the thing you picked inside that menu", e.g. the nanites' Pull together, not the menu again).
 * The nanites' power wheel, Arsenal's Places and, by {@link #SHARE}, Jaymo's Kingdoms' horse and dog wheels hand their pick
 * here under the ] wheel slot that opens them ({@code "nanites"}, {@code "arsenal_places"}, {@code "horse"}, {@code "dog"});
 * when that slot is the ] wheel's last pick, a tap runs it again ({@link ActionWheelScreen#tap}). Only this session's pick
 * is known: after a restart the first tap opens the menu, as picking the slot does.
 */
public final class WheelRepeat {
	/** Kingdoms' way in: a {@code BiConsumer<String, Runnable>} taking the ] wheel slot's name and the pick to repeat. */
	public static final String SHARE = "jaymospowers:wheel_repeat";

	private static @Nullable String owner;
	private static @Nullable Runnable action;

	private WheelRepeat() {
	}

	static void init() {
		FabricLoader.getInstance().getObjectShare().put(SHARE, (BiConsumer<String, Runnable>)WheelRepeat::remember);
	}

	/** {@code pick} was just made inside the menu the ] wheel's slot {@code slot} opens: a tap of ] runs it again. */
	public static void remember(String slot, Runnable pick) {
		owner = slot;
		action = pick;
		if (slot.equals(ActionWheelScreen.MAGIC_ID)) {
			// (the Magic ring, reached by Tab and not picked as a slot: a cast there is the last pick from now on; Kingdoms
			// remembers it only for a cast made on the ring)
			ActionWheelScreen.magicCast();
		}
	}

	/** The pick made inside slot {@code slot}'s menu this session, or null (none yet: the tap opens the menu). */
	static @Nullable Runnable of(String slot) {
		return slot.equals(owner) ? action : null;
	}
}
