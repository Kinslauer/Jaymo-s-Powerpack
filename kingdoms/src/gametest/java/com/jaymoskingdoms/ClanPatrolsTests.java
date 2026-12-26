package com.jaymoskingdoms;

import com.jaymoskingdoms.equestrian.Breed;
import com.jaymoskingdoms.equestrian.Equestrian;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Blocks;

/** The two Blossom clans' patrols ({@link ClanPatrols}): who they're made of, what they ride, and where they hide. */
public final class ClanPatrolsTests {
	@GameTest
	public void patrolsRideTogetherOrWalk(final GameTestHelper helper) {
		final RandomSource random = RandomSource.create(6L);
		int rode = 0, walked = 0;
		for (int i = 0; i < 200; i++) {
			final List<String> men = ClanPatrols.roll(random);
			final long riders = men.stream().filter(BandKits.RIDER::equals).count();
			if (riders != 0 && riders != men.size() || men.size() < 2) {
				throw helper.assertionException("a clan patrol rides together or walks together, not %s", men);
			}
			if (riders > 0) {
				rode++;
			} else {
				walked++;
			}
		}
		if (rode == 0 || walked == 0) {
			throw helper.assertionException("some clan patrols ride and some walk, not %s and %s", rode, walked);
		}
		if (BandKits.power(BandKits.RIDER) <= BandKits.power("guard")) {
			throw helper.assertionException("a rider counts for more than a man on foot");
		}
		final var horse = Equestrian.create(helper.getLevel(), Breed.CLAN_CHARGER, helper.absolutePos(new BlockPos(1, 1, 1)), EntitySpawnReason.EVENT);
		if (horse == null) {
			throw helper.assertionException("there's no clan charger to ride");
		}
		horse.discard();
		helper.succeed();
	}

	@GameTest
	public void hidersTakeTheBushes(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
			}
		}
		final BlockPos open = new BlockPos(2, 1, 2), hidden = new BlockPos(5, 1, 5);
		helper.setBlock(hidden.east(), Blocks.OAK_LEAVES);
		helper.setBlock(hidden.north(), Blocks.OAK_LOG);
		helper.setBlock(hidden.north().above(), Blocks.OAK_LOG);
		final int bare = HidingSpots.worth(helper.getLevel(), helper.absolutePos(open));
		final int covered = HidingSpots.worth(helper.getLevel(), helper.absolutePos(hidden));
		if (covered <= bare) {
			throw helper.assertionException("a spot by leaves and a trunk hides better than open grass: %s against %s", covered, bare);
		}
		helper.setBlock(hidden.below(), Blocks.DIRT_PATH);
		if (HidingSpots.worth(helper.getLevel(), helper.absolutePos(hidden)) != 0) {
			throw helper.assertionException("nobody hides standing on the path");
		}
		helper.succeed();
	}
}
