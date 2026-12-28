package com.jaymoskingdoms;

import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/** A test server that won't close says where every thread stands, and ends, so the check fails with a cause instead of hanging. */
public final class CloseWatch implements ModInitializer {
	/** How long closing may take (ms; it takes about three seconds), how often it then looks at the server's thread, and how far apart (ms). */
	private static final long LONGEST = 60_000L, APART = 250L;
	private static final int LOOKS = 12;

	@Override
	public void onInitialize() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			final Thread closing = Thread.currentThread();
			final Thread watch = new Thread(() -> watch(closing, server), "Kingdoms close watch");
			watch.setDaemon(true);
			watch.start();
		});
	}

	private static void watch(final Thread closing, final net.minecraft.server.MinecraftServer server) {
		try {
			Thread.sleep(LONGEST);
			if (!closing.isAlive()) {
				return;
			}
			System.err.println("[close watch] the server hasn't closed after " + LONGEST / 1000L + " s");
			for (int i = 0; i < LOOKS; i++) {
				say(closing, closing.getStackTrace());
				Thread.sleep(APART);
			}
			for (final Map.Entry<Thread, StackTraceElement[]> other : Thread.getAllStackTraces().entrySet()) {
				if (other.getKey() != closing && other.getKey() != Thread.currentThread()) {
					say(other.getKey(), other.getValue());
				}
			}
			chunks(server);
			System.err.flush();
			Runtime.getRuntime().halt(1);
		} catch (final InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** The overworld's chunks that aren't saved yet, and why not. */
	private static void chunks(final net.minecraft.server.MinecraftServer server) {
		try {
			final Object map = server.overworld().getChunkSource().chunkMap;
			for (final String name : new String[] {"updatingChunkMap", "pendingUnloads"}) {
				final java.lang.reflect.Field field = net.minecraft.server.level.ChunkMap.class.getDeclaredField(name);
				field.setAccessible(true);
				final Map<?, ?> holders = (Map<?, ?>) field.get(map);
				System.err.println("[close watch] " + name + ": " + holders.size());
				int shown = 0;
				for (final Object held : holders.values()) {
					final net.minecraft.server.level.ChunkHolder holder = (net.minecraft.server.level.ChunkHolder) held;
					final net.minecraft.world.level.chunk.ChunkAccess chunk = holder.getLatestChunk();
					if ((!holder.isReadyForSaving() || chunk != null && chunk.isUnsaved()) && shown++ < 40) {
						System.err.println("[close watch] " + holder.getPos() + " ready " + holder.isReadyForSaving() + ", " + (chunk == null ? "no chunk" : chunk.getPersistedStatus() + ", unsaved " + chunk.isUnsaved()
							+ ", block entities " + chunk.getBlockEntitiesPos().stream().map(b -> b.toShortString() + " " + chunk.getBlockState(b)).toList()));
					}
				}
			}
		} catch (final Throwable e) {
			e.printStackTrace();
		}
	}

	private static void say(final Thread thread, final StackTraceElement[] stack) {
		final StringBuilder text = new StringBuilder("[close watch] ").append(thread.getName()).append(' ').append(thread.getState());
		for (final StackTraceElement at : stack) {
			text.append("\n    at ").append(at);
		}
		System.err.println(text);
	}
}
