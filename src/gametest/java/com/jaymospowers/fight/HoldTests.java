package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.check;
import static com.jaymospowers.fight.GuardTests.done;
import static com.jaymospowers.fight.GuardTests.floor;
import static com.jaymospowers.fight.GuardTests.run;
import static com.jaymospowers.fight.GuardTests.stack;
import static com.jaymospowers.fight.HandsTests.bag;
import static com.jaymospowers.fight.HandsTests.with;

import com.jaymospowers.power.zfighter.ZFighterLineage;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Held blows ({@link Hold}): any stroke waits for the button, gathers, and goes; a click is as quick as ever. */
public final class HoldTests {
	/** {@code player} clicks and throws {@code move}, keeping the button down {@code held} ticks; what it does to a body {@code far} off. */
	private static float blow(GameTestHelper helper, ServerPlayer player, Move move, double far, int held) {
		Mob bag = bag(helper, 2.5 + far);
		player.setAttached(FightMode.MODE, true);
		Swing.press(player);
		Swing swing = Swing.of(player);
		swing.begin(move);
		Hold.press(player);
		run(helper, held, player, bag);
		check(helper, held < Hold.FULL || swing.holding && bag.getHealth() == bag.getMaxHealth() && swing.elapsed() < move.liveFrom(),
			"%s waits, short of the blow: %s of %s", move.clip(), swing.elapsed(), move.liveFrom());
		Hold.release(player);
		run(helper, move.duration() * 2, player, bag);
		float took = bag.getMaxHealth() - bag.getHealth();
		bag.discard();
		done(helper, player);
		return took;
	}

	/** Every stroke of every weapon, and of bare hands, waits drawn back and still lands when it's let go. */
	@GameTest
	public void everyStrokeWaitsAndLands(GameTestHelper helper) {
		floor(helper);
		int strokes = 0;
		for (Style style : Style.values()) {
			ServerPlayer player = with(helper, style == Style.FIST ? ItemStack.EMPTY : stack(style), ItemStack.EMPTY);
			for (int i = 0; i < style.moves.length + 3; i++) {
				Move move = style.move(i);
				double far = style == Style.FIST || style == Style.DAGGER ? 1.3 : 1.7;
				float clicked = blow(helper, player, move, far, 1);
				for (int n = 0; n < 5 && clicked > 100.0F; n++) {
					clicked = blow(helper, player, move, far, 1); // (a lucky cut took something off)
				}
				float held = blow(helper, player, move, far, Hold.TAP + Hold.FULL);
				check(helper, clicked <= 0.0F || held > clicked, "%s's %s held: %s, clicked: %s", style, move.clip(), held, clicked);
				strokes += clicked > 0.0F ? 1 : 0;
			}
			check(helper, Hold.point(style.plunge) < style.plunge.liveFrom(), "the plunge too");
		}
		check(helper, strokes >= 45, "all but the odd high kick land on a body stood there: %s", strokes);
		helper.succeed();
	}

	@GameTest
	public void aFullOneIsHarderAndRed(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = with(helper, stack(Style.SWORD), ItemStack.EMPTY);
		Move cut = Style.SWORD.moves[0];
		float clicked = blow(helper, player, cut, 1.6, 1), half = blow(helper, player, cut, 1.6, 5 + 12), full = blow(helper, player, cut, 1.6, 40);
		check(helper, Math.abs(full / clicked - Hold.WEAPON) < 0.05F && half > clicked && half < full, "a sword: %s, %s, %s", clicked, half, full);
		ServerPlayer boxer = with(helper, ItemStack.EMPTY, ItemStack.EMPTY);
		Move punch = Style.FIST.moves[1];
		float jab = blow(helper, boxer, punch, 1.4, 1), wound = blow(helper, boxer, punch, 1.4, 40);
		check(helper, Math.abs(wound / jab - Hold.FIST) < 0.08F, "a fist: %s, %s", jab, wound);

		player.setAttached(FightMode.MODE, true);
		Swing.press(player);
		Hold.press(player);
		run(helper, 40, player);
		Swing swing = Swing.of(player);
		check(helper, !Unparryable.heavy(swing), "nothing to it yet while it waits");
		Hold.release(player);
		run(helper, 1, player);
		check(helper, Unparryable.heavy(swing) && swing.state == Swing.State.ATTACK, "let go, it's a red blow");
		done(helper, player, boxer);
		helper.succeed();
	}

	/** A click, however the finger dawdles on it, costs a punch no time and gains it nothing. */
	@GameTest
	public void aClickIsAsQuickAsEver(GameTestHelper helper) {
		floor(helper);
		int[] ends = new int[2], blows = new int[2];
		for (int n = 0; n < 2; n++) {
			ServerPlayer player = with(helper, ItemStack.EMPTY, ItemStack.EMPTY);
			Mob bag = bag(helper, 3.9);
			Swing.press(player);
			Swing swing = Swing.of(player);
			if (n == 1) {
				Hold.press(player);
			}
			// (the whole string, each punch clicked as it starts, the button down two ticks: a tenth of a second)
			float left = bag.getHealth();
			for (int t = 1, down = 0; t < 60 && swing.state == Swing.State.ATTACK; t++) {
				if (++down == 3) {
					Hold.release(player);
				}
				if (!swing.queued && swing.beat < 4 && (n == 0 || down > 2)) {
					Swing.press(player);
					down = 0;
					if (n == 1) {
						Hold.press(player);
					}
				}
				run(helper, 1, player, bag);
				blows[n] += bag.getHealth() < left ? 1 : 0;
				left = bag.getHealth();
				ends[n] = t;
			}
			bag.discard();
			done(helper, player);
		}
		check(helper, ends[1] <= ends[0] + 1 && blows[0] == 4 && blows[1] == 4, "%s ticks and %s; %s blows and %s", ends[0], ends[1], blows[0], blows[1]);
		helper.succeed();
	}

	@GameTest
	public void aDodgeDropsIt(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = with(helper, stack(Style.GREATSWORD), ItemStack.EMPTY);
		Swing.press(player);
		Hold.press(player);
		run(helper, 60, player);
		check(helper, Swing.of(player).holding && Swing.yields(player), "held as long as you like, and it yields");
		check(helper, Dodge.start(player, 0.0F, -1.0F, false) && !Swing.busy(player), "the dodge drops it");
		done(helper, player);
		helper.succeed();
	}

	/** Off the ground it waits a second at most; a plunge hangs while it does, and lands harder. */
	@GameTest
	public void inTheAirItWaitsAWhile(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = with(helper, stack(Style.SWORD), ItemStack.EMPTY);
		player.setOnGround(false);
		Swing.press(player);
		Swing swing = Swing.of(player);
		swing.begin(Style.SWORD.aerial);
		Hold.press(player);
		int waited = 0;
		for (int t = 0; t < 60 && !(swing.waited && !swing.holding); t++) {
			run(helper, 1, player);
			waited += swing.holding ? 1 : 0;
		}
		check(helper, waited == Hold.AIR && swing.charge == 1.0F && swing.state == Swing.State.ATTACK, "it goes by itself after %s", waited);
		done(helper, player);

		player.setAttached(FightMode.MODE, true);
		player.setOnGround(false);
		Swing.press(player);
		swing = Swing.of(player);
		swing.begin(Style.SWORD.plunge);
		Hold.press(player);
		run(helper, 12, player);
		check(helper, swing.holding && AirFight.gravityScale(player) == 0.0 && !AirFight.landed(player), "the plunge hangs, held");
		done(helper, player);
		helper.succeed();
	}

	/** Out of a dash any weapon's blow is carried in a little, a power's or not; held, it goes in as it's let go. */
	@GameTest
	public void anyDashCarriesABlow(GameTestHelper helper) {
		floor(helper);
		for (ItemStack weapon : new ItemStack[] {stack(Style.AXE), ItemStack.EMPTY}) {
			ServerPlayer player = with(helper, weapon, ItemStack.EMPTY);
			PowerFightTests.dash(helper, player, 0.0F);
			Swing.press(player);
			Swing swing = Swing.of(player);
			check(helper, swing.lunge != null, "carried");
			Hold.press(player);
			run(helper, 30, player);
			player.setDeltaMovement(Vec3.ZERO);
			run(helper, 2, player);
			check(helper, swing.holding && !DashBlow.carried(player) && player.getDeltaMovement().horizontalDistance() < 0.01, "it waits where it is");
			Hold.release(player);
			double went = 0.0;
			for (int t = 0; t < 8; t++) {
				run(helper, 1, player);
				went += DashBlow.carried(player) ? player.getDeltaMovement().horizontalDistance() : 0.0;
			}
			check(helper, went > 1.5 && went <= DashBlow.PLAIN + 0.01, "and lunges as it's let go: %s", went);
			done(helper, player);
		}
		helper.succeed();
	}

	/** The Z Fighter's held blow spends ki on it; a Verdant's reaches a foe well out of an arm's way. */
	@GameTest
	public void theZFightersIsKiAndAVerdantsStretches(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "zfighter", ItemStack.EMPTY);
		com.jaymospowers.core.Powers.of(player).flourish(player, 50);
		Swing.press(player);
		Hold.press(player);
		run(helper, 30, player);
		Swing swing = Swing.of(player);
		float before = swing.bonus;
		Hold.release(player);
		run(helper, 1, player);
		check(helper, Math.abs(swing.bonus / before - 1.3F) < 0.01F, "charged with ki: %s to %s", before, swing.bonus);
		done(helper, player);

		player.setAttached(ZFighterLineage.LINEAGE, ZFighterLineage.VERDANT);
		player.setAttached(FightMode.MODE, true);
		Mob bag = bag(helper, 7.5);
		Swing.press(player);
		Hold.press(player);
		run(helper, 30, player, bag);
		check(helper, bag.getHealth() == bag.getMaxHealth(), "it waits");
		Hold.release(player);
		run(helper, 6, player, bag);
		check(helper, bag.getHealth() < bag.getMaxHealth(), "five blocks off, the arm gets there");
		bag.discard();
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
