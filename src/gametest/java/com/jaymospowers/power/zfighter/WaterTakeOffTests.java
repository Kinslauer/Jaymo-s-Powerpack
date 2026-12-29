package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.WaterTakeOff;
import com.jaymospowers.fight.PowerFightTests;
import com.jaymospowers.power.wind.WindFlight;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Whoever can fly takes off from under water too, and a dive back into it still ends the flight ({@link WaterTakeOff}). */
public final class WaterTakeOffTests {
	private static final Vec3 UNDER = new Vec3(4.5, 1.0, 4.5), OVER = new Vec3(4.5, 5.5, 4.5);

	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A glass tank, three blocks deep in {@code fill}, or gone. */
	private static void tank(GameTestHelper helper, Block wall, Block fill) {
		for (int x = 3; x <= 5; x++) {
			for (int z = 3; z <= 5; z++) {
				for (int y = 1; y <= 3; y++) {
					helper.setBlock(new BlockPos(x, y, z), x == 4 && z == 4 ? fill : wall);
				}
			}
		}
	}

	/** {@code player} is at {@code at}, {@code ticks} later, and knows whether that's in the water. */
	private static void at(GameTestHelper helper, ServerPlayer player, Vec3 at, int ticks) {
		Vec3 to = helper.absoluteVec(at);
		player.setPos(to.x, to.y, to.z);
		player.setOnGround(false);
		player.tickCount += ticks;
		player.baseTick();
	}

	@GameTest
	public void kiFlightStartsUnderWaterAndADiveEndsIt(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "zfighter", ItemStack.EMPTY);
		Mastery.setLevel(player, Mastery.ALL);
		ZFighterPower.live(player).ki = 50.0F;
		tank(helper, Blocks.GLASS, Blocks.WATER);
		at(helper, player, UNDER, 1);
		check(helper, player.isInWater() && !WindFlight.canFly(player) && WindFlight.canTakeOff(player), "under water a flight doesn't last, but it may begin");
		ZFighterPower.fly(player, 1, false);
		check(helper, ZFighterPower.flightPose(player) == 1 && WindFlight.canFly(player), "he takes off under water");
		// (however long the way up is)
		for (int i = 0; i < 5; i++) {
			at(helper, player, UNDER, WaterTakeOff.DRY_TICKS);
			check(helper, WindFlight.canFly(player), "and flies on, still under it");
		}
		at(helper, player, OVER, 1);
		check(helper, !player.isInWater() && WindFlight.canFly(player), "out of it he flies");
		at(helper, player, OVER, WaterTakeOff.DRY_TICKS + 1);
		check(helper, WindFlight.canFly(player), "and goes on flying");
		at(helper, player, UNDER, 1);
		check(helper, !WindFlight.canFly(player), "a dive back in ends the flight, as ever");
		ZFighterPower.fly(player, 2, false);
		check(helper, ZFighterPower.flightPose(player) == 0, "and changing pose doesn't bring it back");
		tank(helper, Blocks.AIR, Blocks.AIR);
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	@GameTest
	public void aTakeOffLeftInTheWaterLapses(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "zfighter", ItemStack.EMPTY);
		tank(helper, Blocks.GLASS, Blocks.WATER);
		at(helper, player, UNDER, 1);
		check(helper, WaterTakeOff.ends(player), "the water ends a flight that came into it");
		WaterTakeOff.begin(player);
		check(helper, WaterTakeOff.rising(player) && !WaterTakeOff.ends(player), "not one begun in it");
		at(helper, player, UNDER, WaterTakeOff.DRY_TICKS + 1);
		check(helper, WaterTakeOff.ends(player), "one given up there is over, still in the water");
		at(helper, player, OVER, 1);
		WaterTakeOff.begin(player);
		at(helper, player, UNDER, 1);
		check(helper, WaterTakeOff.ends(player), "and a flight begun in the air isn't one from the water");
		tank(helper, Blocks.AIR, Blocks.AIR);
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
