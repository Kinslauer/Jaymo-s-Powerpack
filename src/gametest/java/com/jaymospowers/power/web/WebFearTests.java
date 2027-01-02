package com.jaymospowers.power.web;

import com.jaymospowers.fight.MonsterBlowTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A monster whose nerve has gone runs, and is after nobody meanwhile ({@link WebFear}). */
public final class WebFearTests {
	/** How long it has to get going, and the fright lasts (ticks). */
	private static final int CHARGES = 100, FRIGHT = 60;

	private static void runs(GameTestHelper helper, EntityType<? extends Mob> type, boolean goals) {
		for (int x = 0; x < 24; x++) {
			for (int z = 0; z < 24; z++) {
				helper.setBlock(x, 0, z, Blocks.STONE);
			}
		}
		ServerPlayer player = MonsterBlowTests.real(helper);
		Vec3 at = helper.absoluteVec(new Vec3(4.5, 1.0, 4.5));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(400.0);
		player.setHealth(400.0F);
		Mob mob = helper.spawn(type, new Vec3(12.5, 1.0, 12.5), EntitySpawnReason.MOB_SUMMONED);
		mob.setPersistenceRequired();
		mob.setTarget(player);
		double[] close = {0.0};
		long[] scared = {0L};
		helper.onEachTick(() -> {
			long now = helper.getTick();
			if (scared[0] == 0L) {
				if (mob.distanceTo(player) < 4.0F || now > CHARGES) {
					helper.assertTrue(mob.getTarget() == player, "it was after the player, not " + mob.getTarget());
					close[0] = mob.distanceTo(player);
					scared[0] = now;
					WebFear.scare(mob, player, helper.getLevel().getGameTime() + FRIGHT);
				}
				return;
			}
			long since = now - scared[0];
			if (goals && since > 3 && since < FRIGHT - 2) {
				helper.assertTrue(mob.getTarget() == null, "its nerve gone, it's after nobody, not " + mob.getTarget() + " at " + since);
			}
			if (since == FRIGHT - 2) {
				helper.assertTrue(mob.distanceTo(player) > close[0] + 4.0, "it ran: " + close[0] + " off, then " + mob.distanceTo(player));
				helper.getLevel().getServer().getPlayerList().remove(player);
				helper.succeed();
			}
		});
	}

	@GameTest(structure = "jaymospowers-test:wide", maxTicks = 220)
	public void aHuskRuns(GameTestHelper helper) {
		runs(helper, EntityTypes.HUSK, true);
	}

	@GameTest(structure = "jaymospowers-test:wide", maxTicks = 220)
	public void aSkeletonRuns(GameTestHelper helper) {
		runs(helper, EntityTypes.WITHER_SKELETON, true);
	}

	/** (One that thinks with a brain, not goals: it may see its foe again between two ticks, but it runs.) */
	@GameTest(structure = "jaymospowers-test:wide", maxTicks = 220)
	public void aPiglinBruteRuns(GameTestHelper helper) {
		runs(helper, EntityTypes.PIGLIN_BRUTE, false);
	}
}
