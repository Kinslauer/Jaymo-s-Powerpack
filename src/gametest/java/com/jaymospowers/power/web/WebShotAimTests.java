package com.jaymospowers.power.web;

import com.jaymospowers.core.LockOnRegions;
import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Where a Web Shot lands ({@link WebShotAim}): feet, face, and a full one that throws. */
public final class WebShotAimTests {
	private static Vec3 up(LivingEntity body, double share) {
		return new Vec3(body.getX(), body.getY() + body.getBbHeight() * share, body.getZ());
	}

	@GameTest
	public void legsRootAndFacesBlind(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerLevel level = helper.getLevel();
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		Mob low = helper.spawn(EntityTypes.HUSK, new BlockPos(3, 1, 6)), high = helper.spawn(EntityTypes.HUSK, new BlockPos(6, 1, 6));
		var shot = level.damageSources().thrown(new WebBall(level, player, new ItemStack(WebPower.WEB_BALL_ITEM)), player);
		helper.assertTrue(WebShotAim.region(low, shot, up(low, 0.1)) == LockOnRegions.Region.LEGS, "low is the legs");
		helper.assertTrue(WebShotAim.region(high, shot, LockOnRegions.point(high, LockOnRegions.Region.HEAD, player.position())) == LockOnRegions.Region.HEAD, "the head is the head");
		helper.assertTrue(WebShotAim.region(high, shot, up(high, 0.55)) == LockOnRegions.Region.TORSO, "between them is neither");
		high.setTarget(player);
		WebShotAim.land(level, low, shot, up(low, 0.1), 0.0F, false);
		helper.assertTrue(Webbed.layers(low) == 1, "its feet are webbed down");
		WebShotAim.land(level, high, shot, LockOnRegions.point(high, LockOnRegions.Region.HEAD, player.position()), 0.0F, false);
		helper.assertTrue(WebShotAim.blinded(high) && high.getTarget() == null && Webbed.layers(high) == 0, "it can't see who it was after, and can walk");
		helper.assertTrue(!WebShotAim.blind(level, high, 40, false), "nor again so soon");
		low.discard();
		high.discard();
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	@GameTest(maxTicks = 80)
	public void aFullShotSticksThemToTheWall(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerLevel level = helper.getLevel();
		for (int x = 2; x <= 7; x++) {
			for (int y = 1; y <= 5; y++) {
				helper.setBlock(new BlockPos(x, y, 8), Blocks.STONE);
			}
		}
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		Mob foe = helper.spawn(EntityTypes.HUSK, new BlockPos(4, 1, 4));
		Vec3 way = helper.absoluteVec(new Vec3(4.5, 1.0, 8.0)).subtract(helper.absoluteVec(new Vec3(4.5, 1.0, 4.0)));
		double wall = helper.absoluteVec(new Vec3(4.5, 1.0, 8.0)).distanceTo(foe.position());
		helper.runAfterDelay(2, () -> helper.assertTrue(WebShotAim.fling(level, foe, way, player, false), "off it goes"));
		helper.runAfterDelay(24, () -> {
			double left = helper.absoluteVec(new Vec3(4.5, 1.0, 8.0)).subtract(foe.position()).horizontalDistance();
			helper.assertTrue(!WebShotAim.flying(foe) && left < 1.2 && left < wall - 1.5, "stuck to the wall: " + left + " of " + wall + " off");
			helper.assertTrue(Webbed.layers(foe) > 0, "in web");
			foe.discard();
			PowerFightTests.gone(helper, player);
			helper.succeed();
		});
	}
}
