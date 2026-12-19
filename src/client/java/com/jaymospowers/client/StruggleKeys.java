package com.jaymospowers.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.world.phys.HitResult;

/**
 * The keys that struggle against a hold (a grapple, an execution, webbing, being carried): a fresh press of jump, sneak or
 * any walk key, or a swing at nothing (a swing that lands on someone is a blow, not a struggle). Read at the start of each
 * client tick, so every hold's own client code sees the same press that tick; the server still counts heaves at its own pace.
 * <p>
 * Andy's accessibility pick i1 (2026-12-19): holding a struggle key down counts as steady presses, one each
 * {@link #HOLD_EVERY} ticks after the first, a middling pace (a quick masher still gets out sooner), so nobody has to hammer
 * a key. Nothing new is said on screen.
 */
public final class StruggleKeys {
	private static final boolean[] WAS = new boolean[7];
	private static boolean pressed;
	/** A struggle key held down counts again this often (ticks): four presses a second. */
	public static final int HOLD_EVERY = 5;
	/** Ticks a struggle key has been held since the last press counted (0: none held). */
	private static int heldFor;

	private StruggleKeys() {
	}

	public static void register() {
		ClientTickEvents.START_CLIENT_TICK.register(StruggleKeys::tick);
	}

	/** Whether a struggle key was freshly pressed this tick (never while a screen is open). */
	public static boolean pressed() {
		return pressed;
	}

	private static void tick(Minecraft minecraft) {
		Options options = minecraft.options;
		KeyMapping[] keys = {options.keyJump, options.keyShift, options.keyUp, options.keyDown, options.keyLeft, options.keyRight, options.keyAttack};
		boolean open = minecraft.gui.screen() != null;
		boolean fresh = false, held = false;
		for (int i = 0; i < keys.length; i++) {
			// (a swing at nothing still struggles while HandsOff keeps it from swinging: read as it is)
			boolean down = (keys[i] == options.keyAttack ? HandsOff.raw(keys[i]) : keys[i].isDown()) && !open;
			if (down && !WAS[i]) {
				boolean blow = keys[i] == options.keyAttack && minecraft.hitResult != null && minecraft.hitResult.getType() == HitResult.Type.ENTITY;
				fresh |= !blow;
			}
			// (a held swing keeps heaving only while it's at nothing)
			held |= down && !(keys[i] == options.keyAttack && minecraft.hitResult != null && minecraft.hitResult.getType() == HitResult.Type.ENTITY);
			WAS[i] = down;
		}
		if (fresh) {
			heldFor = 1;
		} else if (held && heldFor > 0) {
			if (++heldFor > HOLD_EVERY) {
				heldFor = 1;
				fresh = true;
			}
		} else {
			heldFor = 0;
		}
		pressed = fresh && minecraft.player != null;
	}
}
