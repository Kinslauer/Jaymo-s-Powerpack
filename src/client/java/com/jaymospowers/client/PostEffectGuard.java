package com.jaymospowers.client;

import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

/**
 * Our screen effects that failed to build since resources last loaded (the impact frame, hurt grey, Chrono's slow and
 * warp, Wind's sense, the Gravity lens). Vanilla answers a post chain that won't compile by dropping the resource packs
 * and leaving the world; for one of ours that's cancelled ({@code PostChainGuardMixin}) and the effect is simply no
 * longer asked for until the next resource reload. Andy (2026-12-11), from Vanilla+, where the impact flash kicked
 * players to the title screen.
 * <p>
 * Every resource reload (the start-up load, F3+T, a pack change) clears the list, as vanilla's own cache of failed post
 * chains is replaced then ({@code FailedPostChainOnceMixin}). A chain asked for while resources are still loading can
 * come back empty without being broken: Remove Reloading Screen hands back nothing mid-reload, and the title screen's
 * warm-up ({@link Warmup}) can ask before the start-up load is done. Such a miss is forgotten when the reload ends, so
 * the effect is tried again; one that fails with resources loaded stays off until the next reload.
 */
public final class PostEffectGuard {
	private static final Set<Identifier> BROKEN = new HashSet<>();

	private PostEffectGuard() {
	}

	public static void init() {
		ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(com.jaymospowers.JaymosPowers.id("post_effect_guard"),
			(ResourceManagerReloadListener) manager -> BROKEN.clear());
	}

	/** Whether {@code effect} may still be asked for. */
	public static boolean ok(Identifier effect) {
		return !BROKEN.contains(effect);
	}

	/** {@code effect} failed to build: it's left out until resources load again. */
	public static void failed(Identifier effect) {
		if (BROKEN.add(effect)) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Screen effect {} failed to build; it's off until resources reload", effect);
		}
	}
}
