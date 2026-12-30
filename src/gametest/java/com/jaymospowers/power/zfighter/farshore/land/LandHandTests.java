package com.jaymospowers.power.zfighter.farshore.land;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The hand ({@link LandHand}), high over the test floor. What it does to a pig here a player's own game does to them, by the same code. */
public final class LandHandTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static LandHand hand(final GameTestHelper helper, final int up) {
		return LandHand.rises(helper.getLevel(), helper.absoluteVec(new Vec3(4.0, up, 4.0)), helper.absolutePos(new BlockPos(-6, up, -21)));
	}

	/** A pig hung in the air at a place from the hand's middle. */
	private static LivingEntity pig(final GameTestHelper helper, final LandHand hand, final Vec3 at) {
		final LivingEntity pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, 20, 4));
		pig.setNoGravity(true);
		pig.setPos(hand.position().add(at));
		return pig;
	}

	private static boolean touched(final LivingEntity one) {
		return !LandHand.solid(one, one.getBoundingBox().inflate(0.001), List.of()).isEmpty() || LandHand.holds(one, 0.0, 0.0, 0.0);
	}

	/** Shut, there's a roof over the middle, room to stand and fight under it, and a way in at every gap, for the biggest of what comes in. */
	@GameTest(maxTicks = 120)
	public void shutItIsARoofWithWaysIn(final GameTestHelper helper) {
		final LandHand hand = hand(helper, 40);
		helper.runAfterDelay(LandHand.SHUT + 5, () -> {
			final LivingEntity probe = pig(helper, hand, Vec3.ZERO);
			for (double x = -5.0; x <= 5.0; x += 1.0) {
				for (double z = -5.0; z <= 5.0; z += 1.0) {
					if (Math.hypot(x, z) <= 5.0) {
						for (double y = 0.0; y <= 4.0; y += 1.0) {
							probe.setPos(hand.position().add(x, y, z));
							check(helper, !touched(probe), "there's a finger in the way at %s, %s, %s", x, y, z);
						}
					}
				}
			}
			for (int i = 0; i < LandHand.COUNT; i++) {
				for (double off = 6.0; off <= 14.0; off += 0.5) {
					probe.setPos(hand.position().add(LandHand.gap(i, off)));
					final AABB old = AABB.ofSize(probe.position().add(0.0, 0.85, 0.0), 2.2, 1.7, 2.2);
					check(helper, LandHand.solid(probe, old, List.of()).isEmpty(), "gap %s is shut, %s out", i, off);
				}
				probe.setPos(hand.position().add(LandHand.root(i)));
				check(helper, touched(probe), "finger %s isn't in the ground where it came up", i);
			}
			int roof = 0;
			for (int i = 0; i < 9; i++) {
				probe.setPos(hand.position().add(i % 3 - 1.0, 5.0, i / 3 - 1.0));
				roof += LandHand.solid(probe, probe.getBoundingBox().expandTowards(0.0, 9.0, 0.0), List.of()).isEmpty() ? 0 : 1;
			}
			check(helper, roof >= 7, "there's sky over the middle: only %s of 9 places are covered", roof);
			probe.discard();
			hand.discard();
			helper.succeed();
		});
	}

	/** It doesn't come up through anybody: whoever's stood where a finger does is shoved aside, and it's a wall to them after. */
	@GameTest(maxTicks = 160)
	public void aFingerPushesAndThenStopsThem(final GameTestHelper helper) {
		final LandHand hand = hand(helper, 90);
		final LivingEntity[] pigs = new LivingEntity[LandHand.COUNT];
		for (int i = 0; i < pigs.length; i++) {
			pigs[i] = pig(helper, hand, LandHand.root(i));
		}
		final LivingEntity runs = pig(helper, hand, LandHand.root(1).scale(0.3));
		helper.onEachTick(() -> {
			if (hand.age() > LandHand.SHUT + 10) {
				// (it slides off round the side, as from any pillar, but never through)
				check(helper, LandHand.solid(pigs[0], runs.getBoundingBox().deflate(0.15), List.of()).isEmpty(), "it ran into the finger, at %s", runs.position().subtract(hand.position()));
				runs.setDeltaMovement(LandHand.root(1).normalize().scale(0.3));
			}
		});
		helper.runAfterDelay(LandHand.SHUT + 10, () -> {
			for (int i = 0; i < pigs.length; i++) {
				check(helper, !touched(pigs[i]), "finger %s came up through a pig, at %s", i, pigs[i].position().subtract(hand.position()));
				check(helper, pigs[i].position().distanceTo(hand.position().add(LandHand.root(i))) < 5.0, "and it shouldn't be thrown, to %s", pigs[i].position().subtract(hand.position()));
			}
		});
		helper.runAfterDelay(LandHand.SHUT + 70, () -> {
			final double off = runs.position().subtract(hand.position()).horizontalDistance();
			check(helper, off > 5.0 && off < LandHand.RING * 0.3 + 60 * 0.3 - 2.0, "a pig running at a finger should be held up by it, not at %s", off);
			for (final LivingEntity pig : pigs) {
				pig.discard();
			}
			runs.discard();
			hand.discard();
			helper.succeed();
		});
	}

	/** The rocks: each comes down where it's shown to, on the hand's back or well away from who's under it, and nobody under it is touched. */
	@GameTest(maxTicks = 460)
	public void nobodyUnderItIsHit(final GameTestHelper helper) {
		final LandHand hand = hand(helper, 140);
		int on = 0;
		for (int i = 0; i < 200; i++) {
			final LandHand.Rock rock = hand.rock(i);
			check(helper, LandHand.first(rock.thrown()) == i && LandHand.first(rock.thrown() + 0.5) == i + 1, "rock %s isn't thrown when it says", i);
			check(helper, hand.flies(rock, LandHand.FLIES).distanceTo(rock.lands()) < 1.0E-6, "rock %s doesn't come down where it lands", i);
			check(helper, hand.flies(rock, LandHand.FLIES / 2.0).y > hand.getY() + 25.0 || !rock.onHand(), "rock %s hardly leaves the ground", i);
			final double off = rock.lands().subtract(hand.position()).horizontalDistance();
			check(helper, rock.onHand() ? rock.lands().y > hand.getY() + 5.0 : off > LandHand.RING + 3.0, "rock %s comes down at %s", i, rock.lands().subtract(hand.position()));
			on += rock.onHand() ? 1 : 0;
		}
		check(helper, on > 60 && on < 140, "%s of 200 on the hand", on);
		final LivingEntity[] under = {pig(helper, hand, Vec3.ZERO), pig(helper, hand, new Vec3(5.0, 0.0, 3.0)), pig(helper, hand, new Vec3(-3.0, 0.0, -5.0))};
		helper.runAfterDelay(300, hand::lull);
		helper.runAfterDelay(300 + LandHand.FLIES, () -> {
			for (final LivingEntity pig : under) {
				check(helper, pig.getHealth() == pig.getMaxHealth(), "a pig under the hand was hit");
				pig.discard();
			}
			check(helper, hand.flying(helper.getLevel().getGameTime() + 1.0).isEmpty(), "there are still rocks in the air");
			hand.discard();
			helper.succeed();
		});
	}

	/** One finger comes down where it's said it will, and goes back; then all of it opens, and it's gone. */
	@GameTest(maxTicks = 330)
	public void aFingerComesDownAndItAllGoesBackUnder(final GameTestHelper helper) {
		final LandHand hand = hand(helper, 190);
		final LivingEntity probe = pig(helper, hand, new Vec3(0.0, 30.0, 0.0));
		helper.runAfterDelay(LandHand.SHUT + 5, () -> hand.presses(2));
		helper.runAfterDelay(LandHand.SHUT + 5 + LandHand.DOWN + 4, () -> {
			for (int i = 0; i < LandHand.COUNT; i++) {
				final boolean down = !LandHand.solid(probe, AABB.ofSize(hand.position().add(LandHand.underneath(i)).add(0.0, 0.3, 0.0), 0.6, 0.6, 0.6), List.of()).isEmpty();
				check(helper, down == (i == 2), "finger %s is%s on the ground", i, down ? "" : "n't");
			}
		});
		helper.runAfterDelay(LandHand.SHUT + 5 + LandHand.BACK + 4, () -> {
			check(helper, LandHand.solid(probe, AABB.ofSize(hand.position().add(LandHand.underneath(2)).add(0.0, 1.5, 0.0), 1.0, 3.0, 1.0), List.of()).isEmpty(), "it should have gone back up");
			hand.opens();
		});
		helper.runAfterDelay(LandHand.SHUT + 5 + LandHand.BACK + 4 + LandHand.GONE + 5, () -> {
			check(helper, hand.isRemoved(), "it should be gone");
			probe.discard();
			helper.succeed();
		});
	}
}
