package com.jaymospowers.compat;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * The heights Distant Horizons may turn into far terrain. A One Dimension world stacks the high sky, the Aether and the
 * Cloud Sea over the Overworld (and the Nether under it) in one tall level, and Distant Horizons reads a chunk's whole
 * column, so its far terrain was the Aether's islands and the Cloud Sea's banks hanging overhead instead of the land out to
 * the horizon. In a stacked world it now reads only the Overworld band (in the Wroth, the Wroth's); anywhere else this answers null and nothing changes.
 */
public final class DhBand {
	/** The last stacked level read and its Overworld band {min, max exclusive}; reused for chunks that don't know their level. */
	private static volatile Level lastLevel;
	private static volatile int[] lastBand;

	private DhBand() {
	}

	/** The Overworld band {min, max exclusive} of the level this chunk belongs to, or null to leave the chunk whole. */
	public static int[] of(ChunkAccess chunk) {
		if (chunk instanceof LevelChunk levelChunk) {
			return of(levelChunk.getLevel());
		}
		// a chunk with no level (Distant Horizons' own generation) gets the band only if it is as tall as the stacked level
		Level level = lastLevel;
		return level != null && chunk.getMinY() == level.getMinY() && chunk.getHeight() == level.getHeight() ? lastBand : null;
	}

	/** The own band {min, max exclusive} of {@code level} (the Overworld's, or the Wroth's), or null if it isn't stacked (or not known to be yet). */
	public static int[] of(Level level) {
		if (level != lastLevel) {
			int[] band = read(level);
			if (band != null) {
				// only a found band is kept: a client may not know the stack's layout on its first chunk
				lastBand = band;
				lastLevel = level;
			}
			return band;
		}
		return lastBand;
	}

	private static int[] read(Level level) {
		if (level == null) {
			return null;
		}
		int min = Integer.MAX_VALUE;
		int max = Integer.MIN_VALUE;
		boolean other = false;
		for (int y = level.getMinY(); y <= level.getMaxY(); y += 16) {
			if (Stacked.realm(level, y + 8) == level.dimension()) {
				min = Math.min(min, y);
				max = Math.max(max, y + 16);
			} else {
				other = true;
			}
		}
		return other && min < max ? new int[] {min, max} : null;
	}
}
