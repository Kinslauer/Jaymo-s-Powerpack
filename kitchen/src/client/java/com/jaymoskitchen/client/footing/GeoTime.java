package com.jaymoskitchen.client.footing;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;

/**
 * Keeps a GeckoLib creature's time from going back a part of a tick: something may have asked how it looks at the tick's end (a
 * screen, a camera) before it's drawn part way through it. GeckoLib stops a clip it has just begun when that happens, so the
 * creature stood in its built pose, and all that eases from frame to frame ({@link GeoTurn}, {@link GeoFooting}) started afresh.
 * It's drawn as it last was till its time has come round.
 */
public final class GeoTime {
	private static final class Last {
		float at = Float.NaN;
	}

	private static final Map<Entity, Last> LAST = new WeakHashMap<>();

	private GeoTime() {
	}

	/** Once the state has the creature's age, before anything is worked out from it. */
	public static void extract(Entity entity, EntityRenderState state, float partialTicks) {
		Last last = LAST.get(entity);
		if (last == null) {
			LAST.put(entity, last = new Last());
		}
		state.ageInTicks = last.at = onward(state.ageInTicks, last.at, partialTicks == 1.0F);
	}

	/**
	 * {@code now}, or {@code last} if that's later by less than a tick; further back than that it has started again. A look at the
	 * tick's {@code end} within a tick of the last is a look aside, and doesn't put its time on: it would stand still till the tick was over.
	 */
	static float onward(float now, float last, boolean end) {
		return now > last - 1.0F && now < (end ? last + 1.0F : last) ? last : now;
	}
}
