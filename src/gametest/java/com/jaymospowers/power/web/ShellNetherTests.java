package com.jaymospowers.power.web;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;

/** What the Master of the Abyss does with his jar ({@link ShellNether}). */
public final class ShellNetherTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest(maxTicks = 100)
	public void hisJarDoesntWasteThemAndNoneOfItGetsAway(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Mob guard = helper.spawnWithNoFreeWill(EntityTypes.WITHER_SKELETON, new BlockPos(3, 2, 3));
		final float before = guard.getMaxHealth();
		ShellNether.pours(level, guard);
		check(helper, WebInhabit.isHost(guard) && guard.getMaxHealth() > before, "he should wear it, and be the stronger for it (%s, was %s)", guard.getMaxHealth(), before);
		helper.runAfterDelay(60, () -> {
			check(helper, guard.isAlive() && guard.getHealth() >= guard.getMaxHealth(), "it shouldn't waste him (%s of %s)", guard.getHealth(), guard.getMaxHealth());
			guard.kill(level);
			check(helper, level.getEntitiesOfClass(WebSymbioteBlob.class, guard.getBoundingBox().inflate(3.0)).isEmpty(), "and none of it should crawl out of him");
			helper.succeed();
		});
	}
}
