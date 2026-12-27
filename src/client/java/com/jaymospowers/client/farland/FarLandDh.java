package com.jaymospowers.client.farland;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import java.io.File;
import java.nio.file.Path;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

/** Distant Horizons' public API as {@link FarLandClient} uses it, kept apart so its classes load only when it's installed. */
final class FarLandDh {
	private FarLandDh() {
	}

	/** Its own folder for {@code level}, or null while it hasn't opened it. */
	static @Nullable Path folder(ClientLevel level) {
		IDhApiLevelWrapper wrapper = wrapper(level);
		File folder = wrapper == null ? null : wrapper.getDhSaveFolder();
		return folder == null || !folder.isDirectory() ? null : folder.toPath();
	}

	/** Has it make {@code chunk} into far land; whether it took it. */
	static boolean give(ClientLevel level, LevelChunk chunk) {
		IDhApiLevelWrapper wrapper = wrapper(level);
		return wrapper != null && DhApi.Delayed.terrainRepo.overwriteChunkDataAsync(wrapper, new Object[] {chunk, level}).success;
	}

	private static @Nullable IDhApiLevelWrapper wrapper(ClientLevel level) {
		if (DhApi.Delayed.worldProxy == null || DhApi.Delayed.terrainRepo == null || !DhApi.Delayed.worldProxy.worldLoaded()) {
			return null;
		}
		for (IDhApiLevelWrapper wrapper : DhApi.Delayed.worldProxy.getAllLoadedLevelWrappers()) {
			if (wrapper.getWrappedMcObject() == level) {
				return wrapper;
			}
		}
		return null;
	}
}
