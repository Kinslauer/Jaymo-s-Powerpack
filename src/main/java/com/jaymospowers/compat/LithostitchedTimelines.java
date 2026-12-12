package com.jaymospowers.compat;

import dev.worldgen.lithostitched.impl.worldgen.attribute.PositionalTimeBasedLayer;
import java.util.List;

/**
 * Lithostitched's biome timeline layers, split out of an environment attribute's layers once per sampler instead of on
 * every read (mixin/lithostitched/TimelineLayersOnceMixin). Loaded only from that mixin's hooks, which exist only with
 * Lithostitched there.
 */
public final class LithostitchedTimelines {
	private LithostitchedTimelines() {
	}

	/**
	 * One sampler's layers, split the way Lithostitched filters them: {@code timed} its positional time-based layers,
	 * {@code untimed} all the others, both in their order. {@code source} is the list they were split from.
	 */
	public record Split(List<?> source, List<Object> timed, List<Object> untimed) {
	}

	public static Split split(List<?> layers) {
		List<Object> timed = layers.stream().filter(layer -> layer instanceof PositionalTimeBasedLayer).map(layer -> (Object) layer).toList();
		List<Object> untimed = layers.stream().filter(layer -> !(layer instanceof PositionalTimeBasedLayer)).map(layer -> (Object) layer).toList();
		return new Split(layers, timed, untimed);
	}
}
