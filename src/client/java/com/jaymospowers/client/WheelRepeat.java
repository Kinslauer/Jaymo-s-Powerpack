package com.jaymospowers.client;

import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * What was picked inside a menu that the ] wheel opens (Andy, 2026-12-10: a tap of ] "should always get you the last action";
 * his pick: a tap repeats "the thing you picked inside that menu", e.g. the nanites' Pull together, not the menu again).
 * The nanites' power wheel, Arsenal's Places and, by {@link #SHARE}, Jaymo's Kingdoms' horse and dog wheels hand their pick
 * here under the ] wheel slot that opens them ({@code "nanites"}, {@code "arsenal_places"}, {@code "horse"}, {@code "dog"});
 * when that slot is the ] wheel's last pick, a tap runs it again ({@link ActionWheelScreen#tap}). Only this session's pick
 * is known: after a restart the first tap opens the menu, as picking the slot does.
 *
 * <p>(Andy, 2026-12-17: "When selecting anything from the ] wheel, it should tell you what is selected, then your next press
 * of ] or control activates it... you can't ready a spell") A pick made in one of those menus while the ] wheel opened it
 * ({@link #arm}; Kingdoms by {@link #ARM_SHARE}) isn't made: it's readied, said, and made on the next press of ] or the Wheel
 * pick key. Opened by its own key, the menu picks at once, as before.
 */
public final class WheelRepeat {
	/** Kingdoms' way in: a {@code BiConsumer<String, Runnable>} taking the ] wheel slot's name and the pick to repeat. */
	public static final String SHARE = "jaymospowers:wheel_repeat";
	/**
	 * Kingdoms' way to ready a pick ({@link #arm}): a {@code Predicate<Object[]>} taking the ] wheel slot's name (String), the
	 * pick's name (Component), the pick (Runnable) and whether the menu knows the ] wheel opened it (Boolean); true when the
	 * pick was readied (don't make it now), false when it's to be made at once.
	 */
	public static final String ARM_SHARE = "jaymospowers:wheel_arm";
	/** How long after the ] wheel asks for a menu that the menu's screen counts as opened by it (ms): the server's answer too. */
	private static final long OPENING_MS = 1500L;

	private static @Nullable String owner;
	private static @Nullable Runnable action;
	private static @Nullable Component name;
	/** The ] wheel slot whose menu the ] wheel is opening, and since when. */
	private static @Nullable String opening;
	private static long openingAt;
	/** The menu screen the ] wheel opened last, and its slot. */
	private static @Nullable Screen menu;
	private static @Nullable String menuOf;

	private WheelRepeat() {
	}

	static void init() {
		FabricLoader.getInstance().getObjectShare().put(SHARE, (BiConsumer<String, Runnable>)WheelRepeat::remember);
		FabricLoader.getInstance().getObjectShare().put(ARM_SHARE, (java.util.function.Predicate<Object[]>)WheelRepeat::armShared);
		// (the first screen made after the ] wheel asks for a menu is that menu)
		ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {
			if (opening != null && !(screen instanceof ActionWheelScreen)) {
				if (Util.getMillis() - openingAt <= OPENING_MS) {
					menu = screen;
					menuOf = opening;
				}
				opening = null;
			}
		});
	}

	/** The ] wheel is about to open its slot {@code slot}'s menu: picks made in it are readied, not made ({@link #arm}). */
	static void opening(String slot) {
		opening = slot;
		openingAt = Util.getMillis();
		menu = null;
		menuOf = null;
	}

	/**
	 * {@code pick} (called {@code pickName}) was chosen in the menu the ] wheel's slot {@code slot} opens. If the ] wheel opened
	 * that menu ({@code fromWheel}, or the screen showing is the one it opened), it's readied: a tap of ] or a press of the Wheel
	 * pick key makes it, from now on, and the overlay says so; true, the menu mustn't make it now. Else it's remembered as
	 * {@link #remember} does and false: the menu makes it at once.
	 */
	public static boolean arm(String slot, Component pickName, Runnable pick, boolean fromWheel) {
		Screen now = Minecraft.getInstance().gui.screen();
		boolean wheel = fromWheel || now != null && now == menu && slot.equals(menuOf);
		remember(slot, pick);
		name = pickName;
		if (!wheel) {
			return false;
		}
		ActionWheelScreen.readyInner(slot, pickName);
		return true;
	}

	private static boolean armShared(Object[] args) {
		if (args.length < 3 || !(args[0] instanceof String slot) || !(args[1] instanceof Component pickName) || !(args[2] instanceof Runnable pick)) {
			return false;
		}
		return arm(slot, pickName, pick, args.length > 3 && Boolean.TRUE.equals(args[3]));
	}

	/** The ] wheel was cleared: nothing to repeat. */
	static void forget() {
		owner = null;
		action = null;
		name = null;
	}

	/** The name of the pick made inside slot {@code slot}'s menu, if it was readied with one ({@link #arm}), or null. */
	static @Nullable Component nameOf(String slot) {
		return slot.equals(owner) ? name : null;
	}

	/** {@code pick} was just made inside the menu the ] wheel's slot {@code slot} opens: a tap of ] runs it again. */
	public static void remember(String slot, Runnable pick) {
		owner = slot;
		action = pick;
		name = null;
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
