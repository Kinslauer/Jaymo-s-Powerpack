package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.farshore.ShoreLand;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.farshore.land.LandHand;
import com.jaymospowers.power.zfighter.farshore.life.ShoreBeast;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;

/** Under Longbone's hand ({@link LongboneShelter}): the ground it's on, and the whole of it from when it's asked to when it opens, on a floor of the test's own. */
public final class LongboneShelterTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Flat enough to fight on, with no rib in it and nothing of the camp's. */
	@GameTest
	public void thereIsBareGroundForIt(final GameTestHelper helper) {
		final int r = (int) LandHand.RING + 2;
		for (final long seed : new long[] {3L, 88L, 12345L, 777L}) {
			final ShoreLand land = ShoreLand.of(ShoreWorld.LONGBONE, seed);
			final int own = land.ground(LongboneShelter.X, LongboneShelter.Z);
			for (int x = -r; x <= r; x++) {
				for (int z = -r; z <= r; z++) {
					if (Math.hypot(x, z) <= r) {
						final int px = LongboneShelter.X + x, pz = LongboneShelter.Z + z, at = land.ground(px, pz);
						check(helper, Math.abs(at - own) <= (Math.hypot(x, z) < 9.0 ? 1 : 3), "seed %s: the ground at %s, %s is %s, and in the middle %s", seed, x, z, at, own);
						check(helper, !land.bone(-3, px, at + 1, pz) && !land.bone(-2, px, at + 1, pz), "seed %s: bone at %s, %s", seed, x, z);
					}
				}
			}
			for (final int[] off : LongboneRun.HOLDING.values()) {
				final BlockPos foot = land.foot(LongboneRun.PASSED);
				final int x = foot.getX() + off[0], z = foot.getZ() + off[1], y = land.ground(x, z) + 1;
				check(helper, !land.bone(LongboneRun.PASSED, x, y, z) && !land.bone(LongboneRun.PASSED, x, y + 1, z), "seed %s: %s, %s is inside the rib", seed, off[0], off[1]);
			}
		}
		final StructureTemplate camp = helper.getLevel().getServer().getStructureTemplateManager().get(JaymosPowers.id("far_shore/longbone_dig")).orElseThrow();
		final CompoundTag saved = camp.save(new CompoundTag());
		saved.getListOrEmpty("blocks").compoundStream().forEach(block -> {
			final var pos = block.getListOrEmpty("pos");
			final int x = pos.getIntOr(0, 0) + LongboneDig.X - 22 - LongboneShelter.X, z = pos.getIntOr(2, 0) + LongboneDig.Z - 22 - LongboneShelter.Z;
			check(helper, pos.getIntOr(1, 0) <= 4 || Math.hypot(x, z) > r, "something of the camp's stands under the hand, at %s, %s", x, z);
		});
		helper.succeed();
	}

	/** Asked, it lets go, the hand comes up, they come in three times, the hand has the last of them itself, and it opens and is gone. */
	@GameTest(maxTicks = 2400)
	public void itGoesFromTheAskingToTheOpening(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final int up = 60, wide = 14;
		final BlockPos middle = helper.absolutePos(new BlockPos(4, up, 4));
		for (int x = -wide; x <= wide; x++) {
			for (int z = -wide; z <= wide; z++) {
				level.setBlock(middle.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
			}
		}
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.CREATIVE);
		final Vec3 palm = Vec3.atBottomCenterOf(middle);
		player.teleportTo(palm.x, palm.y, palm.z);
		final int[] seen = {0, 0, 0};
		check(helper, !LongboneShelter.on(), "it's already going on");
		LongboneShelter.begins(level, List.of(player), palm);
		helper.onEachTick(() -> {
			if (!LongboneShelter.on()) {
				return;
			}
			// (the test server has no Longbone, so nothing else keeps its clock)
			LongboneShelter.tick();
			for (final ShoreBeast tick : List.copyOf(LongboneShelter.about())) {
				if (tick.tickCount == 1) {
					seen[0]++;
					check(helper, tick.position().subtract(palm).horizontalDistance() < LandHand.RING, "one came up outside the hand");
				}
				if (tick.getScale() > 1.2F) {
					if (LongboneShelter.pressing()) {
						seen[1]++;
					} else if (tick.tickCount == 20) {
						tick.setHealth(tick.getMaxHealth() * 0.2F);
					}
				} else if (tick.tickCount == 30) {
					check(helper, tick.position().y > palm.y - 0.5, "one fell through the floor");
					tick.kill(level);
				}
			}
			seen[2] = Math.max(seen[2], level.getEntitiesOfClass(LandHand.class, player.getBoundingBox().inflate(20.0)).size());
		});
		helper.succeedWhen(() -> {
			check(helper, !LongboneShelter.on(), "it isn't over");
			// two, then three, then two and the old one
			check(helper, seen[0] == 8, "%s came, not 8", seen[0]);
			check(helper, seen[1] > LandHand.DOWN, "the hand should have had the old one");
			check(helper, seen[2] == 1, "there should have been one hand, not %s", seen[2]);
			check(helper, LongboneShelter.held(level.getServer()), "and it should be remembered");
			LongboneShelter.forget(level.getServer());
			for (int x = -wide; x <= wide; x++) {
				for (int z = -wide; z <= wide; z++) {
					level.setBlock(middle.offset(x, -1, z), Blocks.AIR.defaultBlockState(), 2);
				}
			}
			level.getServer().getPlayerList().remove(player);
		});
	}
}
