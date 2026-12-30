package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.power.zfighter.farshore.land.LandPiece;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** What a swell through Longbone's hide finds under it ({@link ShoreSwell}), on a patch of hide laid for it with a rib stood in it. */
public final class ShoreSwellTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void onlyHideGives(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos feet = helper.absolutePos(new BlockPos(4, 290, 4));
		final int r = 8;
		check(helper, ShoreSwell.beat(level, feet) == null, "there's nothing to run through in the air");
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				for (int y = 1; y <= 2; y++) {
					// (a step up of one, half way)
					level.setBlock(feet.offset(x, -y + (z > 3 ? 1 : 0), z), ShoreLand.Of.BROWN, 2);
				}
			}
		}
		final BlockPos rib = feet.offset(-5, 0, -5);
		level.setBlock(rib, Blocks.BONE_BLOCK.defaultBlockState(), 2);
		final LandPiece swell = ShoreSwell.beat(level, feet);
		check(helper, swell != null, "and hide should have one");
		final LandPiece.Ground ground = swell.getAttached(LandPiece.GROUND);
		final int wide = swell.shape().wide, across = swell.shape().across;
		check(helper, swell.shouldRenderAtSqrDistance(75.0 * 75.0), "it should be seen from either end of its ground");
		int gave = 0;
		for (int x = 0; x < wide; x++) {
			for (int z = 0; z < across; z++) {
				final net.minecraft.world.phys.Vec3 at = swell.pose(level.getGameTime()).world(x + 0.5 - wide * 0.5, 0.0, z + 0.5 - across * 0.5);
				final BlockPos column = BlockPos.containing(at.x, feet.getY(), at.z);
				final int give = ground.gives()[x * across + z], dx = column.getX() - feet.getX(), dz = column.getZ() - feet.getZ();
				if (give > 0) {
					gave++;
					check(helper, Math.abs(dx) <= r && Math.abs(dz) <= r, "%s, %s isn't hide, and gives %s", dx, dz, give);
					check(helper, ground.tops()[x * across + z] == (dz > 3 ? 1 : 0), "%s, %s is told as %s high", dx, dz, ground.tops()[x * across + z]);
				}
				check(helper, !column.equals(rib) || give == 0, "a rib gives nothing, not %s", give);
			}
		}
		check(helper, gave > 60, "the hide should give, but only %s columns do", gave);
		check(helper, ground.gives()[50 * across + across / 2] > 90, "under the feet it should all but all give, not %s", ground.gives()[50 * across + across / 2]);
		swell.discard();
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				for (int y = -1; y <= 2; y++) {
					level.setBlock(feet.offset(x, -y, z), Blocks.AIR.defaultBlockState(), 2);
				}
			}
		}
		helper.succeed();
	}
}
