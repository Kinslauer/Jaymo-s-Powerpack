package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.DrownedCrews;
import java.util.EnumSet;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Drowned;

/** What the drowned drowned in ({@link DrownedCrews}). */
public final class DrownedCrewsTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	/** Every grown drowned is given something to wear, or marked plain, as it first stands in the world; a child never is. */
	@GameTest
	public void aDrownedIsDressedAsItArrives(final GameTestHelper helper) {
		int dressed = 0;
		for (int i = 0; i < 40; i++) {
			Drowned drowned = helper.spawn(EntityTypes.DROWNED, new BlockPos(1, 2, 1));
			drowned.setNoAi(true);
			Integer wore = drowned.getAttached(DrownedCrews.WORE);
			check(helper, drowned.isBaby() || wore != null, "a grown drowned has its look written on it");
			if (DrownedCrews.role(wore) != null) {
				dressed++;
			}
			drowned.discard();
		}
		check(helper, dressed >= 12 && dressed < 40, "most of them in a crew's clothes, not all: " + dressed + " of 40");
		helper.succeed();
	}

	/** What's written on one reads back as the same role, for every skin of every role. */
	@GameTest
	public void everyOutfitReadsBack(final GameTestHelper helper) {
		Drowned drowned = helper.spawn(EntityTypes.DROWNED, new BlockPos(1, 2, 1));
		drowned.setNoAi(true);
		Set<DrownedCrews.Role> seen = EnumSet.noneOf(DrownedCrews.Role.class);
		for (DrownedCrews.Role role : DrownedCrews.Role.values()) {
			for (int i = 0; i < DrownedCrews.COUNT; i++) {
				DrownedCrews.dress(drowned, role, i);
				check(helper, DrownedCrews.role(drowned.getAttached(DrownedCrews.WORE)) == role, role + " " + i);
			}
			seen.add(role);
		}
		check(helper, seen.size() == 5 && DrownedCrews.role(0) == null && DrownedCrews.role(null) == null, "plain is nobody's crew");
		drowned.discard();
		helper.succeed();
	}
}
