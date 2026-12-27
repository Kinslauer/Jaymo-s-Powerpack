package com.jaymospowers.power.smoke;

import com.jaymospowers.core.GodTier;
import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Cinderwing ({@link SmokeCinderwing}): that the bird gets where it was sent, how hard it all is, and whose it is. */
public final class SmokeCinderwingTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theBirdFliesToItsPlace(GameTestHelper helper) {
		Vec3 from = new Vec3(0.0, 70.0, 0.0), to = new Vec3(80.0, 64.0, 30.0);
		SmokeCinderwing.Bird bird = new SmokeCinderwing.Bird(0L, from, to, 1);
		check(helper, bird.where(0.0F).distanceTo(from) < 1.0E-3 && bird.where(bird.lands()).distanceTo(to) < 1.0E-3, "from the bow to its place");
		for (int t = SmokeCinderwing.DRAW; t < bird.lands(); t++) {
			double step = bird.where(t + 1).distanceTo(bird.where(t));
			check(helper, step > 0.5 && step < SmokeCinderwing.SPEED * 2.0, "never in a jump: %s", step);
		}
		check(helper, bird.lands() < bird.struck() && bird.struck() < bird.over() && bird.over() < 200, "one after the other, and soon: %s", bird.over());
		helper.succeed();
	}

	@GameTest
	public void itIsTwiceTheMeteorInTheMiddle(GameTestHelper helper) {
		float all = SmokeCinderwing.BIRD_DAMAGE + SmokeCinderwing.damage(0.0) + (SmokeCinderwing.PILLAR - 1) / SmokeCinderwing.PILLAR_EVERY * SmokeCinderwing.PILLAR_DAMAGE;
		check(helper, all >= 100.0F && all <= 130.0F, "about twice the Meteor in all: %s", all);
		check(helper, SmokeCinderwing.damage(SmokeCinderwing.RADIUS) == 0.0F, "nothing at the edge");
		helper.succeed();
	}

	@GameTest
	public void itIsTheEmberborns(GameTestHelper helper) {
		ServerPlayer player = PowerFightTests.holder(helper, "smoke", ItemStack.EMPTY);
		player.setGameMode(GameType.SURVIVAL);
		boolean[] tapped = new boolean[1];
		check(helper, !GodTier.earned(player, SmokeCinderwing.MOVE), "not for any Smoke");
		player.setShiftKeyDown(true);
		check(helper, !SmokeCinderwing.key(player, true, () -> tapped[0] = true), "so their Sneak + C is as it was");
		player.setGameMode(GameType.CREATIVE);
		check(helper, SmokeCinderwing.key(player, true, () -> tapped[0] = true) && SmokeCinderwing.key(player, false, () -> tapped[0] = true), "one who has it answers the key");
		check(helper, tapped[0] && !SmokeCinderwing.busy(player), "and a tap is what it was");
		player.setShiftKeyDown(false);
		SmokeCinderwing.lost(player);
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
