package com.jaymoskingdoms.client;

import java.util.function.BiConsumer;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Hands a pick made in one of our wheels that Jaymo's Powers' ] wheel opens (the horse and dog wheels) to Powers, so a tap of
 * ] makes it again (Andy, 2026-12-10: a tap "should always get you the last action"). Without Powers it does nothing.
 */
public final class WheelRepeatShare {
	/** Powers' {@code WheelRepeat.SHARE}: a {@code BiConsumer<String, Runnable>} of the ] wheel slot's name and the pick. */
	private static final String SHARE = "jaymospowers:wheel_repeat";

	private WheelRepeatShare() {
	}

	/** {@code pick} was made in the menu the ] wheel's slot {@code slot} ({@code "horse"}, {@code "dog"}) opens. */
	@SuppressWarnings("unchecked")
	public static void remember(String slot, Runnable pick) {
		if (FabricLoader.getInstance().getObjectShare().get(SHARE) instanceof BiConsumer<?, ?> share) {
			((BiConsumer<String, Runnable>)share).accept(slot, pick);
		}
	}
}
