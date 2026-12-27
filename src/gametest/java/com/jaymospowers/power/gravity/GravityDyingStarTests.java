package com.jaymospowers.power.gravity;

import com.jaymospowers.core.GodTier;
import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** The Dying Star ({@link GravityDyingStar}): how hard it bursts, how it pulls, and whose it is. */
public final class GravityDyingStarTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void itBurstsTwiceAsHardAsTheMeteor(GameTestHelper helper) {
		float middle = GravityDyingStar.damage(0.0), half = GravityDyingStar.damage(GravityDyingStar.RADIUS / 2.0);
		check(helper, middle >= 2.0F * GravityMeteor.DAMAGE_MAX && middle <= 2.1F * GravityMeteor.DAMAGE_MAX, "twice the Meteor's worst at the middle: %s", middle);
		check(helper, half < middle / 3.0F && half > 0.0F, "far less half way out: %s", half);
		check(helper, GravityDyingStar.damage(GravityDyingStar.RADIUS) == 0.0F && GravityDyingStar.damage(GravityDyingStar.RADIUS * 2.0) == 0.0F, "nothing at the edge or past it");
		helper.succeed();
	}

	@GameTest
	public void whatItPullsComesInAndStays(GameTestHelper helper) {
		Vec3 at = new Vec3(30.0, -6.0, 12.0), speed = Vec3.ZERO;
		for (int t = 0; t < GravityDyingStar.BURST; t += 2) {
			speed = GravityDyingStar.pulled(speed, at.reverse(), t / (double)GravityDyingStar.BURST);
			at = at.add(speed.scale(2.0));
		}
		check(helper, at.length() < 4.0, "it ends in the middle: %s", at);
		check(helper, GravityDyingStar.pulled(new Vec3(3.0, 0.0, 0.0), Vec3.ZERO, 1.0).length() < 1.0E-6, "and there it is held");
		helper.succeed();
	}

	@GameTest
	public void aTapIsStillWhatItWas(GameTestHelper helper) {
		ServerPlayer player = PowerFightTests.holder(helper, "gravity", ItemStack.EMPTY);
		player.setGameMode(GameType.SURVIVAL);
		check(helper, !GodTier.earned(player, GravityDyingStar.MOVE), "not for plain Gravity");
		player.setShiftKeyDown(true);
		check(helper, !GravityDyingStar.key(player, true) && !GravityDyingStar.key(player, false), "so their Sneak + C goes on to what it was");
		player.setGameMode(GameType.CREATIVE);
		check(helper, GravityDyingStar.key(player, true) && GravityDyingStar.key(player, false), "one who has it answers the key");
		check(helper, !GravityDyingStar.busy(player), "and a tap doesn't bring it out");
		player.setShiftKeyDown(false);
		GravityDyingStar.lost(player);
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
