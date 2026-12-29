package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.core.Dismember;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** The Parthenon's copies: they get up twice, learn what hurt them most, and tell a blink from fast flying. */
public final class CopiesTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void beat(final ServerLevel level, final IronCopy copy) {
		copy.damageCooldownTime = 0;
		copy.hurtServer(level, level.damageSources().generic(), 100000.0F);
	}

	@GameTest(maxTicks = 400)
	public void aCopyGetsUpTwiceAndThenStaysDown(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final IronCopy copy = Copies.spawn(level, helper.absoluteVec(new Vec3(1.5, 2.0, 1.5)));
		check(helper, copy != null && copy.getMaxHealth() >= IronCopy.HEALTH, "it should be there, whole");
		beat(level, copy);
		check(helper, copy.isAlive() && copy.down() && Dismember.missing(copy) != 0, "beaten once, it should lie in pieces");
		final float lying = copy.getHealth();
		beat(level, copy);
		check(helper, copy.isAlive() && copy.getHealth() == lying, "nothing should hurt it while it's down");
		helper.runAfterDelay(IronCopy.DOWN + 10, () -> {
			check(helper, copy.isAlive() && !copy.down() && Dismember.missing(copy) == 0 && copy.getHealth() > copy.getMaxHealth() * 0.7F, "it should be on its feet, whole, has %s", copy.getHealth());
			beat(level, copy);
			check(helper, copy.isAlive() && copy.down(), "beaten twice, it should be down again");
			helper.runAfterDelay(IronCopy.DOWN + 10, () -> {
				check(helper, !copy.down(), "it should be up a second time");
				beat(level, copy);
				check(helper, !copy.isAlive(), "beaten a third time, it should stay down");
				copy.discard();
				helper.succeed();
			});
		});
	}

	@GameTest
	public void itLearnsWhatHurtItMost(final GameTestHelper helper) {
		check(helper, "key:ability_2".equals(IronCopy.learns(Map.of("fists", 20.0F, "key:ability_2", 90.0F, "hand:minecraft:iron_sword", 40.0F))), "it should learn the move that did most");
		check(helper, IronCopy.learns(Map.of()) == null, "hurt by nobody's move, it should learn nothing");
		check(helper, new Copies.Fight(1, 0, java.util.List.of()).most() == 1 && new Copies.Fight(1, 30, java.util.List.of()).most() == Copies.MOST, "one at first and never more than the most");
		helper.succeed();
	}

	@GameTest
	public void aBlinkIsNotFastFlying(final GameTestHelper helper) {
		check(helper, IronCopy.blinked(12.0, 0.3), "twelve blocks at once from a walk is a blink");
		check(helper, !IronCopy.blinked(9.0, 7.0), "nine blocks a tick after seven is flying fast");
		check(helper, !IronCopy.blinked(0.6, 0.0), "a step isn't one");
		helper.succeed();
	}
}
