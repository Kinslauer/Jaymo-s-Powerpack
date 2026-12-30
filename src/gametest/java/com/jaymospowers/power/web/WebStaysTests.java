package com.jaymospowers.power.web;

import com.jaymospowers.fight.PowerFightTests;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Weblines that stay ({@link WebBridges}), a shooter that loads itself ({@link WebShooters}), and catching a bomb ({@link WebCatch}). */
public final class WebStaysTests {
	@GameTest
	public void sixLinesStayAndTheOldestGoes(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		UUID slinger = UUID.randomUUID();
		for (int i = 0; i < WebBridges.MOST; i++) {
			helper.assertTrue(WebBridges.string(level, line(helper, i, 0.5), line(helper, i, 6.5), WebBridgeBlock.WEB, slinger), "line " + i);
		}
		BlockPos first = BlockPos.containing(line(helper, 0, 3.5).subtract(0.0, 0.1, 0.0)), second = BlockPos.containing(line(helper, 1, 3.5).subtract(0.0, 0.1, 0.0));
		helper.assertTrue(level.getBlockState(first).is(WebBridges.BRIDGE), "walkable all along");
		WebBridges.fray(level, first);
		helper.assertTrue(level.getBlockState(first).is(WebBridges.BRIDGE), "and it doesn't fray while its line is up");
		helper.assertTrue(level.getAttached(WebBridges.KEPT) != null && level.getAttached(WebBridges.KEPT).stream().filter(k -> k.owner().equals(slinger)).count() == WebBridges.MOST,
			"saved with the world");
		helper.assertTrue(WebBridges.string(level, line(helper, 6, 0.5), line(helper, 6, 6.5), WebBridgeBlock.WEB, slinger), "a seventh");
		helper.assertTrue(WebBridges.up(slinger) == WebBridges.MOST, "is still six");
		helper.assertTrue(level.getBlockState(first).isAir() && level.getBlockState(second).is(WebBridges.BRIDGE), "the oldest went for it");
		for (int i = 1; i <= 6; i++) {
			helper.assertTrue(WebBridges.cut(level, line(helper, i, 0.5), line(helper, i, 6.5)), "cut " + i);
		}
		helper.assertTrue(WebBridges.up(slinger) == 0 && level.getBlockState(second).isAir(), "and a cut one is gone");
		helper.succeed();
	}

	private static Vec3 line(GameTestHelper helper, int i, double along) {
		return helper.absoluteVec(new Vec3(along, 1.9 + i % 2 * 2.0, 0.5 + i));
	}

	@GameTest
	public void aDryShooterLoadsItself(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		player.setAttached(WebShooters.WORN, new WebShooters.Load(1, 0, 0, 0, 0));
		helper.assertTrue(WebShooters.fire(player, WebNet.MAIN, false) && WebShooters.worn(player).fluid(WebNet.MAIN) == 0, "the last web in it");
		helper.assertTrue(!WebShooters.fire(player, WebNet.MAIN, false), "none in the pack: a dry click");
		player.getInventory().add(new ItemStack(WebShooters.CARTRIDGE, 2));
		helper.assertTrue(WebShooters.fire(player, WebNet.MAIN, false), "one in the pack: it goes in and the web goes out");
		helper.assertTrue(WebShooters.worn(player).fluid(WebNet.MAIN) == WebShooters.CARTRIDGE_SHOTS - 1, "a fresh one, less that web");
		helper.assertTrue(player.getInventory().countItem(WebShooters.CARTRIDGE) == 1, "and one's gone from the pack");
		player.removeAttached(WebShooters.WORN);
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void caughtTntComesBackYoursAndUnburst(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerLevel level = helper.getLevel();
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		Vec3 at = player.position().add(player.getLookAngle().scale(5.0)).add(0.0, 2.0, 0.0);
		PrimedTnt tnt = new PrimedTnt(level, at.x, at.y, at.z, null);
		tnt.setFuse(6);
		level.addFreshEntity(tnt);
		helper.assertTrue(WebCatch.catches(player, tnt), "lit TNT may be caught");
		helper.assertTrue(WebCatch.hold(player, tnt), "and is");
		for (int i = 1; i < WebCatch.ROUND; i++) {
			int tick = i;
			helper.runAfterDelay(i, () -> {
				WebCatch.tick(player);
				helper.assertTrue(tnt.isAlive(), "it doesn't go off on the line: " + tick);
			});
		}
		helper.runAfterDelay(WebCatch.ROUND - 2, () -> helper.assertTrue(tnt.position().subtract(player.position()).horizontalDistance() < WebCatch.RADIUS + 0.6, "swinging round"));
		helper.runAfterDelay(WebCatch.ROUND + 1, () -> {
			WebCatch.tick(player);
			helper.assertTrue(!WebCatch.swinging(player) && !tnt.isNoGravity(), "and off it goes");
			helper.assertTrue(tnt.getDeltaMovement().dot(player.getLookAngle()) > 1.0, "the way you look: " + tnt.getDeltaMovement());
			tnt.discard();
			PowerFightTests.gone(helper, player);
			helper.succeed();
		});
	}
}
