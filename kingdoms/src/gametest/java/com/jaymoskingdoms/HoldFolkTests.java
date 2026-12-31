package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Those who work in the Farwatch's hold: the same face every day, a seat at their desk, and sixty of them cost the server little. */
public final class HoldFolkTests {
	private static final int CROWD = 60, WARM = 40, TICKS = 60;
	/** The most sixty of them may take of a tick's fifty milliseconds. */
	private static final double MOST = 8.0;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void aClerkIsTheSameClerkTomorrow(final GameTestHelper helper) {
		if (!McaCompat.LOADED) {
			helper.succeed();
			return;
		}
		final ServerLevel level = helper.getLevel();
		final BlockPos seat = helper.absolutePos(new BlockPos(2, 1, 2));
		level.setBlockAndUpdate(seat, Blocks.OAK_STAIRS.defaultBlockState());
		final Vec3 at = Vec3.atBottomCenterOf(seat);
		final LivingEntity one = HoldFolk.make(level, at, 0.0F, true, "hold/clerk_1", new CompoundTag());
		check(helper, one != null && McaBridge.clothesOf(one).endsWith("hold/clerk_1.png"), "a clerk should come in a clerk's clothes");
		final CompoundTag face = HoldFolk.face(one);
		check(helper, HoldFolk.sit(one, seat, 90.0F) && one.isPassenger(), "they should sit at their desk");
		// (their hips on the step of the stair, half a block up, with no gap under them)
		one.getVehicle().positionRider(one);
		final double hips = one.getY() + one.getVehicleAttachmentPoint(one.getVehicle()).y - seat.getY();
		check(helper, Math.abs(hips - 0.5) < 1.0E-4, "they should sit on the stair, not %s up it", hips);
		HoldFolk.stand(one);
		one.discard();
		final LivingEntity again = HoldFolk.make(level, at, 0.0F, false, "", face);
		check(helper, again != null && HoldFolk.face(again).equals(face), "and be the same clerk another day");
		check(helper, again.isInvulnerable() && again instanceof PathfinderMob mob && mob.isNoAi(), "with no thoughts of their own");
		again.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void sixtyOfThemCostLittle(final GameTestHelper helper) {
		if (!McaCompat.LOADED) {
			helper.succeed();
			return;
		}
		final ServerLevel level = helper.getLevel();
		final List<LivingEntity> crowd = new ArrayList<>();
		final long began = System.nanoTime();
		for (int i = 0; i < CROWD; i++) {
			final Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1 + i % 5, 2, 1 + i / 5 % 5))).add(0.0, i / 25 * 2.0, 0.0);
			crowd.add(HoldFolk.make(level, at, 0.0F, i % 2 == 0, "hold/clerk_" + i % 4, new CompoundTag()));
		}
		final double made = (System.nanoTime() - began) / 1.0E6;
		helper.runAfterDelay(5, () -> {
			try {
				long took = 0L;
				for (int t = 0; t < WARM + TICKS; t++) {
					final long start = System.nanoTime();
					for (final LivingEntity one : crowd) {
						one.setYRot(one.getYRot() + 1.0F);
						one.tick();
					}
					took += t < WARM ? 0L : System.nanoTime() - start;
				}
				final double each = took / 1.0E6 / TICKS;
				JaymosKingdoms.LOGGER.info("The hold's people: {} made in {} ms, {} ms a tick for all of them", CROWD, made, each);
				check(helper, each < MOST, "%s of them take %s ms a tick", CROWD, each);
			} finally {
				crowd.forEach(LivingEntity::discard);
			}
			helper.succeed();
		});
	}
}
