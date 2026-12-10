package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's pick c3, 2026-12-09) Smoke over the roof while a house or an eatery is cooking: from the stove straight up to the
 * first open air under the sky (its chimney, or the roof over it), a curl of campfire smoke that's seen from across town.
 */
final class Chimneys {
	/** How far up a stove's smoke finds its way out; how long where it comes out is remembered (ticks). */
	static final int UP = 16;
	static final long KEEP = 6000L;

	private record Top(@Nullable BlockPos at, long found) {
	}

	private static final Map<Long, Top> TOPS = new HashMap<>();

	private Chimneys() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TOPS.clear());
	}

	/** A puff of smoke out of the roof over {@code stove}. */
	static void smoke(ServerLevel level, BlockPos stove) {
		BlockPos top = top(level, stove);
		if (top != null) {
			level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, false, top.getX() + 0.5, top.getY() + 0.2, top.getZ() + 0.5, 1, 0.15, 0.1, 0.15, 0.01);
		}
	}

	/** Where smoke from {@code stove} comes out under the sky, or null (no way out within {@link #UP}). */
	private static @Nullable BlockPos top(ServerLevel level, BlockPos stove) {
		long now = level.getGameTime();
		Top known = TOPS.get(stove.asLong());
		if (known != null && now - known.found() < KEEP) {
			return known.at();
		}
		if (TOPS.size() > 4096) {
			TOPS.values().removeIf(t -> now - t.found() >= KEEP);
		}
		BlockPos found = null;
		BlockPos.MutableBlockPos p = stove.mutable();
		boolean roofed = false;
		for (int dy = 1; dy <= UP; dy++) {
			p.setY(stove.getY() + dy);
			if (!level.getBlockState(p).isAir()) {
				roofed = true;
				continue;
			}
			if (level.canSeeSky(p)) {
				// (out over the roof; a stove under the open sky smokes where it stands, the same)
				found = roofed ? p.immutable() : stove.above();
				break;
			}
		}
		TOPS.put(stove.asLong(), new Top(found, now));
		return found;
	}
}
