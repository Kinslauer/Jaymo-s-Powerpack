package com.jaymoskingdoms.client.dragons;

import com.jaymoskingdoms.dragons.WindDragon;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;

/**
 * Eases how a dragon's body is drawn to turn. The server turns it every tick but tells of it every other one, so it went
 * round in steps, a tick turning and a tick still: it's drawn half way between where it's turned to and where it was a tick
 * before, which goes round evenly. Its head looks where it did. Drawing only: the dragon itself is turned as it was.
 */
final class TurnEase {
	private static final class Kept {
		int tick = Integer.MIN_VALUE;
		/** How it was turned at the start and the end of the tick last drawn, and at the start of the one before (degrees). */
		float from, to, before;
	}

	/** Turned further than this in a tick (degrees) it's been set round, and didn't turn. */
	private static final float SET = 60.0F;

	private static final Map<WindDragon, Kept> KEPT = new WeakHashMap<>();

	private TurnEase() {
	}

	/** Before anything else goes by how it's turned. Nothing for one that's ridden (it turns with its rider's look), dying or too far off to see it. */
	static void extract(WindDragon dragon, LivingEntityRenderState state, float partialTick) {
		if (dragon.isVehicle() || state.deathTime > 0.0F || state.distanceToCameraSq > DragonFeet.FAR * DragonFeet.FAR) {
			KEPT.remove(dragon);
			return;
		}
		Kept mine = KEPT.computeIfAbsent(dragon, d -> new Kept());
		int gone = dragon.tickCount - mine.tick;
		if (gone != 0) {
			// (two ticks on, the one between began where the last one drawn ended)
			mine.before = gone == 1 ? mine.from : gone == 2 ? mine.to : dragon.yBodyRotO;
			mine.tick = dragon.tickCount;
		}
		mine.from = dragon.yBodyRotO;
		mine.to = dragon.yBodyRot;
		float was = Mth.wrapDegrees(Mth.rotLerp(partialTick, mine.before, mine.from) - state.bodyRot);
		if (Math.abs(was) < SET) {
			state.bodyRot += was * 0.5F;
			state.yRot = Mth.wrapDegrees(state.yRot - was * 0.5F);
		}
	}
}
