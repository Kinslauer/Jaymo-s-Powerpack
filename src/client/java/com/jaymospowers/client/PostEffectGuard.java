package com.jaymospowers.client;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.resources.Identifier;

/**
 * Our screen effects that failed to build this session (the impact frame, hurt grey, Chrono's slow and warp, Wind's
 * sense, the Gravity lens). Vanilla answers a post chain that won't compile by dropping the resource packs and leaving
 * the world; for one of ours that's cancelled ({@code PostChainGuardMixin}) and the effect is simply no longer asked for
 * until the game restarts. Andy (2026-12-11), from Vanilla+, where the impact flash kicked players to the title screen.
 */
public final class PostEffectGuard {
	private static final Set<Identifier> BROKEN = new HashSet<>();

	private PostEffectGuard() {
	}

	/** Whether {@code effect} may still be asked for. */
	public static boolean ok(Identifier effect) {
		return !BROKEN.contains(effect);
	}

	/** {@code effect} failed to build: it's left out from now on. */
	public static void failed(Identifier effect) {
		if (BROKEN.add(effect)) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Screen effect {} failed to build; it's off for this session", effect);
		}
	}
}
