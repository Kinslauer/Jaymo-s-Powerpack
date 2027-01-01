package com.jaymoskingdoms.blossomland;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** The cranes' nest on a paddy's bank ({@link CraneNest}): a pair builds it, sits on it by turns and brings out its chicks. */
public final class MohkneeAnimalCraneTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static List<Crane> cranes(final GameTestHelper helper) {
		return helper.getLevel().getEntitiesOfClass(Crane.class, new AABB(helper.absolutePos(new BlockPos(3, 2, 3))).inflate(6.0), Crane::isAlive);
	}

	@GameTest(skyAccess = true, environment = "jaymoskingdoms-test:mohknee_animals_day", maxTicks = 1500)
	public void aPairNestsAndRaisesChicks(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Block rice = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("jaymoskitchen", "rice"));
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				final boolean wall = x == 0 || x == 7 || z == 0 || z == 7, wet = x >= 2 && x <= 4 && z >= 2 && z <= 4;
				// (solid a good way down: a floor with a gap under it is a roof, and what spawns there is taken down off it)
				for (int y = -8; y < 0; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
				}
				helper.setBlock(new BlockPos(x, 0, z), wet ? Blocks.MUD : Blocks.STONE);
				helper.setBlock(new BlockPos(x, 1, z), wall ? Blocks.STONE : wet ? rice : Blocks.PACKED_MUD);
				for (int y = 2; wall && y <= 5; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.GLASS);
				}
			}
		}
		final BlockPos bank = helper.absolutePos(new BlockPos(5, 2, 3)), off = helper.absolutePos(new BlockPos(6, 2, 6));
		check(helper, CraneNest.spot(level, bank, level.getBlockState(bank)), "the bank is a place to nest");
		check(helper, !CraneNest.spot(level, bank.west(), level.getBlockState(bank.west())), "over the water isn't");
		check(helper, !CraneNest.spot(level, off, level.getBlockState(off)), "nor ground with no water by it");
		final Crane one = (Crane)helper.spawn(BlossomAnimals.CRANE, new BlockPos(5, 2, 5)), two = (Crane)helper.spawn(BlossomAnimals.CRANE, new BlockPos(6, 2, 4));
		one.setAge(0);
		two.setAge(0);
		one.pairUp(two);
		final int[] laid = {0};
		helper.startSequence().thenWaitUntil(() -> check(helper, one.nest() != null && one.nest().equals(two.nest()), "the two have a nest"))
			.thenExecute(() -> laid[0] = level.getBlockState(one.nest()).getValue(CraneNest.EGGS))
			.thenExecute(() -> check(helper, laid[0] >= 1, "with an egg or two in it"))
			.thenWaitUntil(() -> check(helper, java.util.stream.Stream.of(one, two).anyMatch(c -> c.blockPosition().equals(one.nest())), "one of them is on it"))
			.thenExecute(() -> {
				final BlockPos nest = one.nest();
				one.brood(level);
				one.brood(level);
				check(helper, cranes(helper).size() == 2 && level.getBlockState(nest).getValue(CraneNest.HATCH) == 2, "cracked, but not out");
				one.brood(level);
				final List<Crane> chicks = cranes(helper).stream().filter(Crane::isBaby).toList();
				check(helper, chicks.size() == laid[0], "%s chicks out of %s eggs", chicks.size(), laid[0]);
				check(helper, chicks.getFirst().coat().equals("chick") && chicks.getFirst().size() < 1.0F, "small and brown");
				check(helper, level.getBlockState(nest).getValue(CraneNest.EGGS) == 0, "and the nest is empty");
			}).thenWaitUntil(() -> check(helper, one.nest() == null && two.nest() == null, "the pair are done with it"))
			.thenExecute(() -> cranes(helper).forEach(Crane::discard)).thenSucceed();
	}
}
