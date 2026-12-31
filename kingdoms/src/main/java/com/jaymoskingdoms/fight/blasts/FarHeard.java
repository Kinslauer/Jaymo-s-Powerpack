package com.jaymoskingdoms.fight.blasts;

import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Trees and buildings coming down are heard far off (Andy, 2026-12-18: "an explosion and tree felling like this should be
 * heard from this many blocks away"): a trunk or a wall giving way sends a far crack, its landing a far thud, carrying by
 * how many blocks come down (a small tree about 48 blocks, a giant one 128). Powers' {@code core.FarSounds} plays them
 * to the players out there, and dulls and delays them on their side; Kingdoms only says what fell, through the object
 * share {@link #SHARE}. Without Powers there are no far sounds.
 */
public final class FarHeard {
	static final String SHARE = "jaymospowers:far_sound";
	/** A building's landing (not a tree's) carries only when this many blocks come down together. */
	static final int FEWEST = 6;

	private static @Nullable Consumer<Object[]> send;

	private FarHeard() {
	}

	@SuppressWarnings("unchecked")
	public static void register() {
		FabricLoader.getInstance().getObjectShare().whenAvailable(SHARE, (key, value) -> {
			if (value instanceof Consumer<?> consumer) {
				send = (Consumer<Object[]>) consumer;
			}
		});
	}

	/** {@code blocks} of a tree or building give way at {@code at}. */
	public static void crack(ServerLevel level, Vec3 at, int blocks) {
		heard(level, at, "crack", blocks);
	}

	/** {@code blocks} of a tree or building land at {@code at}. */
	public static void thud(ServerLevel level, Vec3 at, int blocks) {
		heard(level, at, "thud", blocks);
	}

	private static void heard(ServerLevel level, Vec3 at, String kind, int blocks) {
		Consumer<Object[]> to = send;
		if (to != null && blocks > 0) {
			to.accept(new Object[] {level, at, kind, blocks});
		}
	}
}
