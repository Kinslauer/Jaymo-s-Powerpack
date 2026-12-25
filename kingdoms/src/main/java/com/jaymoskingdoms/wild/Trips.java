package com.jaymoskingdoms.wild;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** An animal on its way to something it wants (a hive, a bush, an egg): it goes there, and then does what it came for. */
final class Trips {
	private static final int STEP_EVERY = 10;

	private record Trip(Vec3 to, double reach, double pace, long until, Runnable then) {
	}

	private static final Map<Mob, Trip> TRIPS = new WeakHashMap<>();

	private Trips() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (TRIPS.isEmpty() || server.getTickCount() % STEP_EVERY != 0) {
				return;
			}
			for (Mob m : TRIPS.keySet().toArray(Mob[]::new)) {
				if (m != null) {
					step(m);
				}
			}
		});
	}

	static boolean on(Mob mob) {
		return TRIPS.containsKey(mob);
	}

	/** Sends {@code mob} to {@code to}; within {@code reach} of it (counted from its own side) it does {@code then}. */
	static void go(Mob mob, Vec3 to, double reach, double pace, int ticks, Runnable then) {
		TRIPS.put(mob, new Trip(to, reach + mob.getBbWidth() * 0.5, pace, mob.level().getGameTime() + ticks, then));
		Nature.go(mob, to, pace);
	}

	private static void step(Mob mob) {
		Trip t = TRIPS.get(mob);
		if (!Nature.free(mob) || mob.level().getGameTime() > t.until) {
			TRIPS.remove(mob);
			return;
		}
		if (mob.position().distanceToSqr(t.to) > t.reach * t.reach) {
			Nature.go(mob, t.to, t.pace);
			return;
		}
		TRIPS.remove(mob);
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(t.to.x, t.to.y, t.to.z);
		t.then.run();
	}

	/** The nearest block to {@code from} that {@code is} it, within {@code out} each way and {@code up} up and down. */
	static @Nullable BlockPos nearest(BlockPos from, int out, int up, Predicate<BlockPos> is) {
		BlockPos best = null;
		double dist = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(from.offset(-out, -up, -out), from.offset(out, up, out))) {
			double d = p.distSqr(from);
			if (d < dist && is.test(p)) {
				best = p.immutable();
				dist = d;
			}
		}
		return best;
	}
}
