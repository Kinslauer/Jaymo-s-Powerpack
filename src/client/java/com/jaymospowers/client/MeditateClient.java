package com.jaymospowers.client;

import com.jaymospowers.core.Meditate;
import com.jaymospowers.core.Sitting;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * The Meditate key (I by default; shown as Shadowbox since Motion patch 0): held, it tells the server; let go (or a screen
 * opens), it tells it again. The Sit key (] by default): a tap does the ] wheel's last pick (nothing at first;
 * Sit is one of them, {@link Sitting}); held a moment, it opens the ] wheel ({@link ActionWheelScreen}). (Andy, 2026-12-10) Both work on the
 * ground and in the air alike: the key no longer swaps falling poses (that's Settings and Sneak now, {@link FreefallDive}).
 *
 * <p>(Andy, 2026-12-16, after "i need a way to use abilities with their shift and hold modifiers with the ] wheel" of
 * 2026-12-13, which had ] itself work a picked ability) The Wheel pick key works whatever was picked last on the wheel,
 * in combat or out of it. A power move picked on the Powers ring, or the Class ability ({@link ActionWheelScreen#armed}),
 * is that ability's own key while the Wheel pick key is held, so a tap, a hold, a charge and Sneak all work as they do on
 * it; anything else picked goes on the press, as a tap of ] does. ] is the wheel's key again: tap, the last
 * pick (a picked ability as a tap of its key), hold, the wheel; Sneak + double ] is gone.
 *
 * <p>(Andy, 2026-12-16) While a prompt names ] for a wheel option ({@link WheelPrompts}), a press of
 * ] or of the Wheel pick key goes straight there instead.
 *
 * <p>(Andy, 2026-12-17: letting go in the middle of the ] wheel, or clicking it, "should unbind any action from your ] and
 * control, so it goes back to sprint until you rebind") With nothing on the wheel ({@link ActionWheelScreen#empty}), the
 * Wheel pick key is a second sprint key ({@link #sprint}); with something on it, a Wheel pick key that shares the sprint
 * key's key works the pick alone and doesn't sprint.
 */
final class MeditateClient {
	/** The Wheel pick key's name and its first key (the player can bind it anywhere in Controls). */
	static final String PICK_NAME = "key.jaymospowers.wheel_pick";
	static final int PICK_DEFAULT = InputConstants.KEY_LCONTROL;
	private static KeyMapping key;
	private static KeyMapping sit;
	private static KeyMapping pick;
	private static boolean wasDown;
	/** (Andy, 2026-12-01) Held this long (ticks), ] opens the wheel ({@link ActionWheelScreen}); let go sooner, it does the last pick. */
	private static final int WHEEL_HOLD = 6;
	/** How long ] has been held since a press (ticks), or -1 when it isn't. */
	private static int held = -1;
	/** The ability the Wheel pick key is holding down ({@link ActionWheelScreen#armed}; ARMED_NONE: none), and for how long (ticks). */
	private static int armed = ActionWheelScreen.ARMED_NONE, ticks;
	/** The Wheel pick key is holding the sprint key down for an empty wheel ({@link #sprint}). */
	private static boolean sprinting;

	private MeditateClient() {
	}

	/** The Sit key (] by default), which opens the ] wheel. */
	static KeyMapping sitKey() {
		return sit;
	}

	/** The Wheel pick key, which works the wheel's last pick. */
	static KeyMapping pickKey() {
		return pick;
	}

	static void init() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.meditate", InputConstants.KEY_I, JaymosPowersClient.CATEGORY));
		sit = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.sit", InputConstants.KEY_RBRACKET, JaymosPowersClient.CATEGORY));
		pick = KeyMappingHelper.registerKeyMapping(new KeyMapping(PICK_NAME, PICK_DEFAULT, JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(MeditateClient::tick);
		// (before the player reads the sprint key, in its tick)
		ClientTickEvents.START_CLIENT_TICK.register(MeditateClient::sprint);
	}

	/**
	 * (Andy, 2026-12-17) The Wheel pick key and sprint, each tick before the player's: with nothing on the ] wheel, the Wheel
	 * pick key held is the sprint key held (pressed and let go as it is, so toggle sprint toggles); with something on it, a
	 * Wheel pick key on the sprint key's own key holds the sprint key up, so the press works the pick and not a sprint too.
	 */
	private static void sprint(Minecraft minecraft) {
		KeyMapping run = minecraft.options.keySprint;
		boolean shared = pick.same(run);
		boolean live = minecraft.player != null && minecraft.gui.screen() == null;
		boolean empty = ActionWheelScreen.empty();
		boolean want = live && !shared && empty && !pick.isUnbound() && pick.isDown();
		if (want != sprinting) {
			sprinting = want;
			if (want) {
				run.setDown(true);
			} else if (!ownKeyDown(run)) {
				run.setDown(false);
			}
		}
		if (live && shared && !empty && pick.isDown() && !minecraft.options.toggleSprint().get()) {
			run.setDown(false);
		}
	}

	/** Whether {@code mapping}'s own key is held down right now (a keyboard key; a mouse button counts as not). */
	private static boolean ownKeyDown(KeyMapping mapping) {
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
		return bound.getType() == InputConstants.Type.KEYBOARD && bound.getValue() > 0 && InputConstants.isKeyDown(bound.getValue());
	}

	/** A press of the Wheel pick key: a prompted wheel option, else the picked ability held as its key, else the last pick. */
	private static void pickPress(Minecraft minecraft) {
		if (armed != ActionWheelScreen.ARMED_NONE || WheelPrompts.press(minecraft)) {
			return;
		}
		int ability = ActionWheelScreen.armed(minecraft.player);
		if (ability == ActionWheelScreen.ARMED_NONE) {
			// (nothing on the wheel: this key sprints, quietly, {@link #sprint})
			ActionWheelScreen.tap(minecraft.player, true);
			return;
		}
		armed = ability;
		ticks = 0;
		ActionWheelScreen.drive(armed, true);
	}

	/** The Wheel pick key holding the picked ability's key, each tick: let go once it is (held at least a tap's length). */
	private static void drive(Minecraft minecraft) {
		if (armed == ActionWheelScreen.ARMED_NONE) {
			return;
		}
		if (minecraft.gui.screen() != null || ++ticks > ReadyMove.TAP_TICKS && !pick.isDown()) {
			stopDriving();
			return;
		}
		ActionWheelScreen.drive(armed, true);
	}

	/** Lets go of whatever the Wheel pick key was holding (let go, a screen opened, or the world was left). */
	private static void stopDriving() {
		if (armed != ActionWheelScreen.ARMED_NONE) {
			ActionWheelScreen.drive(armed, false);
		}
		armed = ActionWheelScreen.ARMED_NONE;
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.player == null || minecraft.getConnection() == null) {
			wasDown = false;
			held = -1;
			stopDriving();
			while (sit.consumeClick()) {
				// nothing to sit in
			}
			while (pick.consumeClick()) {
				// nothing to pick
			}
			return;
		}
		while (sit.consumeClick()) {
			// (Andy, 2026-12-10) on the ground or in the air alike: falling poses are Sneak's now (FreefallDive), not this key's
			if (minecraft.gui.screen() == null && held < 0 && !WheelPrompts.press(minecraft)) {
				held = 0;
			}
		}
		while (pick.consumeClick()) {
			if (minecraft.gui.screen() == null) {
				pickPress(minecraft);
			}
		}
		drive(minecraft);
		if (held >= 0) {
			if (minecraft.gui.screen() != null) {
				held = -1;
			} else if (sit.isDown()) {
				// held: the ] wheel
				if (++held >= WHEEL_HOLD) {
					held = -1;
					ActionWheelScreen.open(sit);
				}
			} else {
				// a tap: whatever was last picked on the wheel (or change how you sit, while sat in meditation)
				held = -1;
				ActionWheelScreen.tap(minecraft.player, false);
			}
		}
		boolean down = key.isDown() && minecraft.gui.screen() == null;
		if (down != wasDown) {
			wasDown = down;
			ClientPlayNetworking.send(new Meditate.Key(down));
		}
	}
}
