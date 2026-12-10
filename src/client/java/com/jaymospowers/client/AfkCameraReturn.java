package com.jaymospowers.client;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Andy (2026-12-10, a clip): "the cutscenes are buggy on reentry". Coming back from the idle camera (Ji AFK Cinematic)
 * the view swooped in through your head, hung in first person with your body gone for most of a second, then backed out
 * to the shoulder. That was Shoulder Surfing Reloaded's camera: all through the idle shots it kept measuring how far it
 * could sit behind you along the shot's own direction (often straight into the ground), so the distance it keeps had
 * shrunk to nothing, and once the shots stopped it grew back out from your eyes at its own easing, drawing you see-through
 * while it was that close. As the idle camera hands the view back ({@code AfkCameraReturnMixin}) Shoulder Surfing starts
 * over from its settled view, so you're simply back behind your shoulder. Nothing happens without Shoulder Surfing.
 */
public final class AfkCameraReturn {
	private static final boolean SHOULDER_SURFING = FabricLoader.getInstance().isModLoaded("shouldersurfing");

	private AfkCameraReturn() {
	}

	/** The idle camera has just given the view back. */
	public static void returned() {
		if (!SHOULDER_SURFING) {
			return;
		}
		try {
			Settle.now();
		} catch (LinkageError | RuntimeException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Shoulder Surfing: couldn't settle its camera after the idle camera ({})", e.toString());
		}
	}

	/** Kept apart so Shoulder Surfing's classes load only when it's there. */
	private static final class Settle {
		static void now() {
			com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing.getInstance().resetState();
			// and set up now, not at its next tick, so not one frame is drawn from the shrunk distance
			com.github.exopandora.shouldersurfing.client.ShoulderSurfing.getInstance().getCamera().tick();
		}
	}
}
