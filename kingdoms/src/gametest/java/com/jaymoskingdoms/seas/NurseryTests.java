package com.jaymoskingdoms.seas;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** Water that's fished down comes back slowly from the fish left in it, and fry hatch small and keep in their plants ({@link Nursery}). */
public final class NurseryTests {
	@GameTest
	public void fishedWaterComesBackSlowly(final GameTestHelper helper) {
		final float few = Nursery.later(0.1F, 5L, Nursery.GROWTH), half = Nursery.later(0.5F, 5L, Nursery.GROWTH);
		if (!(few > 0.1F && half > 0.5F && half - 0.5F > few - 0.1F)) {
			throw helper.assertionException("half full water should come back quicker than nearly empty: %s, %s", few, half);
		}
		if (Nursery.later(0.1F, 200L, Nursery.GROWTH) < 1.0F || Nursery.later(1.0F, 1L, Nursery.GROWTH) != 1.0F) {
			throw helper.assertionException("water left alone should fill up again, and full water stay full");
		}
		// far from every other test's water, so nothing else counts here
		final ServerLevel level = helper.getLevel();
		final BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(100000, 0, 100000);
		Nursery.taken(level, far, 9);
		final float after = Nursery.stock(level, far);
		if (Math.abs(after - 0.75F) > 0.01F) {
			throw helper.assertionException("nine fish taken should leave it three quarters full, not %s", after);
		}
		Nursery.taken(level, far, -9);
		if (Nursery.stock(level, far) < 1.0F) {
			throw helper.assertionException("nine put back should fill it again");
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void fryHatchSmallAndKeepInTheirPlants(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
				for (int y = 1; y <= 3; y++) {
					helper.setBlock(new BlockPos(x, y, z), x == 0 || z == 0 || x == 7 || z == 7 ? Blocks.STONE : Blocks.WATER);
				}
			}
		}
		final BlockPos home = new BlockPos(4, 1, 4);
		helper.setBlock(home, Blocks.SEAGRASS);
		final AbstractFish parent = helper.spawn(EntityTypes.COD, new BlockPos(2, 2, 2));
		final ServerLevel level = helper.getLevel();
		if (!Nursery.plant(level.getBlockState(helper.absolutePos(home)))) {
			throw helper.assertionException("seagrass should do for fry");
		}
		if (Nursery.brood(level, parent, helper.absolutePos(home), 4) != 4) {
			throw helper.assertionException("four fry should have hatched");
		}
		helper.runAfterDelay(150, () -> {
			final List<AbstractFish> fry = level.getEntitiesOfClass(AbstractFish.class, new AABB(helper.absolutePos(home)).inflate(4.0), f -> f.hasAttached(Nursery.FRY));
			if (fry.size() != 4) {
				throw helper.assertionException("four fry should be by their plants, not %s", fry.size());
			}
			for (final AbstractFish f : fry) {
				if (f.getBbWidth() >= parent.getBbWidth() * 0.6F) {
					throw helper.assertionException("a fry should be small beside its parent: %s, %s", f.getBbWidth(), parent.getBbWidth());
				}
			}
			helper.succeed();
		});
	}
}
