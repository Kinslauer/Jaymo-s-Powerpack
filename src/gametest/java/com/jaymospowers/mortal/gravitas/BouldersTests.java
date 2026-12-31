package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.core.BlockCluster;
import com.jaymospowers.fight.MonsterBlowTests;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A Solmeri's boulder ({@link Boulders}): held on both palms whatever its size, and let go of when it's thrown. */
public final class BouldersTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest(maxTicks = 60)
	public void aSmallOneLiesOnThePalms(final GameTestHelper helper) {
		lies(helper, false);
	}

	@GameTest(maxTicks = 60)
	public void aBigOneLiesOnThePalms(final GameTestHelper helper) {
		lies(helper, true);
	}

	private static void lies(final GameTestHelper helper, final boolean practised) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.DIRT);
				helper.setBlock(new BlockPos(x, 2, z), Blocks.DIRT);
			}
		}
		final ServerPlayer player = MonsterBlowTests.real(helper);
		if (practised) {
			GravitasKit.unlockAll(player);
			final GravitasKit.Kit kit = GravitasKit.of(player);
			player.setAttached(GravitasKit.KIT, new GravitasKit.Kit(100, java.util.Map.of(GravitasMove.GRAB.id(), GravitasKit.FULL), kit.slots(), false));
		} else {
			GravitasKit.start(player);
		}
		final Vec3 feet = helper.absoluteVec(new Vec3(4.5, 3.0, 4.5));
		player.snapTo(feet.x, feet.y, feet.z, 0.0F, 60.0F);
		check(helper, Boulders.tear(player, 1.0F), "a piece of the ground comes up");
		final BlockCluster chunk = helper.getLevel().getEntitiesOfClass(BlockCluster.class, new AABB(feet, feet).inflate(6.0)).stream()
			.filter(c -> c.hasAttached(BlockCluster.ALOFT) && c.getAttached(BlockCluster.ALOFT).holder() == player.getId()).findFirst().orElse(null);
		check(helper, chunk != null, "and everyone is told whose hands it's in");
		final List<BlockCluster.Piece> pieces = chunk.pieces();
		check(helper, practised ? pieces.size() > 1 : pieces.size() == 1, "%s blocks came", pieces.size());
		helper.runAfterDelay(Boulders.LIFT + 3, () -> {
			// (its underside where it's drawn, over the feet: the palms of a body with its arms up are at 1.93)
			final double under = chunk.getY() + BlockCluster.MIDDLE - BlockCluster.bounds(pieces).getYsize() * 0.5 - player.getY();
			check(helper, under > 1.85 && under < 2.0, "it lies on the palms, not %s over the feet", under);
			check(helper, chunk.position().subtract(player.position()).horizontalDistance() < 0.3, "and right over the hands");
			check(helper, Boulders.hurl(player, 1.0F), "it's thrown");
			check(helper, !chunk.hasAttached(BlockCluster.ALOFT), "and out of the hands");
			chunk.discard();
			helper.getLevel().getServer().getPlayerList().remove(player);
			helper.succeed();
		});
	}
}
