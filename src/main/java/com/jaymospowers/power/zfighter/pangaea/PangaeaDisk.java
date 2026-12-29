package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.past.PastVisits;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** For {@code mixin/PangaeaRegionsMixin}: whose folder a chunk is in ({@link PangaeaJoined#folder}); a visit to a past day has one of its own too. */
public final class PangaeaDisk {
	/** What a joining's folders end in, before its number. */
	public static final String FOLDER = "_pangaea";

	private PangaeaDisk() {
	}

	public static int folder(ResourceKey<Level> level, long chunk) {
		int visit = PastVisits.folder(level);
		return visit != 0 ? visit : PangaeaJoined.folder(level, chunk);
	}
}
