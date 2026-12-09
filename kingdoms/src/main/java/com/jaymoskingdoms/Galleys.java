package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Fleet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

/**
 * Galleys of the warm seas (Andy's ocean pick-list: "galleys = pirates + navies in warm seas"; his answers: warm and
 * lukewarm ocean, about one in three of the small ships, oars when the wind fails). A small ship about to be put out
 * where the sea round her mooring is warm or lukewarm ocean is a {@link Fleet.Rig#GALLEY} one time in {@link #ONE_IN}:
 * a pirate cove's sloop or drakkar, a sea rover's, a realm's war trireme (flagship or consort). The big ships (galleons,
 * frigates, men-of-war) stay as they are. She rows in a calm as every ship with sweeps does ({@code Corsairs}: her oars
 * out whenever her sails give her less way than {@code ROW_BELOW}).
 */
final class Galleys {
	/** One small ship in this many, put out in a warm sea, is a galley. */
	static final int ONE_IN = 3;
	/** The sea round her is looked at out to this far (blocks), at this many points round, besides her mooring itself. */
	static final int REACH = 48, POINTS = 8;

	private Galleys() {
	}

	/**
	 * {@code rig}, or a galley in her place one time in {@link #ONE_IN} when she's a small ship (a sloop, a drakkar, a war
	 * trireme) and the sea at {@code at} is warm.
	 */
	static Fleet.Rig maybe(ServerLevel level, BlockPos at, Fleet.Rig rig, RandomSource random) {
		boolean small = rig == Fleet.Rig.SLOOP || rig == Fleet.Rig.DRAKKAR || rig == Fleet.Rig.WAR_TRIREME;
		return small && random.nextInt(ONE_IN) == 0 && warm(level, at) ? Fleet.Rig.GALLEY : rig;
	}

	/**
	 * Whether the sea at {@code at} is warm: warm or lukewarm ocean (deep or not) at her mooring or round it. A mooring
	 * often lies on a beach's or a river mouth's biome, so the open water just off it counts too. Read from the world's
	 * own biome source where the chunks aren't made, so nothing is loaded.
	 */
	static boolean warm(ServerLevel level, BlockPos at) {
		if (warm(Loaded.biome(level, at))) {
			return true;
		}
		for (int i = 0; i < POINTS; i++) {
			double a = i * Math.PI * 2.0 / POINTS;
			BlockPos p = new BlockPos(at.getX() + (int)Math.round(Math.cos(a) * REACH), level.getSeaLevel(), at.getZ() + (int)Math.round(Math.sin(a) * REACH));
			if (warm(Loaded.biome(level, p))) {
				return true;
			}
		}
		return false;
	}

	private static boolean warm(Holder<Biome> biome) {
		return biome.is(Biomes.WARM_OCEAN) || biome.is(Biomes.LUKEWARM_OCEAN) || biome.is(Biomes.DEEP_LUKEWARM_OCEAN);
	}
}
