package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.zfighter.SpaceFlight;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;

/** The Farwatch: who's left, who comes after, and what those at a falling world do to it. */
public final class FarwatchTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theDeadAreFollowed(final GameTestHelper helper) {
		final Farwatch.Roll fallen = Farwatch.Roll.FULL.fell(Farwatch.Who.SERRAT, 100L);
		check(helper, fallen.gone(Farwatch.Who.SERRAT) && !fallen.gone(Farwatch.Who.ONDRIC), "only Serrat should be gone");
		final Farwatch.Roll after = fallen.spend(Farwatch.Who.SERRAT).heir(Farwatch.Who.SERRAT);
		check(helper, !after.gone(Farwatch.Who.SERRAT) && after.holder(Farwatch.Who.SERRAT) == 1, "somebody new should have the place");
		check(helper, after.spent().isEmpty(), "whoever comes after has spent nothing");
		helper.succeed();
	}

	@GameTest
	public void theirGiftsAreReal(final GameTestHelper helper) {
		for (final Farwatch.Who who : Farwatch.Who.values()) {
			check(helper, who.gift == null || Gifted.giftable().contains(who.gift), "%s should have a gift anyone can be given, not %s", who, who.gift);
			check(helper, Farwatch.Who.byKey(who.key()) == who, "%s should be found by name", who);
		}
		helper.succeed();
	}

	@GameTest
	public void slowHoldAndWindItBack(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final Farwatch.Roll was = Farwatch.roll(server);
		try {
			Farwatch.set(server, Farwatch.Roll.FULL);
			FarwatchMeetings.come(server, SpaceFlight.HOME, java.util.List.of("dunna", "ondric", "oskar"));
			check(helper, FarwatchMeetings.pace(server, com.jaymospowers.power.zfighter.ZFighterSpace.GLACIA, 0.6F, 20) == 1.0, "the other one falling shouldn't be slowed by them");
			final double slowed = FarwatchMeetings.pace(server, SpaceFlight.HOME, 0.6F, 20);
			check(helper, slowed > 0.8 && slowed < 0.9, "Dunna should slow it, to %s", slowed);
			check(helper, FarwatchMeetings.woundBack(server, SpaceFlight.HOME, 0.8F) > 0.0, "Oskar should wind it back when it's near");
			check(helper, FarwatchMeetings.woundBack(server, SpaceFlight.HOME, 0.8F) == 0.0, "but only once");
			check(helper, FarwatchMeetings.pace(server, SpaceFlight.HOME, 0.95F, 20) == 0.0 && FarwatchMeetings.pace(server, SpaceFlight.HOME, 0.95F, 20) == 0.0, "Ondric should hold it");
			check(helper, !Farwatch.roll(server).gone(Farwatch.Who.ONDRIC), "the first time shouldn't kill him");
		} finally {
			server.overworld().removeAttached(FarwatchMeetings.FALL);
			Farwatch.set(server, was);
		}
		helper.succeed();
	}

	@GameTest
	public void eachLooksForTheirOwn(final GameTestHelper helper) {
		final FarwatchJoining.Work blow = new FarwatchJoining.Work(0.1F, 0.0F, 0, 0, 0, false), push = new FarwatchJoining.Work(0.02F, 0.3F, 0, 0, 0, false),
			saves = new FarwatchJoining.Work(0.0F, 0.0F, 3, 2, 0, false);
		check(helper, FarwatchJoining.won(Farwatch.Who.KARROW, blow, false) && !FarwatchJoining.won(Farwatch.Who.KARROW, push, false), "Karrow should want one great blow");
		check(helper, FarwatchJoining.won(Farwatch.Who.TOBIN, saves, false) && !FarwatchJoining.won(Farwatch.Who.TOBIN, blow, false), "Tobin should want somebody saved");
		check(helper, FarwatchJoining.won(Farwatch.Who.VESNA, push, true) && !FarwatchJoining.won(Farwatch.Who.VESNA, push, false), "Vesna should want it pushed away whole");
		check(helper, FarwatchJoining.won(Farwatch.Who.BRYONY, push, true) && !FarwatchJoining.won(Farwatch.Who.BRYONY, push, false), "Bryony should want it pushed away with its soil on");
		check(helper, FarwatchJoining.won(Farwatch.Who.CAEL, saves, false) && !FarwatchJoining.won(Farwatch.Who.CAEL, push, true), "Cael should want somebody saved");
		for (final Farwatch.Who who : Farwatch.Who.values()) {
			check(helper, !FarwatchJoining.won(who, FarwatchJoining.Work.NONE, true), "%s shouldn't speak for somebody who did nothing", who);
		}
		helper.succeed();
	}

	@GameTest
	public void theTokenHumsBeforeAWorldFalls(final GameTestHelper helper) {
		check(helper, StarIronToken.hums(10 * 24000, false) == 0, "ten days off it should be quiet");
		final int early = StarIronToken.hums(60000, false), late = StarIronToken.hums(2000, false);
		check(helper, late >= 20 && early > late, "it should hum faster as it comes: %s, then %s", early, late);
		helper.succeed();
	}

	/** The Patrol's floor under the hall: a way down to it, open doors to every room, eight bunks, a window, and bars on the cells. */
	@GameTest(maxTicks = 200)
	public void thePatrolLivesUnderTheHall(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerLevel level = helper.getLevel();
		final net.minecraft.core.BlockPos c = helper.absolutePos(net.minecraft.core.BlockPos.ZERO).atY(level.getMaxY() - 40);
		FarwatchStation.raise(level, c);
		PatrolQuarters.raise(level, c);
		try {
			int beds = 0, bars = 0, glass = 0;
			for (final net.minecraft.core.BlockPos at : net.minecraft.core.BlockPos.betweenClosed(c.offset(-14, PatrolQuarters.LOW, -14), c.offset(14, PatrolQuarters.TOP, 14))) {
				final net.minecraft.world.level.block.state.BlockState state = level.getBlockState(at);
				beds += state.is(net.minecraft.tags.BlockTags.BEDS) ? 1 : 0;
				bars += state.is(net.minecraft.world.level.block.Blocks.IRON_BARS) ? 1 : 0;
				glass += state.is(net.minecraft.world.level.block.Blocks.GLASS) ? 1 : 0;
			}
			check(helper, beds == 16 && bars > 40 && glass == 15, "eight bunks, bars and a window, not %s, %s and %s", beds, bars, glass);
			// (down the stair, through the duty room and the canteen to each room: somebody can walk it, two blocks high all the way)
			final java.util.Set<net.minecraft.core.BlockPos> been = new java.util.HashSet<>();
			final java.util.ArrayDeque<net.minecraft.core.BlockPos> left = new java.util.ArrayDeque<>(java.util.List.of(c.offset(-8, FarwatchStation.FLOOR + 1, -9)));
			while (!left.isEmpty()) {
				final net.minecraft.core.BlockPos at = left.poll();
				if (!been.add(at)) {
					continue;
				}
				for (final net.minecraft.core.Direction way : net.minecraft.core.Direction.Plane.HORIZONTAL) {
					for (int y = -1; y <= 1; y++) {
						final net.minecraft.core.BlockPos to = at.relative(way).above(y);
						if (Math.abs(to.getX() - c.getX()) <= 14 && Math.abs(to.getZ() - c.getZ()) <= 14 && level.getBlockState(to).getCollisionShape(level, to).isEmpty()
							&& level.getBlockState(to.above()).getCollisionShape(level, to.above()).isEmpty() && !level.getBlockState(to.below()).getCollisionShape(level, to.below()).isEmpty()) {
							left.add(to);
						}
					}
				}
			}
			for (int i = 0; i < 4; i++) {
				check(helper, been.contains(net.minecraft.core.BlockPos.containing(PatrolQuarters.bunk(c, i))), "nobody can walk to bunk %s", i);
				check(helper, !been.contains(net.minecraft.core.BlockPos.containing(PatrolQuarters.cell(c, i))), "cell %s isn't shut", i);
			}
			check(helper, been.contains(net.minecraft.core.BlockPos.containing(PatrolQuarters.aisle(c))), "nobody can stand in the middle of the bunks");
			for (final com.jaymospowers.power.zfighter.PatrolPost.Post post : PatrolQuarters.posts(c)) {
				check(helper, level.getBlockState(net.minecraft.core.BlockPos.containing(post.at())).getCollisionShape(level, net.minecraft.core.BlockPos.containing(post.at())).isEmpty(), "%s is in a wall", post.key());
			}
			check(helper, been.contains(net.minecraft.core.BlockPos.containing(PatrolQuarters.posts(c).get(3).at())), "nobody can walk to the board");
		} finally {
			for (final net.minecraft.core.BlockPos at : net.minecraft.core.BlockPos.betweenClosed(c.offset(-26, -16, -26), c.offset(26, 16, 26))) {
				if (!level.getBlockState(at).isAir()) {
					level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
				}
			}
		}
		helper.succeed();
	}

	/** A blow with the Patrol's baton stuns, and then it needs a moment. */
	@GameTest
	public void theBatonStuns(final GameTestHelper helper) {
		final net.minecraft.world.item.Item baton = net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(com.jaymospowers.JaymosPowers.id("patrol_baton"));
		final net.minecraft.world.entity.Mob one = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.HUSK, new net.minecraft.core.BlockPos(1, 2, 1)),
			two = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityTypes.HUSK, new net.minecraft.core.BlockPos(3, 2, 3));
		final net.minecraft.server.level.ServerPlayer player = net.fabricmc.fabric.api.entity.FakePlayer.get(helper.getLevel(),
			new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Baton"));
		final net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(baton);
		baton.hurtEnemy(stack, one, player);
		check(helper, com.jaymospowers.power.darktide.DarktideStatus.stunned(one), "the first blow should stun");
		baton.hurtEnemy(stack, two, player);
		check(helper, !com.jaymospowers.power.darktide.DarktideStatus.stunned(two), "the second should find it still charging");
		helper.succeed();
	}

	/** There are {@code many} seats and lamps in the station at {@code c}. */
	private static void placed(final GameTestHelper helper, final net.minecraft.server.level.ServerLevel level, final net.minecraft.core.BlockPos c, final int many) {
		int lamps = 0, seats = 0;
		for (final net.minecraft.core.BlockPos at : net.minecraft.core.BlockPos.betweenClosed(c.offset(-15, -2, -15), c.offset(15, 1, 15))) {
			lamps += at.getY() == c.getY() + 1 && level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.SHROOMLIGHT) ? 1 : 0;
			seats += level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.DEEPSLATE_TILE_STAIRS) ? 1 : 0;
		}
		check(helper, lamps == many && seats == many, "there should be a seat and a lamp for each of %s, not %s and %s", many, seats, lamps);
	}

	@GameTest(maxTicks = 200)
	public void theStationStands(final GameTestHelper helper) {
		// (high over the test world: deep space isn't there on this server)
		final net.minecraft.server.level.ServerLevel level = helper.getLevel();
		final net.minecraft.core.BlockPos c = helper.absolutePos(net.minecraft.core.BlockPos.ZERO).atY(level.getMaxY() - 40);
		FarwatchStation.raise(level, c);
		try {
			check(helper, level.getBlockState(c.offset(0, -4, 6)).isSolidRender(), "the hall should have rock under its floor");
			check(helper, level.getBlockState(c.offset(0, 0, -16)).isAir() && level.getBlockState(c.offset(0, 0, -10)).isAir(), "the doorway should be open");
			final int all = Farwatch.Who.values().length;
			placed(helper, level, c, all);
			// (one raised when there were fourteen of them, with something of a player's where a new pillar would go, under its lamp)
			FarwatchStation.reset(level, c, all, 14);
			placed(helper, level, c, 14);
			final net.minecraft.core.BlockPos theirs = c.offset(-12, 0, 2);
			check(helper, level.getBlockState(theirs).isAir(), "nothing should be there with fourteen places");
			level.setBlockAndUpdate(theirs, net.minecraft.world.level.block.Blocks.GOLD_BLOCK.defaultBlockState());
			FarwatchStation.reset(level, c, 14, all);
			placed(helper, level, c, all);
			check(helper, level.getBlockState(theirs).is(net.minecraft.world.level.block.Blocks.GOLD_BLOCK), "what a player put there should stay");
		} finally {
			for (final net.minecraft.core.BlockPos at : net.minecraft.core.BlockPos.betweenClosed(c.offset(-26, -16, -26), c.offset(26, 16, 26))) {
				if (!level.getBlockState(at).isAir()) {
					level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
				}
			}
		}
		helper.succeed();
	}
}
