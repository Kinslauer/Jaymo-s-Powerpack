package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.armed;
import static com.jaymospowers.fight.GuardTests.check;
import static com.jaymospowers.fight.GuardTests.done;
import static com.jaymospowers.fight.GuardTests.floor;
import static com.jaymospowers.fight.GuardTests.run;
import static com.jaymospowers.fight.GuardTests.stack;
import static com.jaymospowers.fight.HandsTests.bag;
import static com.jaymospowers.fight.HandsTests.with;

import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.combat.Grip;
import com.jaymospowers.core.within.WithinEditor;
import com.jaymospowers.core.within.WithinPractice;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** What the grip switch does for a katana and a bow, bare hands' own string from the Within rack, and how armed NPCs hold their weapons. */
public final class StanceTests {
	private static float cut(GameTestHelper helper, ServerPlayer player, boolean home) {
		Mob bag = bag(helper, 4.1);
		player.setAttached(FightMode.MODE, true);
		if (home) {
			Wield.toggle(player);
			run(helper, KatanaSheath.SLIDE + 1, player);
			check(helper, KatanaSheath.sheathed(player), "the blade is home");
		}
		Swing.press(player);
		Hold.release(player);
		Swing swing = Swing.of(player);
		check(helper, !KatanaSheath.sheathed(player), "a blow draws it");
		check(helper, home == (swing.paced > 0 && swing.paced < swing.move.duration()), "quicker out of the scabbard only: %s of %s", swing.paced, swing.move.duration());
		run(helper, 60, player, bag);
		float took = bag.getMaxHealth() - bag.getHealth();
		bag.discard();
		done(helper, player);
		return took;
	}

	@GameTest
	public void aKatanaGoesHomeAndComesOutHarder(GameTestHelper helper) {
		floor(helper);
		ItemStack blade = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(com.jaymospowers.JaymosPowers.id("tide_blade")));
		ServerPlayer player = with(helper, blade, ItemStack.EMPTY);
		Wield.toggle(player);
		check(helper, !KatanaSheath.sheathed(player) && !Wield.swapped(player), "it takes a moment to go home");
		run(helper, KatanaSheath.SLIDE, player);
		check(helper, KatanaSheath.sheathed(player), "and is there");
		check(helper, KatanaSheath.shut(player), "no guard straight after the click");
		run(helper, KatanaSheath.SHUT, player);
		check(helper, !KatanaSheath.shut(player), "then there is");
		Wield.toggle(player);
		check(helper, !KatanaSheath.sheathed(player) && Wield.swapped(player), "pressed again it's drawn, in both hands");
		Wield.toggle(player);
		check(helper, !Wield.swapped(player), "and again, in one");
		float plain = cut(helper, player, false), drawn = cut(helper, player, true);
		for (int n = 0; n < 5 && (plain > 100.0F || drawn > 100.0F); n++) {
			plain = cut(helper, player, false); // (a lucky cut took something off)
			drawn = cut(helper, player, true);
		}
		check(helper, plain > 0.0F && Math.abs(drawn / plain - KatanaSheath.HARD) < 0.06F, "%s out of the scabbard, %s drawn already", drawn, plain);
		Wield.toggle(player);
		run(helper, KatanaSheath.SLIDE + 1, player);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack(Style.SWORD));
		run(helper, 1, player);
		check(helper, !player.hasAttached(KatanaSheath.SHEATHED), "another weapon in hand, nothing's sheathed");
		done(helper, player);
		helper.succeed();
	}

	private static List<AbstractArrow> arrows(GameTestHelper helper) {
		return helper.getLevel().getEntitiesOfClass(AbstractArrow.class, new AABB(helper.absoluteVec(new Vec3(4.5, 2.0, 2.5)), helper.absoluteVec(new Vec3(4.5, 2.0, 2.5))).inflate(6.0));
	}

	/** One arrow of the stance, its button down {@code held} ticks: how fast it leaves. */
	private static double shot(GameTestHelper helper, ServerPlayer player, int held) {
		arrows(helper).forEach(AbstractArrow::discard);
		check(helper, BowStance.press(player, Strings.NONE), "the click is the bow's");
		for (int t = 0; t < 120 && arrows(helper).isEmpty(); t++) {
			if (t == held) {
				BowStance.release(player);
			}
			run(helper, 1, player);
			check(helper, t >= held || arrows(helper).isEmpty(), "no arrow goes while it's held");
		}
		List<AbstractArrow> loosed = arrows(helper);
		check(helper, loosed.size() == 1, "one arrow: %s", loosed.size());
		double speed = loosed.getFirst().getDeltaMovement().length();
		loosed.getFirst().discard();
		run(helper, 60, player);
		return speed;
	}

	@GameTest(maxTicks = 200)
	public void theBowsStanceLoosesArrows(GameTestHelper helper) {
		floor(helper);
		BowStance.test = true;
		try {
			ServerPlayer player = with(helper, new ItemStack(Items.BOW), ItemStack.EMPTY);
			player.getInventory().setItem(20, new ItemStack(Items.ARROW, 5));
			check(helper, !BowStance.press(player, Strings.NONE), "out of the stance a click isn't a shot");
			Wield.toggle(player);
			check(helper, BowStance.aimed(player), "the grip switch takes the stance up");
			run(helper, 60, player);
			arrows(helper).forEach(AbstractArrow::discard);
			int before = player.getInventory().getItem(20).getCount();
			check(helper, before == 4, "its own shot spent an arrow: %s left", before);
			double clicked = shot(helper, player, 1), held = shot(helper, player, 60);
			check(helper, Math.abs(held / clicked - BowStance.HELD) < 0.08, "held, it flies faster: %s, %s", held, clicked);
			check(helper, player.getInventory().getItem(20).getCount() == 2, "an arrow each: %s left", player.getInventory().getItem(20).getCount());
			player.getInventory().setItem(20, ItemStack.EMPTY);
			check(helper, BowStance.press(player, Strings.NONE) && !player.hasAttached(BowStance.PLAYING), "no arrows, no shot");
			Wield.toggle(player);
			check(helper, !BowStance.aimed(player), "the switch again leaves it");
			run(helper, 60, player);
			check(helper, arrows(helper).isEmpty() && !player.hasAttached(BowStance.PLAYING), "with nothing to loose, nothing's loosed");
			done(helper, player);
		} finally {
			BowStance.test = null;
		}
		helper.succeed();
	}

	private static List<Integer> row(int first, int second) {
		List<Integer> picks = new ArrayList<>();
		for (int i = 0; i < Strings.PLACES * 2; i++) {
			picks.add(-1);
		}
		picks.set(0, first);
		picks.set(1, second);
		return picks;
	}

	@GameTest
	public void bareHandsThrowTheStringTheySet(GameTestHelper helper) {
		floor(helper);
		int hook = Fists.punch(Fists.HOOK, true).index(), upper = Fists.punch(Fists.UPPERCUT, true).index();
		ServerPlayer player = with(helper, ItemStack.EMPTY, ItemStack.EMPTY);
		check(helper, WithinEditor.allowed(player, Style.FIST, row(hook, upper)), "the punches are anyone's");
		check(helper, !WithinEditor.allowed(player, Style.FIST, row(Fists.ROUNDHOUSE, upper)), "a kick has to be learnt");
		Strings.save(player, Style.FIST, row(hook, upper));
		String thrown = HandsTests.string(helper, player, 2, Strings.NONE);
		check(helper, thrown.equals(Fists.punch(Fists.HOOK, false).index() + "m " + upper + "m"), "a hook, then an uppercut with the other hand: %s", thrown);
		Strings.save(player, Style.FIST, row(Fists.ROUNDHOUSE, upper));
		int kept = Fists.choose(player, 1, Strings.NONE).index();
		check(helper, kept != Fists.ROUNDHOUSE, "one they don't know isn't thrown: %s", kept);
		Boxing.learn(player, Boxing.Style.BRANCHING);
		check(helper, WithinEditor.allowed(player, Style.FIST, row(Fists.ROUNDHOUSE, upper))
			&& Fists.choose(player, 1, Strings.NONE).index() == Fists.ROUNDHOUSE && Fists.choose(player, 2, Strings.NONE).index() == upper, "learnt, it is");
		done(helper, player);
		ServerPlayer saiyan = PowerFightTests.holder(helper, "zfighter", ItemStack.EMPTY);
		check(helper, FistArt.offers(saiyan).size() > 3, "a power's own blows are offered: %s", FistArt.offers(saiyan));
		for (int offered : FistArt.offers(saiyan)) {
			Strings.save(saiyan, Style.FIST, row(offered, -1));
			int first = Fists.choose(saiyan, 1, Strings.NONE).index();
			check(helper, first == offered || offered < Fists.PUNCHES && Fists.shape(first) == Fists.shape(offered), "%s offered, %s thrown", offered, first);
			check(helper, WithinEditor.allowed(saiyan, Style.FIST, row(offered, -1)), "%s can be saved", offered);
		}
		PowerFightTests.gone(helper, saiyan);
		helper.succeed();
	}

	/** A Solmeri's rush is held as one blow, and gives way to a blow picked for the last place. */
	@GameTest
	public void aHeldRushGathersAsOne(GameTestHelper helper) {
		floor(helper);
		KinStrings.testReach = KinStrings.ARM;
		try {
			ServerPlayer player = with(helper, ItemStack.EMPTY, ItemStack.EMPTY);
			check(helper, FistArt.offers(player).contains(Fists.BACKFIST) && FistArt.offers(player).contains(Fists.AXE_KICK), "the gold's blows are offered");
			check(helper, KinStrings.rush(player, Strings.FINISH, Strings.S) == KinStrings.RUSH, "a rush");
			Swing.press(player, Strings.S);
			Swing swing = Swing.of(player);
			for (int t = 0; t < 60 && swing.rush == 0; t++) {
				if (!swing.queued) {
					Swing.press(player, Strings.S);
				}
				run(helper, 1, player);
			}
			check(helper, swing.rush == KinStrings.RUSH, "it begins: %s", swing.rush);
			Hold.press(player);
			run(helper, 30, player);
			check(helper, swing.holding && swing.rush == KinStrings.RUSH, "it waits on the first punch: %s", swing.rush);
			Hold.release(player);
			run(helper, 1, player);
			for (int left = KinStrings.RUSH; left >= 1; left--) {
				for (int t = 0; t < 20 && swing.rush > left; t++) {
					run(helper, 1, player);
				}
				check(helper, swing.rush == left && swing.charge >= 1.0F && !swing.holding, "punch %s has it all: %s", left, swing.charge);
			}
			done(helper, player);
			List<Integer> picks = row(-1, -1);
			picks.set(Strings.place(4, Strings.NONE), Fists.punch(Fists.HOOK, true).index());
			Strings.save(player, Style.FIST, picks);
			check(helper, KinStrings.rush(player, Strings.FINISH, Strings.S) == 0, "a picked last blow is thrown in its place");
			done(helper, player);
		} finally {
			KinStrings.testReach = -1;
		}
		helper.succeed();
	}

	/** The shadow in the Within boxes with whoever set a bare-handed string, and throws it. */
	@GameTest
	public void theShadowBoxesToo(GameTestHelper helper) {
		floor(helper);
		int hook = Fists.punch(Fists.HOOK, true).index();
		ServerPlayer player = with(helper, ItemStack.EMPTY, ItemStack.EMPTY);
		Strings.save(player, Style.FIST, row(hook, hook));
		var shadow = helper.spawn(WithinPractice.SHADOW, new Vec3(4.5, 1, 4.1), EntitySpawnReason.MOB_SUMMONED);
		shadow.partner(player);
		check(helper, Fists.style(shadow) == Style.FIST && shadow.stoppingDistance() > 0.8, "it squares up: %s", shadow.stoppingDistance());
		Swing.practice(shadow, player);
		Swing swing = Swing.of(shadow);
		check(helper, swing != null && swing.style == Style.FIST && Fists.shape(swing.move.index()) == Fists.HOOK, "and throws the hook");
		int blows = 1;
		Move last = swing.move;
		for (int t = 0; t < 120 && Swing.busy(shadow); t++) {
			run(helper, 1, shadow);
			if (swing.state == Swing.State.ATTACK && swing.move != last) {
				last = swing.move;
				blows++;
			}
		}
		check(helper, blows >= 2, "a string of them: %s", blows);
		shadow.finish();
		done(helper, player);
		helper.succeed();
	}

	@GameTest
	public void theEditorsGripButton(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = with(helper, ItemStack.EMPTY, ItemStack.EMPTY);
		Wield.choose(player, true);
		check(helper, Wield.swapped(player), "chosen with nothing in hand");
		player.setItemInHand(InteractionHand.MAIN_HAND, stack(Style.SWORD));
		Wield.settle(player);
		check(helper, Wield.grip(player, Style.SWORD) == Wield.TWO && Grip.twoHanded(player), "and kept for the sword drawn after");
		Wield.choose(player, false);
		check(helper, Wield.grip(player, Style.SWORD) == Wield.OWN && !Grip.twoHanded(player), "and back");
		done(helper, player);
		helper.succeed();
	}

	// ---------------------------------------------------------------- NPCs

	private static Mob person(GameTestHelper helper, Style style, ItemStack off) {
		Mob person = armed(helper, EntityTypes.VILLAGER, new Vec3(4.5, 1, 2.5), 0, style);
		person.setItemInHand(InteractionHand.OFF_HAND, off);
		return person;
	}

	@GameTest
	public void npcsTakeTheOtherGripBySkill(GameTestHelper helper) {
		floor(helper);
		try {
			int[] two = new int[4], one = new int[4];
			for (int step = 0; step < 4; step++) {
				Fencer.testStep = step;
				for (int n = 0; n < 24; n++) {
					Mob person = person(helper, Style.SWORD, ItemStack.EMPTY);
					Fencer.grip(person);
					two[step] += Wield.grip(person, Style.SWORD) == Wield.TWO ? 1 : 0;
					person.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
					Fencer.grip(person);
					check(helper, Wield.grip(person, Style.SWORD) == Wield.OWN, "a shield keeps the sword in one hand");
					person.setItemInHand(InteractionHand.MAIN_HAND, stack(Style.GREATSWORD));
					Fencer.grip(person);
					one[step] += Wield.grip(person, Style.GREATSWORD) == Wield.ONE ? 1 : 0;
					person.discard();
				}
			}
			check(helper, two[0] == 0 && two[1] > 0 && two[1] < 24 && two[3] > 0 && two[3] < 24, "some of the trained and up use both hands: %s", java.util.Arrays.toString(two));
			check(helper, one[0] + one[1] + one[2] == 0, "only a master has a great weapon in one: %s", java.util.Arrays.toString(one));
			// (without Kingdoms nobody has the Might for it)
			check(helper, one[3] == 0 || one[3] == 24, "every master with something in the other hand: %s", one[3]);
		} finally {
			Fencer.testStep = null;
		}
		helper.succeed();
	}

	@GameTest
	public void npcsFightWithAWeaponInEachHand(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = GuardTests.watch(helper);
		ArmedHumanoids.testPeople = true;
		Fencer.test = true;
		Fencer.testLuck = false;
		try {
			for (int step = 0; step < 4; step++) {
				Fencer.testStep = step;
				Mob person = person(helper, Style.SWORD, stack(Style.SWORD));
				check(helper, Wield.pair(person), "a pair");
				Mob foe = bag(helper, 4.1);
				check(helper, ArmedHumanoids.person(person, foe, true, (a, b) -> true) && Swing.busy(person), "it strikes");
				Swing swing = Swing.of(person);
				StringBuilder hands = new StringBuilder();
				int run = 0;
				for (int t = 0; t < 200 && swing.state == Swing.State.ATTACK; t++) {
					if (swing.run != run) {
						run = swing.run;
						hands.append("mob".charAt(swing.hands == Wield.MAIN ? 0 : swing.hands == Wield.OFF ? 1 : 2));
					}
					ArmedHumanoids.person(person, foe, false, (a, b) -> true);
					run(helper, 1, person, foe);
				}
				String expected = new String[] {"m", "mo", "mob", "mobb"}[step];
				check(helper, hands.toString().equals(expected), "step %s throws %s: %s", step, expected, hands);
				check(helper, foe.getHealth() < foe.getMaxHealth(), "and lands");
				run(helper, 60, person, foe);
				ArmedHumanoids.person(person, foe, true, (a, b) -> true);
				check(helper, Swing.of(person).hands == (step == 0 ? Wield.OFF : Wield.MAIN), "the next begins with the hand whose turn it is");
				done(helper, person, foe);
				person.discard();
				foe.discard();
			}
		} finally {
			Fencer.test = null;
			Fencer.testLuck = null;
			Fencer.testStep = null;
			ArmedHumanoids.testPeople = null;
			GuardTests.unwatch(helper, viewer);
		}
		helper.succeed();
	}
}
