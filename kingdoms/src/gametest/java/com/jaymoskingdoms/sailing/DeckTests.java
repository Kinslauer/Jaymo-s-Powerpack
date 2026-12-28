package com.jaymoskingdoms.sailing;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-12-23): a pillager ship's crew "should be idling, eating speaking, and manning the ship". They can only do so
 * where they can walk: under her sails, up and down her stairs, and to her guns ({@link Deck}, {@link Fleet#stations}).
 */
public final class DeckTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/**
	 * A ship along x, bow at x 6: a hull three deep, her main deck at y 4, a quarterdeck at y 5 over x 1 and 2 with her helm,
	 * a stair up to it at x 3, a sail over her main deck, and a gun at x 5 firing over z 4 with its barrel behind it.
	 */
	public static BlockPos ship(final GameTestHelper helper) {
		final var turn = helper.getTestRotation();
		for (int x = 1; x <= 6; x++) {
			for (int z = 2; z <= 4; z++) {
				for (int y = 1; y <= (x <= 2 ? 4 : 3); y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.OAK_PLANKS);
				}
			}
		}
		helper.setBlock(new BlockPos(3, 4, 2), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, turn.rotate(Direction.WEST)));
		helper.setBlock(new BlockPos(5, 4, 4), Sailing.CANNON.defaultBlockState().setValue(ShipCannonBlock.FACING, turn.rotate(Direction.SOUTH)));
		helper.setBlock(new BlockPos(5, 4, 3), Blocks.BARREL);
		// (a mast at her side, and her sail across over the main deck)
		for (int y = 4; y <= 7; y++) {
			helper.setBlock(new BlockPos(3, y, 4), Blocks.OAK_FENCE);
		}
		for (int x = 4; x <= 6; x++) {
			for (int z = 2; z <= 3; z++) {
				helper.setBlock(new BlockPos(x, 7, z), Blocks.WOOL.pick(DyeColor.WHITE));
			}
		}
		final BlockPos helm = new BlockPos(2, 5, 3);
		helper.setBlock(helm, Sailing.HELM.defaultBlockState().setValue(HelmBlock.FACING, turn.rotate(Direction.EAST)));
		// (nothing outside her own cells is hers: the test's walls touch her sail)
		Ship.boundTo(helper.getLevel(), helper.absolutePos(helm), BoundingBox.fromCorners(helper.absolutePos(new BlockPos(1, 1, 2)),
			helper.absolutePos(new BlockPos(6, 7, 4))));
		return helper.absolutePos(helm);
	}

	@GameTest(maxTicks = 20)
	public void aCrewWalksUnderHerSailsUpHerStairAndToHerGun(final GameTestHelper helper) {
		final BlockPos helm = ship(helper);
		final Ship.Moored ship = Ship.moored(helper.getLevel(), helm);
		check(helper, ship != null, "she's a ship where she lies");
		final Deck deck = ship.deck();
		final Vec3 main = ship.local(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 4, 3))));
		check(helper, deck.places.values().stream().anyMatch(p -> p.distanceTo(main) < 0.1 && deck.open(p)),
			"her main deck under the sail is open deck (%s of %s)", main, deck.places.values());
		check(helper, deck.guns.size() == 1, "her gun has a place to serve it from (%s)", deck.guns);
		final Vec3 gunner = deck.guns.values().iterator().next();
		check(helper, ship.world(gunner).distanceTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(5, 4, 3)))) > 0.9,
			"which isn't the barrel behind it (%s)", gunner);
		final Vec3 quarter = ship.local(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 5, 2))));
		final List<Vec3> way = deck.path(quarter, gunner);
		check(helper, way != null && !way.isEmpty(), "there's a way from her quarterdeck to her gun");
		check(helper, way.stream().anyMatch(deck::climb), "down her stair (%s)", way);
		check(helper, deck.seats().isEmpty() || deck.seats().stream().noneMatch(s -> ship.world(s.top())
			.distanceTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(5, 5, 3)))) < 0.6), "nobody sits on the powder");
		helper.succeed();
	}

	/** A ship hanging still is as big as her hull from the moment her blocks come: she needn't move first to be stood on. */
	@GameTest(maxTicks = 20)
	public void aStillShipIsAsBigAsHerBlocks(final GameTestHelper helper) {
		final Ship ship = new Ship(Ship.TYPE, helper.getLevel());
		ship.setPos(helper.absoluteVec(new Vec3(3.5, 3.0, 3.5)));
		final List<Ship.Piece> pieces = new java.util.ArrayList<>();
		for (int x = -6; x <= 6; x++) {
			pieces.add(new Ship.Piece(net.minecraft.world.level.block.Block.getId(Blocks.OAK_PLANKS.defaultBlockState()), x, 0, 0));
		}
		ship.setAttached(Ship.PIECES, pieces);
		check(helper, ship.hull() != null && ship.getBoundingBox().getXsize() > 12.0, "her box is %s wide", ship.getBoundingBox().getXsize());
		helper.succeed();
	}
}
