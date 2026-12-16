package com.jaymospowers.client;

import com.jaymospowers.core.Meditate;
import com.jaymospowers.core.Sitting;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * The Meditate key (I by default; shown as Shadowbox since Motion patch 0): held, it tells the server; let go (or a screen
 * opens), it tells it again. The Sit key (] by default): a tap does the ] wheel's last pick (Sit at first, see
 * {@link Sitting}); held a moment, it opens the ] wheel ({@link ActionWheelScreen}). (Andy, 2026-12-10) Both work on the
 * ground and in the air alike: the key no longer swaps falling poses (that's Settings and Sneak now, {@link FreefallDive}).
 *
 * <p>(Andy, 2026-12-13: "i need a way to use abilities with their shift and hold modifiers with the ] wheel, maybe shift +
 * double ] to bring the wheel back after you have an ability selected?") While the last pick is an ability
 * ({@link ActionWheelScreen#armed}: a move on the Powers ring, or the Class ability), ] is that ability's own key: held,
 * its key is held, so a tap, a hold, a charge and Sneak all work as they do on it. Sneak and ] pressed twice quickly
 * brings the wheel back (the second press held opens it, as holding ] does otherwise). So a Sneak tap waits
 * {@link #DOUBLE_TAP} ticks to be sure it isn't the first of two, and Sneak is kept down for it if it was let go meanwhile;
 * Sneak and ] held past that is the move's Sneak hold. Anything else picked last, ] is as it was.
 *
 * <p>(Andy, 2026-12-16) While a prompt names ] for a wheel option ({@link WheelPrompts}, the Takedowns window), any press
 * goes straight there instead, ahead of the wheel, the last pick and a picked ability.
 */
final class MeditateClient {
	private static KeyMapping key;
	private static KeyMapping sit;
	private static boolean wasDown;
	/** (Andy, 2026-12-01) Held this long (ticks), ] opens the wheel ({@link ActionWheelScreen}); let go sooner, it does the last pick. */
	private static final int WHEEL_HOLD = 6;
	/** How long ] has been held since a press on the ground (ticks), or -1 when it isn't. */
	private static int held = -1;
	/** Ticks between two presses of ] with Sneak for them to bring the wheel back (with an ability picked). */
	static final int DOUBLE_TAP = 5;
	/**
	 * ] with an ability picked: not pressed; held down as its key; pressed with Sneak, not yet known to be a hold; let go
	 * after a press with Sneak, waiting for a second press.
	 */
	private static final int IDLE = 0, DRIVE = 1, SNEAK_PRESS = 2, SNEAK_GAP = 3;
	private static int phase = IDLE;
	/** The ability ] works this press ({@link ActionWheelScreen#armed}), and the ticks into {@link #SNEAK_PRESS} or {@link #SNEAK_GAP}. */
	private static int armed = ActionWheelScreen.ARMED_NONE, ticks;
	/** A late Sneak tap: ticks till it goes (0: none), and for the class key, the tick it's let go again. */
	private static int lateTap, lateRelease;
	/** Ticks left that Sneak is held for a late Sneak tap, which held it because it was let go meanwhile (0: not held). */
	private static int sneakLeft;
	/**
	 * (Andy, 2026-12-13: "have the game tell you to double tap to go back") Whether the way back to the wheel has been told
	 * since the ability was picked: the first time ] is held as long as it once took to open the wheel, it's said again.
	 */
	private static boolean toldWayBack;

	private MeditateClient() {
	}

	/** The Sit key (] by default), which opens the ] wheel. */
	static KeyMapping sitKey() {
		return sit;
	}

	static void init() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.meditate", InputConstants.KEY_I, JaymosPowersClient.CATEGORY));
		sit = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.sit", InputConstants.KEY_RBRACKET, JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(MeditateClient::tick);
	}

	/** An ability was just picked on the wheel (and its message has said the way back): the reminder is due again. */
	static void picked() {
		toldWayBack = false;
	}

	/** A press of ]: with an ability picked it works the ability ({@link #drive}); else held a moment it opens the wheel. */
	private static void press(Minecraft minecraft) {
		if (phase == IDLE && WheelPrompts.press(minecraft)) {
			// (Andy, 2026-12-16) a prompt names ] for a wheel option: straight there, the wheel's pick untouched
			return;
		}
		if (phase == SNEAK_GAP) {
			// (Sneak + double ]) the wheel back, held open by this press: let go to pick, as holding ] does
			phase = IDLE;
			ActionWheelScreen.open(sit);
			return;
		}
		if (phase != IDLE) {
			return;
		}
		armed = ActionWheelScreen.armed(minecraft.player);
		if (armed == ActionWheelScreen.ARMED_NONE) {
			held = 0;
		} else if (minecraft.player.isShiftKeyDown()) {
			phase = SNEAK_PRESS;
			ticks = 0;
		} else {
			phase = DRIVE;
			ticks = 0;
			ActionWheelScreen.drive(armed, true);
		}
	}

	/** ] working the picked ability's key, each tick. */
	private static void drive(Minecraft minecraft) {
		if (minecraft.gui.screen() != null) {
			stopDriving(minecraft);
			return;
		}
		switch (phase) {
			case DRIVE -> {
				// (held at least as long as a tap of ] holds a move's key, however quick the press: it's read a tick on)
				if (++ticks > ReadyMove.TAP_TICKS && !sit.isDown()) {
					phase = IDLE;
				} else if (ticks >= WHEEL_HOLD && !toldWayBack && sit.isDown()) {
					// held as if for the wheel: say once how to get it back
					toldWayBack = true;
					minecraft.player.sendOverlayMessage(Component.translatable("message.jaymospowers.action_wheel.way_back",
						sit.getTranslatedKeyMessage()));
				}
				ActionWheelScreen.drive(armed, phase == DRIVE);
			}
			case SNEAK_PRESS -> {
				if (!sit.isDown()) {
					// let go: a Sneak tap, unless ] comes again
					phase = SNEAK_GAP;
					ticks = 0;
				} else if (++ticks >= DOUBLE_TAP) {
					// held: the move's Sneak hold, from now
					phase = DRIVE;
					ticks = ReadyMove.TAP_TICKS;
					ActionWheelScreen.drive(armed, true);
				}
			}
			case SNEAK_GAP -> {
				if (++ticks >= DOUBLE_TAP) {
					phase = IDLE;
					lateTap(minecraft);
				}
			}
			default -> {
			}
		}
		if (lateTap > 0 && --lateTap == 0) {
			if (armed == ActionWheelScreen.ARMED_CLASS) {
				ActionWheelScreen.drive(armed, true);
				lateRelease = 1;
			} else if (armed >= 0) {
				ReadyMove.tap(armed);
			}
		} else if (lateRelease > 0 && --lateRelease == 0) {
			ActionWheelScreen.drive(armed, false);
		}
		if (sneakLeft > 0 && --sneakLeft == 0) {
			letGoOfSneak(minecraft);
		}
	}

	/**
	 * The Sneak tap, now that no second press came: next tick, with Sneak held for it if it was let go meanwhile (so the
	 * server sees Sneak first, as it does for the key itself). Not with toggled Sneak, where letting go of it was a choice.
	 */
	private static void lateTap(Minecraft minecraft) {
		if (!minecraft.options.keyShift.isDown() && !minecraft.options.toggleCrouch().get()) {
			minecraft.options.keyShift.setDown(true);
			sneakLeft = 2 + ReadyMove.TAP_TICKS + 2;
		}
		// (next tick: the server has Sneak by then)
		lateTap = 2;
	}

	/** Lets go of whatever ] was working (a screen opened, or the world was left). */
	private static void stopDriving(Minecraft minecraft) {
		if (phase == DRIVE || lateRelease > 0) {
			ActionWheelScreen.drive(armed, false);
		}
		phase = IDLE;
		lateTap = 0;
		lateRelease = 0;
		if (sneakLeft > 0) {
			sneakLeft = 0;
			letGoOfSneak(minecraft);
		}
	}

	/** Lets go of the Sneak a late Sneak tap held, unless its own key is down again. */
	private static void letGoOfSneak(Minecraft minecraft) {
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(minecraft.options.keyShift);
		boolean own = bound.getType() == InputConstants.Type.KEYBOARD && bound.getValue() > 0
			&& InputConstants.isKeyDown(bound.getValue());
		if (!own) {
			minecraft.options.keyShift.setDown(false);
		}
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.player == null || minecraft.getConnection() == null) {
			wasDown = false;
			held = -1;
			stopDriving(minecraft);
			while (sit.consumeClick()) {
				// nothing to sit in
			}
			return;
		}
		while (sit.consumeClick()) {
			// (Andy, 2026-12-10) on the ground or in the air alike: falling poses are Sneak's now (FreefallDive), not this key's
			if (minecraft.gui.screen() == null && held < 0) {
				press(minecraft);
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
				// a tap: whatever was last picked on the wheel (Sit, or change how you sit, until something else is)
				held = -1;
				ActionWheelScreen.tap(minecraft.player);
			}
		}
		boolean down = key.isDown() && minecraft.gui.screen() == null;
		if (down != wasDown) {
			wasDown = down;
			ClientPlayNetworking.send(new Meditate.Key(down));
		}
	}
}
