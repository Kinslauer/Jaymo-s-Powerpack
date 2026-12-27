package com.jaymospowers.power.zfighter.pangaea;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** For {@code mixin/PangaeaRegionsMixin}: whose folder a chunk is in ({@link PangaeaJoined#folder}). */
public final class PangaeaDisk {
	/** What a joining's folders end in, before its number. */
	public static final String FOLDER = "_pangaea";

	private PangaeaDisk() {
	}

	public static int folder(ResourceKey<Level> level, long chunk) {
		return PangaeaJoined.folder(level, chunk);
	}
}
