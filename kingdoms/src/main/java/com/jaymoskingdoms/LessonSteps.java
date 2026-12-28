package com.jaymoskingdoms;

import java.util.function.BiConsumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;

/**
 * Kingdoms' part of Jaymo's Powers' small lessons (Andy's picks, 2026-12-27: greeting people and learning names among what's
 * taught first): talking to someone, greeting them and hearing their name each tick a line. Told through Fabric Loader's
 * object share, so without Powers it's nothing.
 */
final class LessonSteps {
	private static final String SHARE = "jaymos:lesson";

	private LessonSteps() {
	}

	/** {@code player} did {@code step}, or ran into what a lesson is about (its name alone). */
	@SuppressWarnings("unchecked")
	static void did(ServerPlayer player, String step) {
		if (FabricLoader.getInstance().getObjectShare().get(SHARE) instanceof BiConsumer<?, ?> lessons) {
			((BiConsumer<ServerPlayer, String>)lessons).accept(player, step);
		}
	}
}
