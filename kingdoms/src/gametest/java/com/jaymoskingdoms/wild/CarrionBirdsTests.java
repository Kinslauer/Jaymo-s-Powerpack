package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.world.animals.Crow;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Carrion birds flying in to the dead ({@link HuntWays}): a dead bird calls no more of them, and the land holds only so many. */
public final class CarrionBirdsTests {
	private static Mob killed(final GameTestHelper helper, final EntityType<? extends Mob> type, final BlockPos at) {
		final Mob mob = helper.spawn(type, at);
		// (nobody spawns on a roof, which this floor is: it is put back)
		mob.snapTo(helper.absoluteVec(Vec3.atBottomCenterOf(at)));
		mob.kill(helper.getLevel());
		return mob;
	}

	private static Entity body(final GameTestHelper helper, final Entity of) {
		final List<Entity> found = helper.getLevel().getEntities((Entity) null, of.getBoundingBox().inflate(1.5),
			e -> e.getClass().getSimpleName().equals("CorpseEntity"));
		if (found.isEmpty()) {
			throw helper.assertionException("the %s left no body", of.getType());
		}
		return found.getFirst();
	}

	@GameTest(maxTicks = 200)
	public void aDeadCrowIsNoCarrion(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final Mob crow = killed(helper, Crow.TYPE, new BlockPos(1, 1, 1)), pig = killed(helper, EntityTypes.PIG, new BlockPos(6, 1, 6));
		helper.startSequence().thenWaitUntil(() -> {
			body(helper, crow);
			body(helper, pig);
		}).thenExecute(() -> {
			helper.assertTrue(HuntWays.birdsBody(body(helper, crow)), "a dead crow would call in more crows");
			helper.assertFalse(HuntWays.birdsBody(body(helper, pig)), "a dead pig would call in none");
		}).thenSucceed();
	}

	@GameTest
	public void theLandHoldsOnlySoMany(final GameTestHelper helper) {
		helper.assertTrue(HuntWays.coming(2, 0, 0) == 2, "a lone body should have its two birds");
		helper.assertTrue(HuntWays.coming(2, 1, 1) == 1, "one is there already: one should come");
		helper.assertTrue(HuntWays.coming(30, 0, 0) == HuntWays.ARRIVALS_MOST, "a battlefield brings a flock, no more");
		helper.assertTrue(HuntWays.coming(2, 0, HuntWays.LAND_MOST) == 0, "land full of birds should get no more");
		helper.assertTrue(HuntWays.coming(1, 5, 5) == 0 && HuntWays.coming(1, 0, HuntWays.LAND_MOST + 40) == 0, "never fewer than none");
		helper.succeed();
	}
}
