package com.jaymoskingdoms;

import io.github.profetgit.countryroads.plan.Edge;
import io.github.profetgit.countryroads.plan.EdgePlan;
import io.github.profetgit.countryroads.plan.RoadNetwork;
import io.github.profetgit.countryroads.world.VillageOracle;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * King's Roads beside Country Roads (Andy, 2026-12-01: "add it to the pool of roads that can spawn so none overlap").
 * Country Roads joins villages as the world generates; a King's Road is planned later, between two realms' towns once
 * they're founded. Where Country Roads has already joined the same two towns, a second road would run beside the first.
 * So the King's Road takes Country Roads' road as its route ({@link Roads.Road#country}): it lays nothing of its own, and
 * keeps its milestones (coach rides and the rest, {@code Milestones}) and the way cabs, caravans and rulers follow it.
 * Only touched when Country Roads is loaded ({@link RoadPool#COUNTRY_ROADS}), so its classes are never loaded without it.
 */
final class CountryRoadsLink {
	/** A Country Road's end is at a town when its village starts this near the town's depot or seat (blocks). */
	static final double NEAR = 128.0;
	/** The longest wait for Country Roads to finish planning a road (it plans on its own threads). */
	static final long WAIT_SECONDS = 60;

	private CountryRoadsLink() {
	}

	/**
	 * Country Roads' road from {@code from} to {@code to} as a King's Road route (packed positions about {@code step}
	 * blocks apart, from {@code from} to {@code to}, each at the road's top block), or null when Country Roads doesn't join them.
	 * Blocks while Country Roads plans: call it off the server thread.
	 */
	static @Nullable List<Long> route(ServerLevel level, BlockPos from, BlockPos to, int step) {
		if (!RoadPool.COUNTRY_ROADS) {
			return null;
		}
		try {
			return Joined.route(level, from, to, step);
		} catch (Throwable t) {
			JaymosKingdoms.LOGGER.debug("Country Roads' road between {} and {} couldn't be read", from, to, t);
			return null;
		}
	}

	/** Holds every use of Country Roads' classes, so they load only when it's there. */
	private static final class Joined {
		static @Nullable List<Long> route(ServerLevel level, BlockPos from, BlockPos to, int step) throws Exception {
			RoadNetwork net = RoadNetwork.get(level);
			if (net == null) {
				return null;
			}
			int x0 = Math.min(from.getX(), to.getX()), z0 = Math.min(from.getZ(), to.getZ());
			int x1 = Math.max(from.getX(), to.getX()), z1 = Math.max(from.getZ(), to.getZ());
			for (Edge e : net.edgesNear(x0, z0, x1, z1, 0)) {
				boolean forward = near(e.a(), from) && near(e.b(), to);
				if (!forward && !(near(e.a(), to) && near(e.b(), from))) {
					continue;
				}
				EdgePlan plan = net.plan(e).get(WAIT_SECONDS, TimeUnit.SECONDS);
				if (plan == null || plan.x.length < 2) {
					continue;
				}
				int n = plan.x.length;
				List<Long> out = new ArrayList<>(n / Math.max(1, step) + 3);
				out.add(from.asLong());
				for (int k = 0; k < n; k += Math.max(1, step)) {
					out.add(sample(plan, forward ? k : n - 1 - k));
				}
				out.add(sample(plan, forward ? n - 1 : 0));
				out.add(to.asLong());
				return out;
			}
			return null;
		}

		private static boolean near(VillageOracle.Village v, BlockPos town) {
			double dx = v.pos().getX() - town.getX(), dz = v.pos().getZ() - town.getZ();
			return dx * dx + dz * dz <= NEAR * NEAR;
		}

		private static long sample(EdgePlan plan, int i) {
			return BlockPos.asLong(Mth.floor(plan.x[i]), Math.round(plan.y[i]), Mth.floor(plan.z[i]));
		}
	}
}
