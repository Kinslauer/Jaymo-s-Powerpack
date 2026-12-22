package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.films.BossIntroClient;
import com.jaymoskingdoms.client.films.FarmWakeFilmClient;
import com.jaymoskingdoms.client.films.LoreFilmClient;
import com.jaymoskingdoms.client.films.PlaceIntroClient;
import com.jaymoskingdoms.client.scenes.StorySceneClient;
import com.jaymoskingdoms.client.spirits.ClashCinematic;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * Andy (2026-12-17, after a click to skip a camp's film swung his sword): "the left click fires swing often when unintended
 * can you stop it from firing within cutscenes". While one of this mod's films has the camera (place and boss entrances,
 * lore films, the farmhand's wake, handshakes, spirit clashes, story scenes), attack and use read as up and their presses
 * are spent ({@code mixin.tweaks.HandsOffKeysMixin}), and nothing swings, digs, uses, eats or places
 * ({@code mixin.tweaks.HandsOffActionsMixin}). The films still see the real keys ({@link #raw}): a click skips one, and
 * only skips it. A place's entrance gives the hands back as you walk off ({@link PlaceIntroClient#mouseHeld}), his pick.
 * <p>
 * When a film ends, and when a talk's camera does ({@link DialogueCinematic}, whose clicks are its own while it runs), a
 * button still held stays dead until it's let go, and (his note: "and for a few seconds after so buffered clicks are
 * swallowed") every click is swallowed for {@link #GRACE_MS} more. Jaymo's Powers gates its own scenes the same way.
 * <p>
 * Holding a log ({@link LogCarryClient}) the hands are off too: its clicks set it down, swing it, change grip or heave it.
 */
public final class HandsOff {
	/** How long clicks stay swallowed after a film ends (ms, wall clock: films run on real time). */
	public static final long GRACE_MS = 2000L;

	private static boolean on, talking, latched, peeking;
	private static long graceUntil;

	private HandsOff() {
	}

	public static void register() {
		// once a tick, ahead of the keys' handling (the keys are read many times a tick; this is read once)
		ClientTickEvents.START_CLIENT_TICK.register(HandsOff::tick);
	}

	private static void tick(Minecraft minecraft) {
		boolean now = minecraft.player != null && film();
		boolean talk = minecraft.player != null && DialogueCinematic.on();
		if (on && !now || talking && !talk) {
			graceUntil = System.currentTimeMillis() + GRACE_MS;
			latched = true;
		}
		on = now;
		talking = talk;
	}

	private static boolean film() {
		return PlaceIntroClient.mouseHeld() || BossIntroClient.locked() || LoreFilmClient.locked() || FarmWakeFilmClient.running()
			|| HandshakeCinematic.running() || ClashCinematic.locked() || StorySceneClient.running();
	}

	/** Whether a film has the hands just now, or one has only just let them go. */
	public static boolean off() {
		if (peeking) {
			return false;
		}
		if (on || LogCarryClient.holding()) {
			// (holding a log, the clicks are the log's: LogCarryClient)
			return true;
		}
		if (latched) {
			Minecraft minecraft = Minecraft.getInstance();
			if (raw(minecraft.options.keyAttack) || raw(minecraft.options.keyUse)) {
				return true;
			}
			latched = false;
		}
		return System.currentTimeMillis() < graceUntil;
	}

	/** A button still held stays dead until it's let go (a log just set down or thrown: {@link LogCarryClient}). */
	public static void latch() {
		latched = true;
	}

	/** {@code key} as it really is, for whatever reads it through a film (its skip, a barrage's beat, the latch above). */
	public static boolean raw(KeyMapping key) {
		boolean before = peeking;
		peeking = true;
		try {
			return key.isDown();
		} finally {
			peeking = before;
		}
	}
}
