package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Andy (2026-12-23): the helm goes "toward the rear of the boat ... it's where the captain will be so they need to see
 * where the boat is headed", never with its back to her heading ({@link SeaSites#helm}, {@link SeaSites#lay}).
 */
public final class ShipHelmTests {
	/** The sea's level (the first height above its top) the boats here are built to. */
	private static final int SEA = 2;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/**
	 * A boat along x, her waterline at y 1 and 2: a pointed bow at x 2 (one plank wide, then three), broad from x 4 to
	 * her stern at x 7 (five wide), and a poop deck over her last two (y 5). {@code flip}: the same boat facing the
	 * other way (her bow at x 7).
	 */
	private static void boat(final GameTestHelper helper, final boolean flip) {
		for (int x = 2; x <= 7; x++) {
			int half = x == 2 ? 0 : x == 3 ? 1 : 2;
			for (int z = 3 - half; z <= 3 + half; z++) {
				for (int y = 1; y <= 2; y++) {
					helper.setBlock(new BlockPos(flip ? 9 - x : x, y, z), Blocks.OAK_PLANKS);
				}
				if (x >= 6) {
					helper.setBlock(new BlockPos(flip ? 9 - x : x, 5, z), Blocks.OAK_PLANKS);
				}
			}
		}
	}

	/** Where {@code at} is in the test's own cells (however the test is turned); it fails if that is outside them. */
	private static BlockPos rel(final GameTestHelper helper, final BlockPos at) {
		for (final BlockPos p : BlockPos.betweenClosed(0, 0, 0, 7, 7, 7)) {
			if (helper.absolutePos(p).equals(at)) {
				return p.immutable();
			}
		}
		throw helper.assertionException("%s is outside the test", at);
	}

	private static BoundingBox box(final GameTestHelper helper) {
		final BlockPos lo = helper.absolutePos(new BlockPos(0, 0, 0)), hi = helper.absolutePos(new BlockPos(7, 7, 6));
		return BoundingBox.fromCorners(lo, hi);
	}

	@GameTest(maxTicks = 20)
	public void theHelmGoesAtHerSternFacingHerBow(final GameTestHelper helper) {
		boat(helper, false);
		final BoundingBox box = box(helper);
		final int sea = helper.absolutePos(new BlockPos(0, SEA, 0)).getY();
		final SeaSites.Lay lay = SeaSites.lay(helper.getLevel(), box, sea);
		final BlockPos helm = SeaSites.helm(helper.getLevel(), box, sea);
		check(helper, helm != null, "a helm was set (%s)", lay.why());
		final BlockPos rel = rel(helper, helm);
		final BlockState state = helper.getLevel().getBlockState(helm);
		check(helper, rel.getX() >= 5, "the helm stands at her broad stern, x 5 or more (at %s; %s)", rel, lay.why());
		check(helper, state.getValue(com.jaymoskingdoms.sailing.HelmBlock.FACING) == helper.getTestRotation().rotate(Direction.WEST),
			"the helm faces her pointed bow (faces %s; %s)", state.getValue(com.jaymoskingdoms.sailing.HelmBlock.FACING), lay.why());
		helper.succeed();
	}

	@GameTest(maxTicks = 20)
	public void aBoatTheOtherWayRoundGetsHerHelmTheOtherWayRound(final GameTestHelper helper) {
		boat(helper, true);
		final BoundingBox box = box(helper);
		final int sea = helper.absolutePos(new BlockPos(0, SEA, 0)).getY();
		final SeaSites.Lay lay = SeaSites.lay(helper.getLevel(), box, sea);
		final BlockPos helm = SeaSites.helm(helper.getLevel(), box, sea);
		check(helper, helm != null, "a helm was set (%s)", lay.why());
		final BlockPos rel = rel(helper, helm);
		final BlockState state = helper.getLevel().getBlockState(helm);
		check(helper, rel.getX() <= 4, "the helm stands at her broad stern, x 4 or less (at %s; %s)", rel, lay.why());
		check(helper, state.getValue(com.jaymoskingdoms.sailing.HelmBlock.FACING) == helper.getTestRotation().rotate(Direction.EAST),
			"the helm faces her pointed bow (faces %s; %s)", state.getValue(com.jaymoskingdoms.sailing.HelmBlock.FACING), lay.why());
		helper.succeed();
	}

	@GameTest(maxTicks = 20)
	public void anOldHelmAtHerBowMovesToHerStern(final GameTestHelper helper) {
		boat(helper, false);
		final BoundingBox box = box(helper);
		final int sea = helper.absolutePos(new BlockPos(0, SEA, 0)).getY();
		// (where the old rule could put it: near her bow, facing her stern)
		final BlockPos old = helper.absolutePos(new BlockPos(3, 3, 3));
		helper.getLevel().setBlockAndUpdate(old, com.jaymoskingdoms.sailing.Sailing.HELM.defaultBlockState()
			.setValue(com.jaymoskingdoms.sailing.HelmBlock.FACING, helper.getTestRotation().rotate(Direction.EAST)));
		final BlockPos now = SeaSites.restern(helper.getLevel(), old, box, sea);
		check(helper, now != null && !now.equals(old), "the old helm was moved (now %s)", now);
		check(helper, helper.getLevel().getBlockState(old).isAir(), "where it stood is open deck again (%s)", helper.getLevel().getBlockState(old));
		check(helper, rel(helper, now).getX() >= 5, "it stands at her stern now (at %s)", rel(helper, now));
		check(helper, SeaSites.restern(helper.getLevel(), old, box, sea) == null, "nothing is done where no helm stands");
		helper.succeed();
	}
}
