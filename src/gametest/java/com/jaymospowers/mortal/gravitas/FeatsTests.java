package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.core.Rested;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;

/** What the leveling window says a body can do ({@link Feats}), for someone with no gold in their arms. */
public final class FeatsTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void aBodyIsMeasuredAsItIs(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.1);
		check(helper, Math.abs(Feats.onFoot(player) - 5.61) < 0.1, "a person sprints 5.6 blocks a second, not %s", Feats.onFoot(player));
		player.setSprinting(true);
		check(helper, Math.abs(Feats.onFoot(player) - 5.61) < 0.1, "sprinting already, the same: %s", Feats.onFoot(player));
		check(helper, Feats.breaker(player) == null && Feats.hardest(player, GravitasMove.GRAB) == 0.0F && Feats.inAir(player) == 0.0, "and with no gold there's no more to it");
		check(helper, Rested.share(player, "mastery") == 0.0F && Rested.share(player, "nothing_known") == -1.0F, "nothing waits for the night yet");
		player.discard();
		helper.succeed();
	}
}
