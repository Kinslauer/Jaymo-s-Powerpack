package com.jaymospowers.power.gravity;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;

/** The juggle's finisher ({@link GravityJuggle}): it's there once a held creature has been struck, and harder for every blow. */
public final class GravityJuggleTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest(maxTicks = 160)
	public void theSlamCountsTheBlows(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final LivingEntity held = helper.spawnWithNoFreeWill(EntityTypes.COW, 2, 2, 2), other = helper.spawnWithNoFreeWill(EntityTypes.COW, 5, 2, 5);
		check(helper, !GravityJuggle.struck(player, held), "nothing struck yet: that's the gut punch");
		GravityJuggle.landed(player, held);
		check(helper, GravityJuggle.struck(player, held) && !GravityJuggle.struck(player, other), "one blow, and the slam is there for that one only");
		check(helper, GravityJuggle.damage(player) == 7.5F, "one blow should make it 7.5, not %s", GravityJuggle.damage(player));
		GravityJuggle.landed(player, held);
		check(helper, GravityJuggle.damage(player) == 9.0F, "two should make it 9, not %s", GravityJuggle.damage(player));
		for (int i = 0; i < 20; i++) {
			GravityJuggle.landed(player, held);
		}
		check(helper, GravityJuggle.damage(player) == GravityJuggle.MOST, "and never past the most, not %s", GravityJuggle.damage(player));
		GravityJuggle.landed(player, other);
		check(helper, GravityJuggle.damage(player) == 7.5F, "another creature starts again");
		helper.runAfterDelay(GravityJuggle.LAPSE + 2, () -> {
			check(helper, !GravityJuggle.struck(player, other), "left too long, it's gone");
			GravityJuggle.landed(player, other);
			check(helper, GravityJuggle.damage(player) == 7.5F, "and the count starts again");
			GravityJuggle.spent(player);
			check(helper, !GravityJuggle.struck(player, other), "used, it's gone");
			player.discard();
			helper.succeed();
		});
	}
}
