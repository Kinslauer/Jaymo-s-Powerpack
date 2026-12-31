package com.jaymospowers.power.web;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The killer out of the crypt ({@link ShellTomb}): he drinks, and a loud noise stops him. */
public final class ShellTombTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest(maxTicks = 120)
	public void heDrinksTillSomethingLoudStopsHim(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
		final Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		final Mob killer = ShellTomb.wakes(level, at, 2);
		check(helper, killer != null && WebInhabit.isHost(killer), "he should get up wearing the black");
		// (a monster may be moved as it spawns)
		killer.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		killer.setNoAi(true);
		check(helper, killer.getMaxHealth() > 100.0F && killer.getHealth() == killer.getMaxHealth(), "a good deal stronger than anybody (%s)", killer.getMaxHealth());
		killer.setHealth(50.0F);
		final Mob cow = helper.spawn(EntityTypes.VILLAGER, new BlockPos(5, 2, 5));
		cow.setNoAi(true);
		final float health = cow.getHealth();
		helper.runAfterDelay(40, () -> {
			check(helper, cow.getHealth() < health && cow.isAlive(), "he should be drinking from them (%s of %s)", cow.getHealth(), health);
			check(helper, killer.getHealth() > 50.0F, "and the better for it (%s)", killer.getHealth());
			ShellTomb.heard(level, at, 20.0);
			check(helper, ShellTomb.reeling(killer), "a loud noise should break it");
			final float then = cow.getHealth();
			helper.runAfterDelay(40, () -> {
				check(helper, cow.getHealth() >= then, "and he should drink no more for a while (%s, was %s)", cow.getHealth(), then);
				killer.discard();
				cow.discard();
				helper.succeed();
			});
		});
	}
}
