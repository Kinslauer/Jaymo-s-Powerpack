package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.MobAccessor;
import com.jaymoskingdoms.monsters.corpse.BloodRise;
import com.jaymoskingdoms.monsters.corpse.CorpseEaters;
import com.jaymoskingdoms.monsters.corpse.CorpseNestBlock;
import com.jaymoskingdoms.monsters.corpse.GraveGnawer;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.phys.Vec3;

/**
 * Game tests for the grave-gnawers keeping to the open (Andy, 2026-12-31): under a roof of rock is underground at any height,
 * shade isn't; no patrol comes to a player underground; a hive in a cave breeds bone-burrowers and anchors no patrols; blood
 * under rock raises no gnawers; a gnawer won't follow deep under rock; a catacomb's gnawer takes no surface hive.
 */
public final class GnawerGroundTests {
	/** A closed stone room (the cave), open ground, and shade under a layer of leaves, in the test's 8 by 8. */
	private static final BlockPos CAVE = new BlockPos(2, 1, 2), OPEN = new BlockPos(6, 1, 6), SHADE = new BlockPos(6, 1, 1);

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void build(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
				for (int y = 1; y < 8; y++) {
					final boolean cave = x <= 4 && z <= 4 && y <= 4;
					final boolean wall = cave && (x == 0 || z == 0 || x == 4 || z == 4 || y == 4);
					final boolean leaves = x >= 5 && z <= 2 && y == 4;
					helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.STONE.defaultBlockState()
						: leaves ? Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true) : Blocks.AIR.defaultBlockState());
				}
			}
		}
	}

	/** Throws until the light has settled over what {@link #build} laid: dark in the room, sky light out in the open and the shade. */
	private static void lit(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		check(helper, CorpseEaters.underground(level, helper.absolutePos(CAVE)), "the shut stone room should be underground");
		check(helper, !CorpseEaters.underground(level, helper.absolutePos(OPEN)), "open ground should not be underground");
	}

	private static ServerPlayer player(final GameTestHelper helper, final BlockPos at) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "gnaw" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(at));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		return player;
	}

	private static GraveGnawer gnawer(final GameTestHelper helper, final BlockPos at, final BlockPos catacomb) {
		final ServerLevel level = helper.getLevel();
		final GraveGnawer g = CorpseEaters.GRAVE_GNAWER.create(level, EntitySpawnReason.EVENT);
		check(helper, g != null, "a gnawer should be made");
		g.setCatacomb(catacomb);
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(at));
		g.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		g.finalizeSpawn(level, level.getCurrentDifficultyAt(g.blockPosition()), EntitySpawnReason.EVENT, null);
		// (with another test's player far off, it would be gone the next tick)
		g.setPersistenceRequired();
		level.addFreshEntity(g);
		return g;
	}

	@GameTest(skyAccess = true, maxTicks = 200)
	public void underRockIsUndergroundButShadeIsNot(final GameTestHelper helper) {
		build(helper);
		helper.succeedWhen(() -> {
			lit(helper);
			check(helper, !CorpseEaters.underground(helper.getLevel(), helper.absolutePos(SHADE)), "shade under leaves should not be underground");
		});
	}

	/** (the test world isn't stacked, so the rule itself is asked: no light, but none of the land's own ground overhead) */
	@GameTest
	public void landInAnIslandsShadowIsNotUnderground(final GameTestHelper helper) {
		check(helper, !CorpseEaters.underground(0, 70, 70), "dark open ground, its land's top, is not underground");
		check(helper, CorpseEaters.underground(0, 90, 70), "dark with twenty blocks of ground over it is");
		check(helper, !CorpseEaters.underground(CorpseEaters.OPEN_SKY, 90, 70), "just inside a cave's mouth is not");
		helper.succeed();
	}

	@GameTest(skyAccess = true, maxTicks = 200)
	public void noPatrolComesToAPlayerUnderRock(final GameTestHelper helper) {
		build(helper);
		final ServerPlayer under = player(helper, CAVE), out = player(helper, OPEN);
		helper.succeedWhen(() -> {
			lit(helper);
			final ServerLevel level = helper.getLevel();
			check(helper, !CorpseEaters.patrolsReach(level, under), "no patrol should come to a player in the stone room");
			check(helper, CorpseEaters.patrolsReach(level, out), "a patrol may come to a player out in the open");
			final BlockPos ground = CorpseEaters.openGroundNear(level, helper.absolutePos(CAVE));
			check(helper, ground == null || !CorpseEaters.underground(level, ground), "a pack is never put in under the rock: %s",
				ground == null ? null : helper.relativePos(ground));
		});
	}

	@GameTest(skyAccess = true, maxTicks = 200)
	public void aCaveHiveBreedsBurrowersAndAnchorsNoPatrol(final GameTestHelper helper) {
		build(helper);
		helper.succeedWhen(() -> {
			lit(helper);
			final ServerLevel level = helper.getLevel();
			final BlockPos cave = helper.absolutePos(CAVE), open = helper.absolutePos(OPEN);
			if (!level.getBlockState(cave).is(CorpseEaters.CORPSE_NEST)) {
				level.setBlockAndUpdate(cave, CorpseEaters.CORPSE_NEST.defaultBlockState());
				level.setBlockAndUpdate(open, CorpseEaters.CORPSE_NEST.defaultBlockState());
			}
			final RandomSource random = RandomSource.create(7L);
			for (int i = 0; i < 20; i++) {
				final EntityType<? extends Mob> kind = CorpseNestBlock.kind(level, cave, random, false);
				check(helper, kind == CorpseEaters.BONE_BURROWER || kind == CorpseEaters.BONE_BURROWER_HEAVY, "a cave hive breeds burrowers, not %s", kind);
			}
			check(helper, CorpseNestBlock.kind(level, open, random, false) == CorpseEaters.GRAVE_GNAWER, "an open hive breeds gnawers");
			check(helper, CorpseEaters.surfaceNestNear(level, cave, 2.0) == null, "the cave hive should anchor no patrols");
			check(helper, open.equals(CorpseEaters.surfaceNestNear(level, open, 2.0)), "the open hive should");
			level.setBlockAndUpdate(cave, Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(open, Blocks.AIR.defaultBlockState());
		});
	}

	@GameTest(skyAccess = true, maxTicks = 200)
	public void bloodUnderRockRaisesNoGnawers(final GameTestHelper helper) {
		build(helper);
		helper.succeedWhen(() -> {
			lit(helper);
			final ServerLevel level = helper.getLevel();
			final RandomSource random = RandomSource.create(11L);
			boolean burrower = false, gnawer = false;
			for (int i = 0; i < 100; i++) {
				final EntityType<? extends Mob> under = BloodRise.riser(level, helper.absolutePos(CAVE), random);
				check(helper, under != CorpseEaters.GRAVE_GNAWER, "no gnawer rises under rock");
				burrower |= under == CorpseEaters.BONE_BURROWER || under == CorpseEaters.BONE_BURROWER_HEAVY;
				gnawer |= BloodRise.riser(level, helper.absolutePos(OPEN), random) == CorpseEaters.GRAVE_GNAWER;
			}
			check(helper, burrower, "burrowers rise in their place under rock");
			check(helper, gnawer, "gnawers still rise out in the open");
		});
	}

	@GameTest(skyAccess = true, maxTicks = 200)
	public void aGnawerFollowsOnlyAShortWayUnderRock(final GameTestHelper helper) {
		build(helper);
		final ServerPlayer under = player(helper, CAVE), out = player(helper, OPEN);
		final GraveGnawer g = gnawer(helper, OPEN, null);
		helper.succeedWhen(() -> {
			lit(helper);
			g.setLastOpen(helper.absolutePos(OPEN));
			check(helper, g.mayChase(under), "it follows a few blocks in from where it stood in the open");
			g.setLastOpen(helper.absolutePos(OPEN).offset(40, 0, 0));
			check(helper, !g.mayChase(under), "but not far under the rock");
			g.setTarget(under);
			check(helper, g.getTarget() != under, "and won't take a target down there");
			check(helper, g.mayChase(out), "anyone in the open is fair game");
			g.discard();
		});
	}

	/** (two made one after the other, so one of them is asked on even ticks and the other on odd ones) */
	@GameTest(skyAccess = true, maxTicks = 200)
	public void everyGnawerKeepsToItsLeader(final GameTestHelper helper) {
		build(helper);
		final ServerLevel level = helper.getLevel();
		final GraveGnawer leader = CorpseEaters.GRAVE_GNAWER_LEADER.create(level, EntitySpawnReason.EVENT);
		check(helper, leader != null, "a leader should be made");
		// (held up out of their reach: further off than they keep to it)
		leader.setNoAi(true);
		leader.setNoGravity(true);
		final Vec3 high = Vec3.atBottomCenterOf(helper.absolutePos(OPEN.above(14)));
		leader.snapTo(high.x, high.y, high.z, 0.0F, 0.0F);
		leader.setPersistenceRequired();
		level.addFreshEntity(leader);
		final GraveGnawer[] pack = {gnawer(helper, OPEN, null), gnawer(helper, new BlockPos(6, 1, 4), null)};
		for (final GraveGnawer g : pack) {
			// (nobody of the tests beside this one is to draw them off)
			((MobAccessor)g).jaymoskingdoms$targets().removeAllGoals(goal -> true);
		}
		check(helper, (pack[0].getId() + pack[1].getId()) % 2 != 0, "one with an even id and one with an odd");
		final boolean[] kept = new boolean[2];
		helper.onEachTick(() -> {
			for (int i = 0; i < 2; i++) {
				kept[i] |= ((MobAccessor)pack[i]).jaymoskingdoms$goals().getAvailableGoals().stream()
					.anyMatch(g -> g.isRunning() && g.getGoal() instanceof GraveGnawer.KeepToLeader);
			}
		});
		helper.succeedWhen(() -> {
			check(helper, kept[0] && kept[1], "both make for their leader: %s, %s (gone: %s, %s, %s)", kept[0], kept[1], leader.getRemovalReason(), pack[0].getRemovalReason(), pack[1].getRemovalReason());
			leader.discard();
			pack[0].discard();
			pack[1].discard();
		});
	}

	@GameTest(skyAccess = true, maxTicks = 200)
	public void aCatacombsGnawerTakesNoSurfaceHive(final GameTestHelper helper) {
		build(helper);
		final ServerPlayer out = player(helper, OPEN);
		helper.succeedWhen(() -> {
			lit(helper);
			final ServerLevel level = helper.getLevel();
			final BlockPos open = helper.absolutePos(OPEN);
			if (!level.getBlockState(open).is(CorpseEaters.CORPSE_NEST)) {
				level.setBlockAndUpdate(open, CorpseEaters.CORPSE_NEST.defaultBlockState());
			}
			final GraveGnawer wild = gnawer(helper, new BlockPos(6, 1, 4), null);
			final GraveGnawer kept = gnawer(helper, new BlockPos(6, 1, 4), open.offset(300, -40, 300));
			try {
				check(helper, open.equals(wild.nest()), "a gnawer near a hive takes it: %s", wild.nest());
				check(helper, kept.nest() == null, "a catacomb's gnawer takes none: %s", kept.nest());
				check(helper, !kept.mayChase(out), "and won't chase anyone out of its catacomb");
			} finally {
				wild.discard();
				kept.discard();
			}
			level.setBlockAndUpdate(open, Blocks.AIR.defaultBlockState());
		});
	}
}
