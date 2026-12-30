package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan;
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

	/** What stands in somebody's way in the hold: 0 nothing, 1 a whole block, 2 half of one, 3 more than one. */
	private static int height(final HoldPlan plan, final int x, final int y, final int z) {
		final HoldPlan.Stuff stuff = plan.at(x, y, z);
		return switch (stuff) {
			case AIR, CANDLE, FLOWER, CHAIN, HANGING, LANTERN, MAT, BOARD_N, BOARD_E, BOARD_S, BOARD_W -> 0;
			case RAIL, BARS -> 3;
			case STEP, SEAT_N, SEAT_E, SEAT_S, SEAT_W, STAIR_N, STAIR_E, STAIR_S, STAIR_W, HEAD_N, HEAD_E, HEAD_S, HEAD_W, FOOT_N, FOOT_E, FOOT_S, FOOT_W -> 2;
			default -> 1;
		};
	}

	private static boolean stands(final HoldPlan plan, final int x, final int y, final int z) {
		return height(plan, x, y + 1, z) == 0 && (height(plan, x, y, z) == 2 ? height(plan, x, y + 2, z) == 0 : height(plan, x, y, z) == 0 && height(plan, x, y - 1, z) == 1);
	}

	private static boolean stair(final HoldPlan plan, final int x, final int y, final int z) {
		return plan.at(x, y, z).name().startsWith("STAIR") || plan.at(x, y - 1, z).name().startsWith("STAIR");
	}

	/** Everybody's place in the hold can be walked to from the bay without a jump, but for the cells, which are shut. */
	@GameTest(maxTicks = 400)
	public void theHoldCanBeWalked(final GameTestHelper helper) {
		final HoldPlan plan = HoldPlan.of(Farwatch.Who.values().length);
		final java.util.Set<net.minecraft.core.BlockPos> been = new java.util.HashSet<>();
		final java.util.ArrayDeque<net.minecraft.core.BlockPos> left = new java.util.ArrayDeque<>(java.util.List.of(at(HoldPlan.door())));
		been.add(left.peek());
		while (!left.isEmpty()) {
			final net.minecraft.core.BlockPos from = left.poll();
			final int low = from.getY() * 2 + (height(plan, from.getX(), from.getY(), from.getZ()) == 2 ? 1 : 0);
			for (final net.minecraft.core.Direction way : net.minecraft.core.Direction.Plane.HORIZONTAL) {
				for (int up = -1; up <= 1; up++) {
					final net.minecraft.core.BlockPos to = from.relative(way).above(up);
					if (been.contains(to) || !stands(plan, to.getX(), to.getY(), to.getZ())) {
						continue;
					}
					final int climb = to.getY() * 2 + (height(plan, to.getX(), to.getY(), to.getZ()) == 2 ? 1 : 0) - low;
					if (climb > 2 || climb > 1 && !stair(plan, to.getX(), to.getY(), to.getZ()) && !stair(plan, from.getX(), from.getY(), from.getZ()) || climb < -3) {
						continue;
					}
					been.add(to);
					left.add(to);
				}
			}
		}
		final java.util.Map<String, HoldPlan.Spot> spots = new java.util.LinkedHashMap<>();
		for (final Farwatch.Who who : Farwatch.Who.values()) {
			spots.put(who.key(), FarwatchStation.spot(who));
		}
		PatrolQuarters.posts().forEach(post -> spots.put(post.key(), new HoldPlan.Spot(post.at().x, post.at().y - com.jaymospowers.power.zfighter.farwatch.hold.HoldLand.BASE, post.at().z, post.yaw())));
		for (int i = 0; i < 4; i++) {
			spots.put("bunk " + i, HoldPlan.bunk(i));
			spots.put("own room " + i, HoldPlan.own(i));
			spots.put("pad " + i, HoldPlan.pad(i));
		}
		for (int i = 0; i < HoldPlan.DOORS_SIDE * 2; i++) {
			spots.put("door " + i, HoldPlan.way(i));
		}
		spots.forEach((name, spot) -> check(helper, been.contains(at(spot)), "nobody can walk to %s, at %s", name, at(spot)));
		for (int i = 0; i < HoldPlan.cells(); i++) {
			check(helper, !been.contains(at(HoldPlan.cell(i))), "cell %s isn't shut", i);
			check(helper, stands(plan, at(HoldPlan.cell(i)).getX(), at(HoldPlan.cell(i)).getY(), at(HoldPlan.cell(i)).getZ()), "nobody can stand in cell %s", i);
		}
		helper.succeed();
	}

	private static net.minecraft.core.BlockPos at(final HoldPlan.Spot spot) {
		return net.minecraft.core.BlockPos.containing(spot.x(), spot.y(), spot.z());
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

	/** There are {@code many} seats and lamps round the table at {@code c}. */
	private static void placed(final GameTestHelper helper, final net.minecraft.server.level.ServerLevel level, final net.minecraft.core.BlockPos c, final int many) {
		int lamps = 0, seats = 0;
		for (final net.minecraft.core.BlockPos at : net.minecraft.core.BlockPos.betweenClosed(c.offset(-13, 1, -13), c.offset(13, HoldPlan.LAMP_UP, 13))) {
			lamps += level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.SHROOMLIGHT) ? 1 : 0;
			seats += level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.DARK_OAK_STAIRS) ? 1 : 0;
		}
		check(helper, lamps == many && seats == many, "there should be a seat and a lamp for each of %s, not %s and %s", many, seats, lamps);
	}

	/** Somebody new gets a place at the table, and what a player has put by it stays; and what was in a chest in the old rock is kept. */
	@GameTest(maxTicks = 200)
	public void thereIsAPlaceForEverybody(final GameTestHelper helper) {
		// (high over the test world: the hold isn't there on this server)
		final net.minecraft.server.level.ServerLevel level = helper.getLevel();
		final net.minecraft.core.BlockPos c = helper.absolutePos(net.minecraft.core.BlockPos.ZERO).atY(level.getMaxY() - 40);
		final int all = Farwatch.Who.values().length;
		final HoldPlan was = HoldPlan.of(all - 2), is = HoldPlan.of(all);
		try {
			for (int x = -13; x <= 13; x++) {
				for (int z = -13; z <= 13; z++) {
					for (int y = 0; y <= HoldPlan.LAMP_UP; y++) {
						level.setBlock(c.offset(x, y, z), com.jaymospowers.power.zfighter.farwatch.hold.HoldLand.state(was, x, y, z), net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
					}
				}
			}
			placed(helper, level, c, all - 2);
			final int[] lamp = HoldPlan.lamp(1, all);
			final net.minecraft.core.BlockPos theirs = c.offset(lamp[0], 1, lamp[1]);
			check(helper, level.getBlockState(theirs).isAir(), "nothing should be at %s yet", theirs);
			level.setBlockAndUpdate(theirs, net.minecraft.world.level.block.Blocks.GOLD_BLOCK.defaultBlockState());
			FarwatchStation.reset(level, c, was, is);
			placed(helper, level, c, all);
			check(helper, level.getBlockState(theirs).is(net.minecraft.world.level.block.Blocks.GOLD_BLOCK), "what a player put there should stay");
			level.setBlockAndUpdate(theirs, net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState());
			((net.minecraft.world.Container) level.getBlockEntity(theirs)).setItem(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 5));
			final java.util.List<net.minecraft.world.item.ItemStack> left = new java.util.ArrayList<>();
			OldRock.clear(level, c, 1, left);
			check(helper, left.size() == 1 && left.get(0).is(net.minecraft.world.item.Items.DIAMOND) && left.get(0).getCount() == 5 && level.getBlockState(theirs).isAir(), "the old rock's chest should be emptied, not %s", left);
		} finally {
			for (final net.minecraft.core.BlockPos at : net.minecraft.core.BlockPos.betweenClosed(c.offset(-13, 0, -13), c.offset(13, HoldPlan.LAMP_UP, 13))) {
				level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
			}
		}
		helper.succeed();
	}
}
