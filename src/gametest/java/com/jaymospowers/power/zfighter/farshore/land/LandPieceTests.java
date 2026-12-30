package com.jaymospowers.power.zfighter.farshore.land;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Land that moves ({@link LandPiece}), high over the test floor: what stands on it goes with it, and nothing falls through, however it
 * moves. It's animals that ride it here, moved by the server just as a player is by their own game (the same code, {@code LandPiece.carry}).
 */
public final class LandPieceTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private record Rider(LandPiece piece, LivingEntity who, Vec3 from) {
	}

	/** A piece moving {@code motion}, {@code up} over the floor, with a pig stood at each of {@code spots} on it. */
	private static List<Rider> ride(final GameTestHelper helper, final LandMotion motion, final int up, final double[][] spots) {
		final LandPiece piece = LandPiece.put(helper.getLevel(), helper.absoluteVec(new Vec3(4.0, up, 4.0)), 13, 11, motion);
		final List<Rider> out = new ArrayList<>();
		for (final double[] spot : spots) {
			final LivingEntity pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, up, 4));
			pig.setPos(piece.pose(helper.getLevel().getGameTime()).world(spot[0], 0.0, spot[1]));
			out.add(new Rider(piece, pig, new Vec3(spot[0], 0.0, spot[1])));
		}
		return out;
	}

	private static void gone(final List<Rider> all) {
		for (final Rider r : all) {
			r.who.discard();
			r.piece.discard();
		}
	}

	@GameTest(maxTicks = 460)
	public void whatStandsOnItGoesWithIt(final GameTestHelper helper) {
		final double[][] spots = {{0.0, 0.0}, {4.5, 3.0}, {-5.0, 1.0}};
		final List<Rider> all = new ArrayList<>();
		int up = 40;
		for (final LandMotion motion : java.util.EnumSet.complementOf(java.util.EnumSet.of(LandMotion.ROLLS))) {
			all.addAll(ride(helper, motion, up, spots));
			up += 16;
		}
		helper.onEachTick(() -> {
			for (final Rider r : all) {
				if (r.who.isRemoved()) {
					continue;
				}
				final LandPiece.Pose pose = r.piece.pose(helper.getLevel().getGameTime());
				final double over = r.who.getY() - pose.ground(r.who.getBoundingBox(), r.who.position());
				check(helper, Math.abs(over) < 0.3, "%s: a pig is %s over its ground at tick %s", r.piece.motion(), over, helper.getTick());
				final Vec3 on = pose.local(r.who.position());
				check(helper, Math.hypot(on.x - r.from.x, on.z - r.from.z) < 0.75, "%s: a pig has slid from %s to %s", r.piece.motion(), r.from, on);
			}
		});
		helper.runAfterDelay(440, () -> {
			gone(all);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void aJumpComesDownWhereItWentUp(final GameTestHelper helper) {
		final List<Rider> all = ride(helper, LandMotion.TURNS, 130, new double[][] {{5.0, 0.0}});
		final Rider r = all.get(0);
		helper.runAfterDelay(120, () -> {
			r.who.setDeltaMovement(r.who.getDeltaMovement().add(0.0, 0.42, 0.0));
			r.who.setOnGround(false);
		});
		helper.runAfterDelay(125, () -> check(helper, r.who.getY() > r.piece.getY() + 0.5, "it should be off the ground, not at %s", r.who.getY() - r.piece.getY()));
		helper.runAfterDelay(160, () -> {
			final Vec3 on = r.piece.pose(helper.getLevel().getGameTime()).local(r.who.position());
			check(helper, Math.abs(on.y) < 0.3 && Math.hypot(on.x - r.from.x, on.z - r.from.z) < 0.75, "it came down at %s, from %s", on, r.from);
			gone(all);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 260)
	public void whatDropsOnItLands(final GameTestHelper helper) {
		// (a long fall onto one that's rising to meet it, which is where falling through would show)
		final List<Rider> all = ride(helper, LandMotion.RISES, 160, new double[][] {{0.0, 0.0}, {3.0, 2.0}});
		all.get(0).who.setPos(all.get(0).who.position().add(0.0, 30.0, 0.0));
		all.get(1).who.setPos(all.get(1).who.position().add(0.0, 55.0, 0.0));
		all.forEach(r -> r.who.setPermanentlyInvulnerable(true));
		helper.runAfterDelay(220, () -> {
			for (final Rider r : all) {
				final double y = r.piece.pose(helper.getLevel().getGameTime()).local(r.who.position()).y;
				check(helper, Math.abs(y) < 0.3, "it should lie on the piece, not %s over it", y);
			}
			gone(all);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 80)
	public void theRibIsAWall(final GameTestHelper helper) {
		final List<Rider> all = ride(helper, LandMotion.STILL, 200, new double[][] {{0.0, -2.5}});
		final Rider r = all.get(0);
		// (the last column but one is a step of 1, the last a rib 3 high: a pig pushed that way stops at the step)
		helper.onEachTick(() -> r.who.setDeltaMovement(0.0, r.who.getDeltaMovement().y, -0.3));
		helper.runAfterDelay(40, () -> {
			final Vec3 on = r.piece.pose(helper.getLevel().getGameTime()).local(r.who.position());
			check(helper, on.z > -4.0 && Math.abs(on.y) < 0.1, "it should be stopped by the step, not at %s", on);
			check(helper, LandPiece.holds(r.who, 0.0, 0.0, 0.6) && !LandPiece.holds(r.who, 20.0, 0.0, 0.6), "there's ground under it, and none off the edge");
			gone(all);
			helper.succeed();
		});
	}

	/** A strip of stone with a swell sent along it: a pig on it is lifted as it goes by and put down where it was. The far half gives nothing. */
	@GameTest(maxTicks = 300)
	public void aSwellThroughTheGroundLiftsAndPutsDown(final GameTestHelper helper) {
		final int wide = 41, across = 5, up = 260;
		final net.minecraft.server.level.ServerLevel level = helper.getLevel();
		final BlockPos middle = helper.absolutePos(new BlockPos(4, up, 4));
		final byte[] tops = new byte[wide * across], gives = new byte[wide * across];
		for (int x = 0; x < wide; x++) {
			for (int z = 0; z < across; z++) {
				level.setBlock(middle.offset(-(z - 2), -1, x - 20), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
				gives[x * across + z] = (byte) (x < 30 ? 100 : 0);
			}
		}
		// (three quarters round from east: it goes south, which is +z)
		final LandPiece swell = LandPiece.roll(level, Vec3.atBottomCenterOf(middle), wide, across, 3, new LandPiece.Ground(1.0F, 6.5F, 0.35F, tops, gives));
		final LivingEntity lifted = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, up, 4)), still = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, up, 4));
		still.setPos(still.position().add(0.0, 0.0, 14.0));
		final Vec3 from = lifted.position();
		final double[] most = {0.0, 0.0};
		helper.onEachTick(() -> {
			if (!lifted.isRemoved()) {
				most[0] = Math.max(most[0], lifted.getY() - middle.getY());
				most[1] = Math.max(most[1], still.getY() - middle.getY());
				check(helper, lifted.getY() > middle.getY() - 0.01 && still.getY() > middle.getY() - 0.01, "nobody goes through the ground");
			}
		});
		helper.runAfterDelay(220, () -> {
			check(helper, swell.isRemoved(), "it should have run its length and gone");
			check(helper, most[0] > 0.85 && most[0] < 1.1, "it should have lifted the pig a block, not %s", most[0]);
			check(helper, most[1] < 0.05, "ground that doesn't give shouldn't lift anyone, but %s", most[1]);
			check(helper, lifted.position().distanceTo(from) < 0.75, "and put it down where it was, not %s off", lifted.position().distanceTo(from));
			lifted.discard();
			still.discard();
			for (int x = 0; x < wide; x++) {
				for (int z = 0; z < across; z++) {
					level.setBlock(middle.offset(-(z - 2), -1, x - 20), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
				}
			}
			helper.succeed();
		});
	}

	@GameTest
	public void aPlaceOnItIsFoundAgain(final GameTestHelper helper) {
		final List<LandPiece> pieces = new ArrayList<>();
		for (final LandMotion motion : java.util.EnumSet.complementOf(java.util.EnumSet.of(LandMotion.ROLLS))) {
			final LandPiece piece = LandPiece.put(helper.getLevel(), helper.absoluteVec(new Vec3(4.0, 230.0, 4.0)), 13, 11, motion);
			pieces.add(piece);
			for (int t = 0; t < 900; t += 37) {
				final LandPiece.Pose pose = piece.pose(helper.getLevel().getGameTime() + t);
				final Vec3 on = new Vec3(4.2, 1.0, -3.7), back = pose.local(pose.world(on.x, on.y, on.z));
				check(helper, back.distanceTo(on) < 1.0E-6, "%s at %s: %s came back as %s", motion, t, on, back);
				for (int x = 1; x < 13; x++) {
					check(helper, Math.abs(pose.lift(x, 5) - pose.lift(x - 1, 5)) <= 0.6, "a swell too steep to walk: %s", pose.lift(x, 5) - pose.lift(x - 1, 5));
				}
			}
		}
		// what one body on a turning piece costs in a tick: carried, and what it might run into
		final LivingEntity pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(4, 2, 4));
		final LandPiece turning = pieces.get(LandMotion.TURNS.ordinal());
		pieces.stream().filter(p -> p != turning).forEach(LandPiece::discard);
		pig.setPos(turning.position());
		final AABB area = pig.getBoundingBox().inflate(0.7);
		final int many = 20000;
		long from = 0L;
		for (int i = 0; i < many * 2; i++) {
			if (i == many) {
				from = System.nanoTime();
			}
			LandPiece.carry(pig);
			LandPiece.solid(pig, area, List.of());
		}
		final double each = (System.nanoTime() - from) / 1000.0 / many;
		JaymosPowers.LOGGER.info("Moving land: {} microseconds a tick for each body on it", each);
		check(helper, each < 200.0, "%s microseconds a tick for one body is too much", each);
		pig.discard();
		turning.discard();
		helper.succeed();
	}
}
