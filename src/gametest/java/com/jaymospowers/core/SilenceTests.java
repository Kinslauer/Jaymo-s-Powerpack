package com.jaymospowers.core;

import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.wind.WindPower;
import com.jaymospowers.power.xenoform.XenoformPower;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Silence: a gift stays quiet until it's cured, the Xeno-Band goes on working, and somebody with no gift has nothing to lose. */
public final class SilenceTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	@GameTest
	public void aGiftStaysQuietTillItsCured(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		try {
			Powers.set(player, WindPower.INSTANCE);
			check(helper, !Powers.silenced(player), "nobody's silenced them yet");
			check(helper, Silence.put(player) && !Silence.put(player), "they should be silenced once");
			check(helper, Powers.silenced(player) && Powers.paused(player) && player.hasEffect(Silence.SILENCED), "and it should be quiet");
			player.removeAllEffects();
			check(helper, Powers.silenced(player), "milk shouldn't help");
			Powers.set(player, XenoformPower.INSTANCE);
			check(helper, !Powers.silenced(player), "the band isn't a gift");
			Powers.set(player, WindPower.INSTANCE);
			check(helper, Silence.cure(player) && !Powers.silenced(player) && !Silence.cure(player), "cured, it should wake");
		} finally {
			Silence.cure(player);
			Powers.set(player, null);
			player.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void onlyTheGiftedHaveAnythingToLose(final GameTestHelper helper) {
		final var plain = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new Vec3(2.5, 1.0, 2.5));
		check(helper, !Silence.put(plain), "there's nothing there to silence");
		check(helper, Gifted.give(plain, "wind", Gifted.STEADY), "they should be gifted");
		check(helper, Silence.put(plain) && Silence.quiet(plain), "now there is");
		check(helper, Silence.cure(plain) && !Silence.quiet(plain), "and it can be woken");
		plain.discard();
		helper.succeed();
	}
}
