package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.DeckTests;
import com.jaymoskingdoms.sailing.Sailing;
import com.jaymoskingdoms.sailing.ShipCannonBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.conczin.mca.server.world.data.PlayerSaveData;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-12-23): "this illager boat has no helm or cannons like it should, and the illagers on it should be idling,
 * eating speaking, and manning the ship" ({@link TownsTowersShips#guns}, {@link MooredLife}, {@link ShipLife}).
 */
public final class ShipLifeTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** One of the builder's mock cannon at (3, 2, z), pointing east; {@code port}: with the gate it fires through. */
	private static void mock(final GameTestHelper helper, final int z, final boolean port) {
		final Direction east = helper.getTestRotation().rotate(Direction.EAST);
		helper.setBlock(new BlockPos(3, 2, z), Blocks.POLISHED_DEEPSLATE);
		helper.setBlock(new BlockPos(2, 2, z), Blocks.POLISHED_DEEPSLATE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, east));
		if (port) {
			helper.setBlock(new BlockPos(5, 2, z), Blocks.SPRUCE_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, east));
		}
	}

	@GameTest(maxTicks = 20)
	public void theMockCannonBecomeRealGuns(final GameTestHelper helper) {
		mock(helper, 2, true);
		mock(helper, 5, false);
		final List<Long> guns = TownsTowersShips.guns(helper.getLevel(), BoundingBox.fromCorners(helper.absolutePos(new BlockPos(1, 1, 1)),
			helper.absolutePos(new BlockPos(6, 4, 6))));
		final BlockPos gun = helper.absolutePos(new BlockPos(3, 2, 2));
		check(helper, guns.equals(List.of(gun.asLong())), "one gun, where the one with a port was (%s)", guns.stream().map(BlockPos::of).toList());
		final var state = helper.getLevel().getBlockState(gun);
		check(helper, state.is(Sailing.CANNON) && state.getValue(ShipCannonBlock.FACING) == helper.getTestRotation().rotate(Direction.EAST),
			"a ship's cannon facing out (%s)", state);
		check(helper, helper.getLevel().getBlockState(helper.absolutePos(new BlockPos(5, 2, 2))).getValue(FenceGateBlock.OPEN), "its port is open");
		check(helper, helper.getLevel().getBlockEntity(helper.absolutePos(new BlockPos(2, 2, 2))) instanceof BarrelBlockEntity barrel
			&& barrel.getItem(0).is(Items.GUNPOWDER) && barrel.getItem(1).is(Sailing.ROUND_SHOT), "powder and shot in a barrel behind it");
		helper.succeed();
	}

	@GameTest(maxTicks = 20)
	public void theLookoutCallsWhereItLies(final GameTestHelper helper) {
		// (a ship heading south: east is to port)
		check(helper, ShipLife.bearing(0.0F, new Vec3(0.0, 0.0, 10.0)).equals("ahead"), "ahead");
		check(helper, ShipLife.bearing(0.0F, new Vec3(10.0, 0.0, 0.0)).equals("port_beam"), "east of a ship heading south is on her port beam");
		check(helper, ShipLife.bearing(0.0F, new Vec3(-10.0, 0.0, 10.0)).equals("starboard_bow"), "off her starboard bow");
		check(helper, ShipLife.bearing(-90.0F, new Vec3(-10.0, 0.0, 0.0)).equals("astern"), "west of a ship heading east is astern");
		helper.succeed();
	}

	/** (in a batch of its own: pillagers would frighten the other tests' villagers) */
	// (time enough for those who get in each other's way on so small a deck to give up, wait and be sent somewhere else: ShipLife.STUCK)
	@GameTest(maxTicks = 1500, environment = "jaymoskingdoms-test:apart")
	public void illagersOnAShipAtAnchorFindThingsToDo(final GameTestHelper helper) {
		final BlockPos helm = DeckTests.ship(helper);
		// (walls round her decks that aren't hers, so nobody's over the side)
		for (int x = 0; x <= 7; x++) {
			for (int z = 1; z <= 5; z++) {
				for (int y = 1; y <= 7; y++) {
					if (x == 0 || x == 7 || z == 1 || z == 5) {
						helper.setBlock(new BlockPos(x, y, z), Blocks.GLASS);
					}
				}
			}
		}
		final BlockPos gun = helper.absolutePos(new BlockPos(5, 4, 4));
		SeaSites.record(helper.getLevel(), "test:" + helm.asLong(), new SeaSites.Rig(Optional.of(helm), List.of(gun.asLong())));
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		// (their character's made: a newcomer's held up in the sky till it is, StoryStasis, and nobody aboard does anything with no player by)
		PlayerSaveData.get(player).setEntityDataSet(true);
		final Vec3 by = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 4, 2)));
		// (kept there: a new player's taken to the world's start)
		helper.onEachTick(() -> player.setPos(by.x, by.y, by.z));
		final List<Pillager> hands = new ArrayList<>();
		for (final BlockPos at : new BlockPos[] {new BlockPos(1, 5, 2), new BlockPos(1, 5, 4), new BlockPos(4, 4, 2), new BlockPos(6, 4, 3)}) {
			hands.add(helper.spawn(EntityTypes.PILLAGER, at));
		}
		helper.succeedWhen(() -> {
			check(helper, hands.stream().anyMatch(h -> h.getAttachedOrElse(ShipLife.DOING, 0) > 0 || CampNights.asleep(h)),
				"one of them is at something, with a player at %s, helm at %s: %s", player.position(), helm, MooredLife.tell(helper.getLevel(), helm));
			hands.forEach(Pillager::discard);
		});
	}
}
