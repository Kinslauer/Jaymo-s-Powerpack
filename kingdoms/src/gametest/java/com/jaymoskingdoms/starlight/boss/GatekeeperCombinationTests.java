package com.jaymoskingdoms.starlight.boss;

import static com.jaymoskingdoms.starlight.boss.GatekeeperSpellTests.check;
import static com.jaymoskingdoms.starlight.boss.GatekeeperSpellTests.keeper;
import static com.jaymoskingdoms.starlight.boss.GatekeeperSpellTests.struck;
import static com.jaymoskingdoms.starlight.boss.GatekeeperSpellTests.visitor;

import com.jaymoskingdoms.starlight.boss.GatekeeperCombinations.Combination;
import com.jaymoskingdoms.starlight.boss.GatekeeperCombinations.Part;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** The Gatekeeper's combinations ({@link GatekeeperCombinations}): all their parts are his, they run in their order, and they can be broken off. */
public final class GatekeeperCombinationTests {
	/** Him in {@code stage}, beginning none by himself. */
	private static TheGatekeeper late(final GameTestHelper helper, final ServerPlayer player, final int stage) {
		final TheGatekeeper g = keeper(helper, player, 1.5, 1.5);
		// (past the halfway stop every great foe has: BossTurns)
		g.addTag("jaymoskingdoms.turned");
		g.setStage(stage);
		g.setHealth(g.getMaxHealth() * 0.25F);
		g.combinations.rest = 100000;
		return g;
	}

	@GameTest(environment = "jaymoskingdoms-test:gatekeeper_last")
	public void everyPartIsHis(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5);
		final TheGatekeeper g = late(helper, player, TheGatekeeper.THIRD);
		check(helper, Combination.values().length == 27, "27 of them, not %s", Combination.values().length);
		for (final Combination c : Combination.values()) {
			for (final Part part : c.parts) {
				final var move = g.behaviors().get(part.move);
				check(helper, move != null, "%s: he has no %s", c, part);
				check(helper, part == c.parts.getLast() || part.hands <= move.duration, "%s: %s is over before the next can follow", c, part);
			}
			check(helper, c.parts.getFirst() != Part.EARTHBREAKER && c.parts.stream().limit(c.parts.size() - 1).noneMatch(p -> p == Part.EARTHBREAKER || p == Part.FIELD),
				"%s: nothing can follow his leap or his field", c);
			check(helper, c.parts.stream().filter(Part::holds).count() <= 1 || c == Combination.TYRANTS_GRASP, "%s holds them twice", c);
		}
		final Set<Integer> fights = new HashSet<>();
		int seen = 0;
		for (int i = 0; i < 60; i++) {
			g.spells.draws(RandomSource.create(i));
			g.combinations.draws(RandomSource.create(i));
			final List<Combination> has = g.combinations.has();
			check(helper, has.size() == GatekeeperCombinations.DRAWN, "he should have four in a fight, not %s", has.size());
			check(helper, has.stream().filter(Combination::seldom).count() <= 1, "and three he can always begin: %s", has);
			for (final Combination c : has) {
				check(helper, c.parts.stream().allMatch(p -> p.move < TheGatekeeper.IMAGES || g.spells.has(p.move)), "%s has something in it he can't cast in this fight", c);
			}
			fights.add(g.combinations.drawn);
			seen |= g.combinations.drawn;
		}
		check(helper, fights.size() > 20 && Integer.bitCount(seen) > 20, "and others each time: %s fights, %s of them seen", fights.size(), Integer.bitCount(seen));
		g.discard();
		helper.succeed();
	}

	@GameTest(environment = "jaymoskingdoms-test:gatekeeper_last")
	public void onlyLateAndNotTooOften(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5);
		final TheGatekeeper g = late(helper, player, TheGatekeeper.SECOND);
		check(helper, g.combinations.has().isEmpty(), "in white he has none");
		g.setStage(TheGatekeeper.THIRD);
		g.combinations.drawn = -1;
		check(helper, g.combinations.has().size() == 27, "in the wreath's suit he does");
		final GatekeeperCombinations his = g.combinations;
		check(helper, his.may(Combination.STORM_LANCE) && his.may(Combination.STORM_FIELD) && his.may(Combination.THUNDER_PASSAGE), "he should be able to begin one (them %s off)", g.distanceTo(player));
		check(helper, his.may(Combination.LIGHTNING_BANDS), "and one that holds them");
		g.spells.holdRest = 1;
		check(helper, !his.may(Combination.LIGHTNING_BANDS) && !his.may(Combination.GRAVEWELL) && !his.may(Combination.DREAD_ARRIVAL), "but not so soon after something else has");
		g.guardRest = 1;
		check(helper, !his.may(Combination.STORM_FIELD), "nor his field so soon after something kept him from harm");
		g.spells.lastRest = 1;
		check(helper, !his.may(Combination.STORM_LANCE), "nor any straight after one of his last spells");
		g.spells.holdRest = 0;
		g.guardRest = 0;
		g.spells.lastRest = 0;
		g.setStage(TheGatekeeper.KING);
		check(helper, his.may(Combination.STORM_LANCE) && !his.may(Combination.STORM_FIELD), "the Kingslayer has no field");
		check(helper, !g.behaviors().get(FalseGatekeeper.MISSILES).canStart(g, true) && !g.behaviors().get(FalseGatekeeper.SONIC).canStart(g, true), "and his machines' moves are never his by themselves");
		g.discard();
		helper.succeed();
	}

	/** All 27, one after another, to the start of each one's last part. */
	@GameTest(maxTicks = 5000, environment = "jaymoskingdoms-test:gatekeeper_combinations")
	public void eachRunsThrough(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5);
		final TheGatekeeper g = late(helper, player, TheGatekeeper.THIRD);
		final Vec3 his = g.position(), theirs = player.position();
		final int[] which = {-1}, ticks = new int[1];
		final List<Integer> went = new ArrayList<>();
		helper.onEachTick(() -> {
			if (which[0] >= Combination.values().length) {
				return;
			}
			struck(player);
			player.snapTo(theirs.x, theirs.y, theirs.z, 135.0F, 0.0F);
			player.setDeltaMovement(Vec3.ZERO);
			final Combination now = which[0] < 0 ? null : Combination.values()[which[0]];
			if (now != null) {
				final int move = g.behaviorState();
				if (went.isEmpty() || went.getLast() != move) {
					went.add(move);
				}
				final List<Integer> parts = now.parts.stream().map(p -> p.move).toList();
				if (!went.equals(parts)) {
					check(helper, went.size() <= parts.size() && parts.subList(0, went.size()).equals(went), "%s should go %s, and went %s", now, parts, went);
					check(helper, ++ticks[0] < 200, "%s got no further than %s in ten seconds (at %s, %s off)", now, went, g.behaviorTicks(), g.distanceTo(player));
					return;
				}
				check(helper, g.combinations.running == null, "%s should be over with its last part", now);
			}
			// and the next, from where they both stood
			clears(g, helper);
			g.snapTo(his.x, his.y, his.z, 0.0F, 0.0F);
			g.setDeltaMovement(Vec3.ZERO);
			g.setOnGround(true);
			went.clear();
			ticks[0] = 0;
			if (++which[0] < Combination.values().length) {
				g.combinations.begins(helper.getLevel(), Combination.values()[which[0]]);
				return;
			}
			g.discard();
			helper.succeed();
		});
	}

	private static void clears(final TheGatekeeper g, final GameTestHelper helper) {
		g.behaviors().follow(TheGatekeeper.REEL);
		g.spells.calms(helper.getLevel());
		g.spells.holdRest = 0;
		g.stormLeft = 0;
		g.strikes.clear();
		g.guardRest = 0;
		List.copyOf(g.machines()).forEach(FalseGatekeeper::discard);
	}

	@GameTest(maxTicks = 260, environment = "jaymoskingdoms-test:gatekeeper_bands")
	public void gettingClearBreaksItOff(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5);
		final TheGatekeeper g = late(helper, player, TheGatekeeper.THIRD);
		final Vec3 theirs = player.position();
		g.combinations.begins(helper.getLevel(), Combination.LIGHTNING_BANDS);
		final boolean[] stormed = new boolean[1], pinned = new boolean[1], shackled = new boolean[1];
		helper.onEachTick(() -> {
			stormed[0] |= g.behaviorState() == TheGatekeeper.STORM;
			pinned[0] |= GatekeeperSpells.pinned(player);
			shackled[0] |= g.behaviorState() == TheGatekeeper.SHACKLES;
			struck(player);
			if (g.behaviorState() == 0) {
				g.behaviors().start(TheGatekeeper.REEL);
			}
		});
		// out of the way as his tendrils come
		helper.runAfterDelay(TheGatekeeper.SEIZE_OUT + 3, () -> player.snapTo(theirs.x - 4.0, theirs.y, theirs.z, 90.0F, 0.0F));
		helper.runAfterDelay(80, () -> {
			check(helper, !stormed[0] && g.combinations.running == null, "with nobody in his tendrils it should end there");
			clears(g, helper);
			player.snapTo(theirs.x, theirs.y, theirs.z, 135.0F, 0.0F);
			g.combinations.begins(helper.getLevel(), Combination.TYRANTS_GRASP);
		});
		helper.runAfterDelay(80 + TheGatekeeper.SEIZE_CATCH + 4, () -> check(helper, g.seized() == player, "stood still, they should be caught"));
		// (stood where they'll come up, wherever they were thrown)
		helper.runAfterDelay(80 + TheGatekeeper.SEIZE_THROW + 6, () -> player.snapTo(theirs.x, theirs.y, theirs.z, 135.0F, 0.0F));
		helper.runAfterDelay(200, () -> {
			check(helper, shackled[0], "the shackles should come after his tendrils");
			check(helper, !pinned[0], "his tendrils have held them: the shackles after should only bite");
			g.discard();
			helper.succeed();
		});
	}
}
