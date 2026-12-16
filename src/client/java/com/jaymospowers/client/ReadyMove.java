package com.jaymospowers.client;

import com.jaymospowers.api.PowerKey;
import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The Use readied move key (Andy, 2026-12-08: the ] wheel's Powers ring should "contain all the power's moves once
 * unlocked", and picking one should "ready it for a key"; the key starts unbound). A power key picked on the Powers ring
 * ({@link ActionWheelScreen}) is readied; while this key is held, that power key counts as held too, so a tap, a hold,
 * a charge and every combo made with Sneak, Sprint or another key work as they do on the key itself. The pick is kept in
 * {@code config/jaymospowers/ready_move.txt}.
 */
final class ReadyMove {
	/**
	 * The power keys a move can be readied from, as {@link KeyGuide.Line#slot} names them: R, G, V, B, Z, C, X; then a Flame
	 * Avatar's own three that have no key of their own beside a power (Combustion Beam, Magma Surge, Dragon of the West: from
	 * {@link #AVATAR}), which this key works directly; last an Emberborn's Cinderfall ({@link #CINDERFALL}), called on the press.
	 */
	static final String[] SLOTS = {"ability_1", "ability_2", "ability_3", "ability_4", "mode", "ultimate", "special", "avatar_beam",
		"avatar_surge", "avatar_dragon", "cinderfall"};
	/** The first of the Flame Avatar's slots. */
	static final int AVATAR = 7;
	/** An Emberborn's Cinderfall (any power or none), which this key calls on its press. */
	static final int CINDERFALL = 10;
	private static boolean cinderWas;
	private static final String SPECIAL = "key.jaymospowers.web_symbiote";

	private static KeyMapping key;
	/** The readied slot ({@link #SLOTS}), -1 for none; -2 until read. */
	private static int readied = -2;
	/** The power key this key is holding down right now, or null. */
	private static @Nullable KeyMapping holding;
	/** A tap of ] on a Powers ring pick ({@link #tap}): the slot pressed, and the ticks it's held for yet. */
	private static int tapSlot = -1, tapLeft;
	/** Ticks a tap of ] holds the move's key down: one tick down, then let go, as a quick press of the key itself. */
	static final int TAP_TICKS = 2;
	/** The slot ] itself works ({@link #drive}) while it's held down, or -1. */
	private static int driveSlot = -1;
	/** The slot a skill bar key works ({@link #bar}) while it's held down, or -1. */
	private static int barSlot = -1;

	private ReadyMove() {
	}

	static void init() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.ready_move", InputConstants.UNKNOWN.getValue(),
			JaymosPowersClient.CATEGORY));
		// (before the power keys are read, at the end of the tick)
		ClientTickEvents.START_CLIENT_TICK.register(ReadyMove::tick);
	}

	static int index(String slot) {
		for (int i = 0; i < SLOTS.length; i++) {
			if (SLOTS[i].equals(slot)) {
				return i;
			}
		}
		return -1;
	}

	/** The key mapping of power key slot {@code i}, or null (no special key in this pack). */
	static @Nullable KeyMapping mapping(int i) {
		if (i >= 0 && i < 4) {
			return JaymosPowersClient.keyMapping(PowerKey.byIndex(i));
		}
		return switch (i) {
			case 4 -> JaymosPowersClient.modeKey();
			case 5 -> JaymosPowersClient.ultimateKey();
			case 6 -> KeyMapping.get(SPECIAL);
			default -> null;
		};
	}

	static int readied() {
		if (readied == -2) {
			readied = -1;
			try {
				Path file = file();
				if (Files.exists(file)) {
					int read = index(Files.readString(file).trim());
					readied = read;
				}
			} catch (Exception e) {
				// (unreadable: nothing readied)
			}
		}
		return readied;
	}

	static void ready(int slot) {
		release();
		readied = slot;
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), slot >= 0 ? SLOTS[slot] : "");
		} catch (Exception e) {
			// (not kept past this session)
		}
	}

	/** Whether the Use readied move key has no key bound yet. */
	static boolean unbound() {
		return key == null || key.isUnbound();
	}

	/** The Use readied move key's name, as Controls shows it. */
	static Component keyName() {
		return key == null ? Component.empty() : key.getTranslatedKeyMessage();
	}

	/**
	 * (Andy, 2026-12-10: a tap of ] "should always get you the last action") Power key slot {@code slot} pressed once, as a
	 * quick tap of its own key: held down for {@link #TAP_TICKS} ticks, then let go. Needs no key bound to this one.
	 */
	static void tap(int slot) {
		if (slot >= 0 && slot < SLOTS.length) {
			tapSlot = slot;
			tapLeft = TAP_TICKS;
		}
	}

	/**
	 * (Andy, 2026-12-13: "a way to use abilities with their shift and hold modifiers with the ] wheel") ] itself held down as
	 * power key slot {@code slot}'s own key, picked last on the Powers ring ({@link MeditateClient}): while {@code down}, that
	 * key counts as held, so a hold, a charge and Sneak work as on the key. Called again with false when ] is let go.
	 */
	static void drive(int slot, boolean down) {
		driveSlot = down && slot >= 0 && slot < SLOTS.length ? slot : -1;
	}

	/**
	 * (picks page "Rebind and takedowns windows") A power key put on the RPG skill bar, its bar key held down as the power
	 * key's own ({@link BarKeysClient}): while {@code down}, slot {@code slot}'s key counts as held, so a tap, a hold, a
	 * charge and Sneak work as on the key. Called again with false when the bar key is let go.
	 */
	static void bar(int slot, boolean down) {
		if (down && slot >= 0 && slot < SLOTS.length) {
			barSlot = slot;
		} else if (barSlot == slot || slot < 0) {
			barSlot = -1;
		}
	}

	private static void tick(Minecraft minecraft) {
		if (key == null) {
			return;
		}
		boolean tapping = tapLeft > 0;
		if (tapping) {
			tapLeft--;
		}
		// a tap of ] works the slot it picked, ] held works its pick; else this key works the readied one
		boolean driving = !tapping && driveSlot >= 0;
		// (then a skill bar key's, then this key's readied one)
		boolean barring = !tapping && !driving && barSlot >= 0;
		int slot = tapping ? tapSlot : driving ? driveSlot : barring ? barSlot : readied();
		boolean pressed = tapping || driving || barring || key.isDown();
		// a Flame Avatar's move: this key is it, pressed and let go
		int avatar = slot >= AVATAR && slot < CINDERFALL ? slot - AVATAR : -1;
		// an Emberborn's Cinderfall: one call on each press (the server checks the heat and the wait)
		boolean cinder = slot == CINDERFALL && minecraft.player != null && minecraft.gui.screen() == null && pressed;
		if (cinder && !cinderWas && net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(
			com.jaymospowers.power.ember.Cinderfall.Cast.TYPE)) {
			net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new com.jaymospowers.power.ember.Cinderfall.Cast());
		}
		cinderWas = cinder;
		com.jaymospowers.client.power.ember.FlameAvatarClient.readyMove(avatar,
			avatar >= 0 && minecraft.player != null && minecraft.gui.screen() == null && pressed);
		KeyMapping target = slot >= 0 ? mapping(slot) : null;
		boolean down = target != null && minecraft.player != null && minecraft.gui.screen() == null && pressed;
		if (down) {
			if (holding != target) {
				release();
				holding = target;
			}
			target.setDown(true);
		} else {
			release();
		}
	}

	/** Lets go of the power key this key was holding, unless its own key is held. */
	private static void release() {
		if (holding == null) {
			return;
		}
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(holding);
		boolean own = bound.getType() == InputConstants.Type.KEYBOARD && bound.getValue() > 0 && InputConstants.isKeyDown(bound.getValue());
		if (!own) {
			holding.setDown(false);
		}
		holding = null;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymospowers").resolve("ready_move.txt");
	}
}
