package com.jaymospowers.power.web;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The zapped wire whips whoever walks into it off to the nearest wall. */
public final class WebWhipTests {
	@GameTest(maxTicks = 60)
	public void offToTheNearestWall(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 7, 0, 7)) {
			helper.setBlock(pos, Blocks.STONE);
		}
		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 7, 4, 0)) {
			helper.setBlock(pos, Blocks.STONE);
		}
		Mob husk = helper.spawn(EntityTypes.VINDICATOR, new Vec3(4.0, 1.0, 3.5), EntitySpawnReason.MOB_SUMMONED);
		if (!WebHanging.whip(helper.getLevel(), husk, null)) {
			throw helper.assertionException("nothing to whip them to");
		}
		helper.succeedWhen(() -> {
			Vec3 at = helper.relativeVec(husk.position());
			if (!husk.hasAttached(WebHanging.FLAT) || at.z > 1.5 || at.y < 1.5 || husk.isInWall()) {
				throw helper.assertionException("stuck up on it, not at %s", at);
			}
			husk.discard();
		});
	}
}
