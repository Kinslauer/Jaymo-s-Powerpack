package com.jaymospowers.client;

import com.jaymospowers.client.bits.BiomeTitle;
import com.jaymospowers.client.hud.HudZones;
import com.jaymospowers.client.hud.TipCard;
import com.jaymospowers.client.hud.TitleCard;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * Coordinates {@link TextureLook} and {@link LowEndMode} switches so they never collide with each other or pile HUD
 * clutter (toasts, tip cards, biome titles, title cards, or the white-bordered Mojang reload bar) on screen.
 */
public final class LookSwitch {
	/** How long after a switch finishes (ms) to keep toasts and place titles quiet so late reload popups stay hidden. */
	static final long SETTLE_MS = 2000L;

	private static final Deque<Runnable> QUEUE = new ArrayDeque<>();
	private static boolean initialized;
	private static boolean reloading;
	private static boolean owningNextOverlay;
	private static long quietUntil;

	private LookSwitch() {
	}

	static void init() {
		if (initialized) {
			return;
		}
		initialized = true;
		ClientTickEvents.END_CLIENT_TICK.register(LookSwitch::tick);
	}

	/** True while a look switch is reloading or settling; suppresses toasts, tip cards, biome titles and title cards. */
	public static boolean quiet() {
		return reloading || Util.getMillis() < quietUntil;
	}

	/** Claims the next {@link LoadingOverlay} created by {@link #reload}, so it draws a plain dark veil with no bar. */
	public static boolean claimOverlay() {
		if (owningNextOverlay) {
			owningNextOverlay = false;
			return true;
		}
		return false;
	}

	/** Called while our look-switch veil is drawing so zoned HUD elements stay hidden underneath. */
	public static void holdHud() {
		HudZones.hideFor(100L);
	}

	/** Clears existing HUD clutter and opens the quiet window for a look switch. */
	static void begin(Minecraft minecraft) {
		clearClutter(minecraft);
		quietUntil = Math.max(quietUntil, Util.getMillis() + SETTLE_MS);
	}

	/**
	 * Runs {@code action} once no reload is in progress, serializing {@link TextureLook} and {@link LowEndMode} so
	 * shader and preset changes never race against a resource pack reload.
	 */
	static void runWhenIdle(Minecraft minecraft, Runnable action) {
		if (reloading || minecraft.gui.overlay() instanceof LoadingOverlay) {
			QUEUE.addLast(action);
			return;
		}
		action.run();
	}

	/**
	 * Starts a silent resource pack reload (clean dark veil, no progress bar or toasts) and runs {@code after} on the
	 * client thread once the reload and atlas swap have completed.
	 */
	static void reload(Minecraft minecraft, @Nullable Runnable after) {
		begin(minecraft);
		reloading = true;
		owningNextOverlay = true;
		CompletableFuture<Void> future = minecraft.reloadResourcePacks();
		// If Minecraft queued onto an already-running reload instead of creating a new LoadingOverlay, don't leak the flag.
		owningNextOverlay = false;
		future.whenCompleteAsync((ignored, error) -> {
			reloading = false;
			quietUntil = Math.max(quietUntil, Util.getMillis() + SETTLE_MS);
			clearClutter(minecraft);
			if (minecraft.level != null) {
				minecraft.levelExtractor.allChanged();
			}
			if (after != null) {
				after.run();
			}
			drain(minecraft);
		}, minecraft);
	}

	private static void tick(Minecraft minecraft) {
		if (!QUEUE.isEmpty() && !reloading && !(minecraft.gui.overlay() instanceof LoadingOverlay)) {
			drain(minecraft);
		}
	}

	private static void drain(Minecraft minecraft) {
		while (!QUEUE.isEmpty() && !reloading && !(minecraft.gui.overlay() instanceof LoadingOverlay)) {
			QUEUE.pollFirst().run();
		}
	}

	private static void clearClutter(Minecraft minecraft) {
		minecraft.gui.toastManager().clear();
		minecraft.gui.toastManager().hideNowPlayingToast();
		TipCard.clear();
		BiomeTitle.clear();
		TitleCard.clear();
	}
}
