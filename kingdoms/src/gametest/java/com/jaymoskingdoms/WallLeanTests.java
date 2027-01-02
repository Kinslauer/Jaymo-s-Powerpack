package com.jaymoskingdoms;

import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Leaning on walls ({@link WallLean}): what can be leant on, a player's four seconds, the gesture, and a townsperson's stop. */
public final class WallLeanTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static void floor(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
	}

	private static void stood(ServerPlayer player, int ticks) {
		for (int i = 0; i < ticks; i++) {
			player.setOnGround(true);
			WallLean.tick(player);
		}
	}

	/** A wall, a fence and a slab are leant on each in its way; a door and a flower aren't. */
	@GameTest
	public void whatThereIsToLeanOn(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		floor(helper);
		ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(4.5, 1.0, 4.5));
		Vec3 feet = player.position();
		check(helper, WallLean.around(level, player, feet) == null, "nothing in the open");
		helper.setBlock(4, 1, 5, Blocks.STONE_BRICKS);
		helper.setBlock(4, 2, 5, Blocks.STONE_BRICKS);
		WallLean.Spot wall = WallLean.around(level, player, feet);
		check(helper, wall != null && wall.back() == Direction.SOUTH && wall.top() == 0.0 && Math.abs(wall.gap() - 0.5) < 0.01, "a wall behind: " + wall);
		helper.setBlock(4, 2, 5, Blocks.AIR);
		helper.setBlock(4, 1, 5, Blocks.OAK_FENCE);
		WallLean.Spot rail = WallLean.around(level, player, feet);
		check(helper, rail != null && Math.abs(rail.top() - 1.0) < 0.01, "a rail a block high: " + rail);
		WallLean.Style low = WallLean.style(player.getUUID(), rail);
		check(helper, low == WallLean.Style.ELBOWS || low == WallLean.Style.SIT, "elbows or a seat on a rail: " + low);
		helper.setBlock(4, 1, 5, Blocks.STONE_SLAB);
		WallLean.Spot ledge = WallLean.around(level, player, feet);
		check(helper, ledge != null && WallLean.style(player.getUUID(), ledge) == WallLean.Style.SIT, "sat on a slab: " + ledge);
		helper.setBlock(4, 2, 5, Blocks.STONE_BRICKS);
		check(helper, WallLean.around(level, player, feet) == null, "no room to sit under a wall");
		helper.setBlock(4, 2, 5, Blocks.AIR);
		helper.setBlock(4, 1, 5, Blocks.POPPY);
		check(helper, WallLean.around(level, player, feet) == null, "not a flower");
		helper.succeed();
	}

	/** Still four seconds with a wall at the back: leaning. A step ends it. The gesture leans whichever way they face, and again is up. */
	@GameTest
	public void youLeanAndAStepEndsIt(final GameTestHelper helper) {
		floor(helper);
		helper.setBlock(4, 1, 5, Blocks.STONE_BRICKS);
		helper.setBlock(4, 2, 5, Blocks.STONE_BRICKS);
		ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(4.5, 1.0, 4.5));
		player.setYRot(Direction.NORTH.toYRot());
		stood(player, WallLean.STILL - 5);
		check(helper, !WallLean.leaning(player), "not before four seconds");
		stood(player, 20);
		WallLean.Stance stance = player.getAttached(WallLean.STANCE);
		check(helper, stance != null && stance.yaw() == Direction.NORTH.toYRot(), "leaning, faced off the wall: " + stance);
		player.setYRot(Direction.EAST.toYRot());
		stood(player, 30);
		check(helper, WallLean.leaning(player), "a look round doesn't end it");
		player.setPos(player.position().add(0.0, 0.0, -0.2));
		stood(player, 1);
		check(helper, !WallLean.leaning(player), "a step does");
		stood(player, WallLean.STILL + 20);
		check(helper, !WallLean.leaning(player), "nor by itself with the wall at their side");
		WallLean.ask(player, Direction.SOUTH);
		stood(player, 5);
		check(helper, WallLean.leaning(player), "the gesture leans there anyway");
		helper.setBlock(4, 2, 5, Blocks.AIR);
		helper.setBlock(4, 1, 5, Blocks.AIR);
		stood(player, 15);
		check(helper, !WallLean.leaning(player), "the wall gone, they're up");
		helper.succeed();
	}

	/** A townsperson walks to the wall, leans with their back to it, and a blow has them up. */
	@GameTest(maxTicks = 300)
	public void townsfolkLeanToo(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		floor(helper);
		for (int x = 2; x < 6; x++) {
			helper.setBlock(x, 1, 6, Blocks.STONE_BRICKS);
			helper.setBlock(x, 2, 6, Blocks.STONE_BRICKS);
		}
		Villager v = (Villager) helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(4, 1, 2));
		v.setAge(0);
		// (spawned on top of the test's barrier otherwise)
		v.snapTo(helper.absoluteVec(new Vec3(4.5, 1.0, 2.5)));
		boolean[] sent = {false}, leant = {false};
		helper.onEachTick(() -> {
			// (something else of a townsperson's may call them off on the way: then off again, as they would be in a street)
			if (!leant[0] && !WallLean.busy(v) && v.onGround() && Pondering.calm(v)) {
				sent[0] |= WallLean.go(level, v);
			}
			if (!leant[0] && WallLean.leaning(v)) {
				leant[0] = true;
				WallLean.Stance stance = v.getAttached(WallLean.STANCE);
				check(helper, stance.gap() < 0.45F && Pondering.pondering(v), "close up to it, and left be: " + stance + " at " + helper.relativeVec(v.position()) + " " + WallLean.told(v));
				v.hurtServer(level, level.damageSources().generic(), 1.0F);
			}
		});
		helper.succeedWhen(() -> {
			check(helper, sent[0], "found a wall: ground " + v.onGround() + " idle " + Routines.idle(v) + " hurt " + v.hurtTime + " afraid " + Frights.afraid(v.getUUID()) + Frights.scared(v.getUUID()) + " hurrying " + Emergencies.hurrying(v) + " at " + helper.relativeVec(v.position()));
			check(helper, leant[0], "leant on it, at " + v.position() + " stop " + WallLean.told(v));
			check(helper, !WallLean.leaning(v), "and up when hit");
		});
	}
}
