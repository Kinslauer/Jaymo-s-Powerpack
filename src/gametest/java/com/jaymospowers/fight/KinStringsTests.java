package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.check;
import static com.jaymospowers.fight.GuardTests.done;
import static com.jaymospowers.fight.GuardTests.floor;
import static com.jaymospowers.fight.GuardTests.ready;
import static com.jaymospowers.fight.GuardTests.run;
import static com.jaymospowers.fight.GuardTests.someone;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** A Solmeri's strings ({@link KinStrings}) by how far the gold comes. That each blow lands is {@link FistTests}'. */
public final class KinStringsTests {
	private static Move kin(final int which) {
		return Style.FIST.moves[which];
	}

	@GameTest
	public void theStringGrowsWithTheGold(final GameTestHelper helper) {
		final ServerPlayer player = ready(helper, someone(helper), new Vec3(4.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY);
		try {
			check(helper, KinStrings.choose(player, 3, Strings.NONE) == null && KinStrings.choose(player, 4, Strings.NONE) == null, "nobody else's string changes");
			KinStrings.testReach = 0;
			check(helper, KinStrings.choose(player, 3, Strings.NONE) == null, "gold on the hands alone is plain fists");
			KinStrings.testReach = KinStrings.FOREARM;
			check(helper, KinStrings.choose(player, 1, Strings.NONE) == null && KinStrings.choose(player, 2, Strings.NONE) == null, "it opens as anyone's does");
			check(helper, KinStrings.choose(player, 3, Strings.NONE) == kin(Fists.LEAD_ELBOW), "then the lead elbow");
			check(helper, Fists.choose(player, 4, Strings.NONE) == Fists.punch(Fists.UPPERCUT, true), "and an uppercut, no knee");
			check(helper, KinStrings.choose(player, 1, Strings.A) == kin(Fists.BACKFIST) && KinStrings.choose(player, 2, Strings.D) == kin(Fists.REAR_ELBOW),
				"steered, a backfist or an elbow");
			check(helper, KinStrings.rush(player, 4, Strings.S) == 0, "no rush yet");
			KinStrings.testReach = KinStrings.ARM;
			check(helper, Fists.choose(player, 4, Strings.NONE) == Fists.punch(Fists.UPPERCUT, true), "the whole arm gold, still an uppercut");
			check(helper, KinStrings.rush(player, 4, Strings.S) == KinStrings.RUSH && KinStrings.rush(player, 3, Strings.S) == 0, "or, stepping back, the rush");
		} finally {
			KinStrings.testReach = -1;
		}
		done(helper, player);
		helper.succeed();
	}

	/** Clicking calmly, a blow every seven or eight ticks, still goes through the string; stopping for a while begins it anew. */
	@GameTest
	public void aCalmHandStillStrings(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = ready(helper, someone(helper), new Vec3(4.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY);
		final StringBuilder thrown = new StringBuilder();
		try {
			KinStrings.testReach = KinStrings.FOREARM;
			for (int n = 1; n <= 4; n++) {
				Swing.press(player);
				final Swing swing = Swing.of(player);
				thrown.append(swing.beat).append(' ').append(swing.move.clip()).append("; ");
				check(helper, swing.beat == n, "blow %s of the string: %s", n, thrown);
				for (int t = 0; t < 20 && Swing.busy(player); t++) {
					run(helper, 1, player);
				}
				run(helper, 4, player);
			}
			Swing.press(player);
			check(helper, Swing.of(player).beat == 1, "the string over, a new one begins: %s", Swing.of(player).beat);
			run(helper, 30, player);
			Swing.press(player);
			check(helper, Swing.of(player).beat == 1, "and after a pause: %s", Swing.of(player).beat);
		} finally {
			KinStrings.testReach = -1;
		}
		done(helper, player);
		helper.succeed();
	}

	/** The rush: five punches from one click, the hands in turn, each one hurting. */
	@GameTest
	public void theRushIsFivePunches(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = ready(helper, someone(helper), new Vec3(4.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY);
		final Zombie bag = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 3.9), EntitySpawnReason.MOB_SUMMONED);
		bag.setBaby(false);
		bag.setNoAi(true);
		bag.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		bag.setHealth(1000.0F);
		final StringBuilder hands = new StringBuilder();
		try {
			KinStrings.testReach = KinStrings.ARM;
			Swing.press(player);
			final Swing swing = Swing.of(player);
			for (int t = 0; t < 40 && swing.beat != 3; t++) {
				Swing.press(player);
				run(helper, 1, player, bag);
			}
			check(helper, swing.move == kin(Fists.LEAD_ELBOW), "the third blow is the elbow, not %s", swing.move);
			for (int t = 0; t < 20 && swing.rush == 0; t++) {
				Swing.press(player, Strings.S);
				run(helper, 1, player, bag);
			}
			check(helper, swing.rush == KinStrings.RUSH, "the fourth, stepping back, starts the rush: %s left", swing.rush);
			int left = 0, hurt = 0;
			float before = bag.getHealth();
			for (int t = 0; t < 30 && swing.state == Swing.State.ATTACK; t++) {
				if (swing.rush != left) {
					left = swing.rush;
					hands.append(swing.move.off() ? 'o' : 'm');
				}
				run(helper, 1, player, bag);
				if (bag.getHealth() < before) {
					before = bag.getHealth();
					hurt++;
				}
				bag.setPos(helper.absoluteVec(new Vec3(4.5, 1.0, 3.9)));
			}
			check(helper, hands.toString().equals("omomo"), "five, the hands in turn: %s", hands);
			check(helper, hurt >= 4, "and they hurt: %s of them", hurt);
			check(helper, swing.rush <= 1, "then it's over");
		} finally {
			KinStrings.testReach = -1;
		}
		bag.discard();
		done(helper, player);
		helper.succeed();
	}
}
