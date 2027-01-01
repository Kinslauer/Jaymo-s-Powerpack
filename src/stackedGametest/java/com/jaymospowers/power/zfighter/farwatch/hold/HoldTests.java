package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.JaymosPowers;
import com.mojang.authlib.GameProfile;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan.Spot;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan.Stuff;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodModules;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import com.jaymospowers.power.zfighter.PatrolLaw;
import com.jaymospowers.power.zfighter.PatrolSquad;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The Farwatch's hold, whose world only a server with every dimension of ours has. */
public final class HoldTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Every kind of stuff has a block of its own, all of it is laid, and what it cost. */
	@GameTest(maxTicks = 400)
	public void theHoldStands(final GameTestHelper helper) {
		final ServerLevel hold = helper.getLevel().getServer().getLevel(FarwatchHold.LEVEL);
		check(helper, hold != null, "its world should be there");
		final long began = System.nanoTime();
		final HoldPlan plan = HoldLand.plan();
		final long drawn = System.nanoTime();
		int chunks = 0;
		for (int x = -HoldPlan.X >> 4; x <= HoldPlan.X >> 4; x++) {
			for (int z = -HoldPlan.Z >> 4; z <= HoldPlan.Z >> 4; z++) {
				hold.getChunk(x, z);
				chunks++;
			}
		}
		JaymosPowers.LOGGER.info("The Farwatch's hold: drawn in {} ms, {} chunks laid in {} ms", (drawn - began) / 1000000, chunks, (System.nanoTime() - drawn) / 1000000);
		final Map<Stuff, BlockPos> one = new LinkedHashMap<>();
		int wrong = 0;
		for (int y = HoldPlan.LOW; y <= HoldPlan.HIGH; y += 3) {
			for (int z = -HoldPlan.Z; z <= HoldPlan.Z; z++) {
				for (int x = -HoldPlan.X; x <= HoldPlan.X; x += 2) {
					final Stuff stuff = plan.at(x, y, z);
					if (stuff != Stuff.AIR) {
						one.putIfAbsent(stuff, FarwatchHold.pos(x, y, z));
						wrong += hold.getBlockState(FarwatchHold.pos(x, y, z)) == HoldLand.state(plan, x, y, z) ? 0 : 1;
					}
				}
			}
		}
		check(helper, wrong == 0, "%s blocks aren't what the plan says", wrong);
		one.forEach((stuff, at) -> check(helper, !hold.getBlockState(at).isAir(), "%s has no block (at %s)", stuff, at));
		final BlockState core = hold.getBlockState(FarwatchHold.pos(0, 1, 0));
		check(helper, core == HoldLand.state(plan, 0, 1, 0), "the core should be in the middle of the table, there's %s", core);
		check(helper, hold.getBlockEntity(FarwatchHold.pos(0, HoldPlan.GARDEN_FLOOR + 1, HoldPlan.GARDEN_Z)) != null && hold.getBlockState(FarwatchHold.pos(0, HoldPlan.GARDEN_FLOOR + 1, HoldPlan.GARDEN_Z)).is(Blocks.BELL),
			"the garden's bell should be whole");
		helper.succeed();
	}

	/** Everywhere somebody is put has a floor, room to stand, and light. */
	@GameTest(maxTicks = 400)
	public void everyPlaceCanBeStoodIn(final GameTestHelper helper) {
		final ServerLevel hold = helper.getLevel().getServer().getLevel(FarwatchHold.LEVEL);
		check(helper, hold != null, "its world should be there");
		final Map<String, Spot> spots = new LinkedHashMap<>();
		spots.put("the door", HoldPlan.door());
		spots.put("the bunks", HoldPlan.bunks());
		for (int i = 0; i < 4; i++) {
			spots.put("pad " + i, HoldPlan.pad(i));
			spots.put("bunk " + i, HoldPlan.bunk(i));
			spots.put("own room " + i, HoldPlan.own(i));
		}
		for (int i = 0; i < HoldPlan.DOORS_SIDE * 2; i++) {
			spots.put("way " + i, HoldPlan.way(i));
		}
		for (int i = 0; i < HoldPlan.cells(); i++) {
			spots.put("cell " + i, HoldPlan.cell(i));
		}
		spots.forEach((name, spot) -> {
			final BlockPos at = BlockPos.containing(FarwatchHold.at(spot));
			hold.getChunkAt(at);
			check(helper, hold.getBlockState(at.below()).isFaceSturdy(hold, at.below(), net.minecraft.core.Direction.UP), "%s has no floor at %s", name, at);
			check(helper, hold.getBlockState(at).getCollisionShape(hold, at).isEmpty() && hold.getBlockState(at.above()).getCollisionShape(hold, at.above()).isEmpty(), "%s has no room at %s", name, at);
		});
		helper.runAfterDelay(60, () -> {
			spots.forEach((name, spot) -> {
				final BlockPos at = BlockPos.containing(FarwatchHold.at(spot));
				hold.getChunkAt(at);
				check(helper, hold.getBrightness(LightLayer.BLOCK, at) > 0, "%s is dark, at %s", name, at);
			});
			helper.succeed();
		});
	}

	/** A pod with a Waydial drive finds the fold, another doesn't; one flown in stands on a pad in the bay, and the next on another. */
	@GameTest(maxTicks = 400)
	public void aDriveFliesIntoTheFold(final GameTestHelper helper) {
		final ServerLevel space = helper.getLevel().getServer().getLevel(SpaceFlight.DEEP_SPACE), hold = helper.getLevel().getServer().getLevel(FarwatchHold.LEVEL);
		check(helper, space != null && hold != null, "both worlds should be there");
		check(helper, Fold.into(Fold.AT.add(-200.0, 0.0, 0.0), new Vec3(300.0, 0.0, 0.0)) && !Fold.into(Fold.AT.add(-200.0, 60.0, 0.0), new Vec3(300.0, 0.0, 0.0)), "it's gone into by flying through its mouth");
		final Vec3 out = Fold.out(Vec3.ZERO, 30.0);
		check(helper, !Fold.into(out, Vec3.ZERO.subtract(out).normalize().scale(20.0)), "and out of it isn't into it again");
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final int bit = 1 << SpacePlaces.FOLD;
		SpacePlaces.know(player, SpacePlaces.FOLD);
		check(helper, SpacePlaces.at(SpacePlaces.COURSE + SpacePlaces.FOLD).kind() == SpacePlaces.Kind.FOLD, "it should be the last of the places");
		check(helper, (SpacePlaces.known(player) & bit) == 0 && (SpacePlaces.known(player, true) & bit) != 0, "only a drive should show it");
		final boolean[] in = {false};
		helper.onEachTick(() -> {
			// (as a ship drawing near does, so the pads are awake)
			Fold.near(helper.getLevel().getServer(), out);
			if (!in[0] && IntStream.range(0, 4).allMatch(i -> hold.areEntitiesLoaded(ChunkPos.pack(BlockPos.containing(FarwatchHold.at(HoldPlan.pad(i))))))) {
				in[0] = true;
				space.getChunkAt(BlockPos.containing(out));
				final Set<BlockPos> stood = new HashSet<>();
				for (int i = 0; i < 2; i++) {
					final PodEntity pod = PodEntity.spawn(space, out, true, 5);
					check(helper, PodModules.fit(pod, PodModules.Kind.WAYDIAL_DRIVE) && PodModules.has(pod, PodModules.Kind.WAYDIAL_DRIVE), "a drive should fit a pod");
					check(helper, Fold.dock(helper.getLevel().getServer(), pod, null, i == 0 ? List.of(player) : List.of()), "it should go in");
				}
				check(helper, player.level() == hold && player.position().distanceTo(FarwatchHold.at(HoldPlan.pad(0))) < 6.0, "the pilot should be in the bay, not at %s", player.position());
				final List<PodEntity> pods = hold.getEntitiesOfClass(PodEntity.class, new AABB(BlockPos.containing(FarwatchHold.at(HoldPlan.pad(0)))).inflate(60.0));
				pods.forEach(pod -> {
					stood.add(pod.blockPosition());
					check(helper, PodModules.has(pod, PodModules.Kind.WAYDIAL_DRIVE) && pod.fuel() == 5, "it should come in as it was");
				});
				check(helper, stood.size() == 2, "two pods should be on two pads, not %s", stood);
				check(helper, ZFighterSpace.liftCost(pods.get(0), FarwatchHold.LEVEL) == 0, "there's nothing to lift against in there");
				pods.forEach(PodEntity::discard);
				gone(helper, player);
				helper.succeed();
			}
		});
	}

	/** From the front desk there's a way to everywhere it'll show you to, by the lifts and by the stairs alone, with no step higher than a stair. */
	@GameTest(maxTicks = 400)
	public void theLightFindsItsWay(final GameTestHelper helper) {
		final HoldPlan plan = HoldLand.plan();
		final Spot desk = new Spot(0.5, 1.0, HoldPlan.HALL_FRONT + 6.5, 0.0F);
		final long began = System.nanoTime();
		for (final HoldWays.Place place : HoldWays.Place.values()) {
			for (final boolean lifts : new boolean[] {true, false}) {
				final List<HoldWays.Step> way = HoldWays.way(plan, desk, place.spot(), lifts);
				check(helper, !way.isEmpty() && way.getLast().off(place.spot().x(), place.spot().y(), place.spot().z()) < 4.0, "there's no way to %s (%s lifts)", place, lifts ? "with" : "without");
				int rides = 0;
				for (int i = 1; i < way.size(); i++) {
					final double up = Math.abs(way.get(i).y() - way.get(i - 1).y());
					rides += up > 1.0 ? 1 : 0;
				}
				check(helper, rides <= (lifts ? 1 : 0), "the way to %s has %s rides on it", place, rides);
			}
		}
		JaymosPowers.LOGGER.info("The Farwatch's hold: {} ways found in {} ms", HoldWays.Place.values().length * 2, (System.nanoTime() - began) / 1000000);
		helper.succeed();
	}

	/** Every round door's glass is its own door's, a gate has room to stand in front of each, and both lifts stop on every floor. */
	@GameTest(maxTicks = 400)
	public void theDoorsAndTheLiftsWork(final GameTestHelper helper) {
		final ServerLevel hold = helper.getLevel().getServer().getLevel(FarwatchHold.LEVEL);
		for (int i = 0; i < HoldDoors.MANY; i++) {
			final com.jaymospowers.power.arsenal.ArsenalStanding.End end = HoldDoors.end(i);
			hold.getChunkAt(BlockPos.containing(end.pos()));
			final Vec3 behind = end.normal().scale(-2.3);
			BlockPos glass = BlockPos.containing(end.pos().add(behind).add(0.0, 4.0, 0.0));
			check(helper, HoldDoors.door(hold, glass) == i, "the glass at %s should be door %s's, not %s's (it's %s)", glass, i, HoldDoors.door(hold, glass), hold.getBlockState(glass));
			check(helper, hold.noCollision(AABB.ofSize(end.pos().add(0.0, 1.0, 0.0), 0.6, 1.8, 0.6)), "there's no room for a gate at door %s", i);
		}
		final int[] floors = HoldPlan.floors();
		for (int lift = 0; lift < 2; lift++) {
			for (int floor = 0; floor < floors.length; floor++) {
				final Vec3 in = FarwatchHold.at(HoldWays.booth(lift, floors[floor]));
				final int[] booth = HoldLift.booth(in);
				check(helper, booth != null && booth[0] == lift && booth[1] == floor, "lift %s doesn't know floor %s", lift, floor);
				hold.getChunkAt(BlockPos.containing(in));
				check(helper, hold.noCollision(AABB.ofSize(in.add(0.0, 1.0, 0.0), 2.6, 1.8, 2.6)), "lift %s has no room on floor %s", lift, floor);
			}
		}
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		FarwatchHold.put(player, HoldWays.booth(0, floors[7]));
		HoldLift.go(player, 0);
		helper.runAfterDelay(40, () -> {
			check(helper, Math.abs(player.getY() - HoldLand.BASE - floors[floors.length - 1] - 1.0) < 1.0, "the lift should have gone up to the keep, not to %s", player.position());
			gone(helper, player);
			helper.succeed();
		});
	}

	/** Everyone who works there has a seat or a floor under them, and every round comes back to where it began. */
	@GameTest(maxTicks = 400)
	public void everyoneThereHasAPlace(final GameTestHelper helper) {
		final HoldPlan plan = HoldLand.plan();
		check(helper, HoldPosts.posts().size() > HoldCrowd.MOST, "there should be more of them than are ever seen at once, not %s", HoldPosts.posts().size());
		for (final HoldPosts.Post post : HoldPosts.posts()) {
			final int x = (int) Math.floor(post.at().x()), y = (int) post.at().y(), z = (int) Math.floor(post.at().z());
			if (post.doing() == HoldPosts.Doing.SITS) {
				check(helper, plan.at(x, y, z).name().startsWith("SEAT"), "there's no seat for %s", post);
			} else {
				check(helper, HoldWays.stands(plan, x, y, z), "%s can't stand there", post);
			}
			for (int i = 0; i < post.round().size(); i++) {
				check(helper, !HoldWays.way(plan, post.round().get(i), post.round().get((i + 1) % post.round().size()), false).isEmpty(), "%s can't get on from stop %s", post, i);
			}
		}
		helper.succeed();
	}

	/** Every world of ours has a lamp of its own in the Well, with room to stand in front of it, and one that's lost has its lamp put out. */
	@GameTest(maxTicks = 400)
	public void everyWorldHasItsLamp(final GameTestHelper helper) {
		final HoldPlan plan = HoldLand.plan();
		final List<int[]> niches = plan.niches();
		check(helper, niches.size() > HoldLamps.WORLDS.length, "there should be more lamps than worlds of ours: %s", niches.size());
		final ServerLevel hold = helper.getLevel().getServer().getLevel(FarwatchHold.LEVEL);
		for (int i = 0; i < HoldLamps.WORLDS.length; i++) {
			final int[] niche = niches.get(i);
			final Spot by = HoldPlan.before(niche);
			check(helper, HoldLamps.lamp(HoldLamps.WORLDS[i]) == i, "world %s should know its lamp", HoldLamps.WORLDS[i]);
			check(helper, HoldWays.stands(plan, (int) Math.floor(by.x()), (int) by.y(), (int) Math.floor(by.z())), "nobody can stand by lamp %s, at %s", i, by);
			final BlockPos at = FarwatchHold.pos(niche[0], niche[1], niche[2]);
			hold.getChunkAt(at);
			check(helper, HoldLamps.is(hold, at), "lamp %s isn't one: %s at %s", i, hold.getBlockState(at), at);
		}
		check(helper, HoldLamps.out(helper.getLevel().getServer()) == com.jaymospowers.power.zfighter.incursion.Incursion.NONE, "none should be out");
		helper.succeed();
	}

	/** The finds desk pays by the piece and only so much a day, a warrant can be paid off, and the watch lends whoever asks one of the Patrol for a day. */
	@GameTest(maxTicks = 400)
	public void theDesksDoWhatTheySay(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		check(helper, HoldDesks.each(item("moon_rock")) == HoldDesks.FIND && HoldDesks.each(item("fallen_star")) == HoldDesks.RARE_FIND && HoldDesks.each(new ItemStack(Items.STONE)) == 0L,
			"rock from the moon is a find, a fallen star's a rare one, and stone's neither");
		check(helper, HoldDesks.left(player) == HoldDesks.DAILY, "nothing has been paid yet");
		final long today = player.level().getServer().overworld().getGameTime() / 24000L;
		player.setAttached(HoldDesks.PAID, new HoldDesks.Paid(today, HoldDesks.DAILY));
		check(helper, HoldDesks.left(player) == 0L, "that was all of it for today");
		player.setAttached(HoldDesks.PAID, new HoldDesks.Paid(today - 1L, HoldDesks.DAILY));
		check(helper, HoldDesks.left(player) == HoldDesks.DAILY, "and yesterday's doesn't count");
		check(helper, !HoldDesks.past(player, item("moon_rock")), "nothing was brought from a day gone by");
		PatrolLaw.writes(player);
		PatrolLaw.writes(player);
		check(helper, PatrolLaw.fine(player, HoldDesks.CRIME) == 2L * HoldDesks.CRIME, "two crimes should be two fines, not %s", PatrolLaw.fine(player, HoldDesks.CRIME));
		check(helper, !PatrolSquad.lend(player), "nobody's lent to somebody wanted");
		PatrolLaw.settles(player);
		check(helper, PatrolLaw.fine(player, HoldDesks.CRIME) == 0L, "it should be settled");
		check(helper, PatrolSquad.lend(player) && PatrolSquad.has(player) && !PatrolSquad.lend(player), "one should be lent, and only one");
		PatrolSquad.home(player);
		gone(helper, player);
		helper.succeed();
	}

	/** Whoever's called comes to where there's room to stand, has it in their file, and with nobody to hear it is sent home; and going before that is a warrant. */
	@GameTest(maxTicks = 700)
	public void theHearingRoomHearsYou(final GameTestHelper helper) {
		final ServerLevel hold = helper.getLevel().getServer().getLevel(FarwatchHold.LEVEL);
		hold.getChunkAt(BlockPos.containing(FarwatchHold.at(HoldHearing.STAND)));
		check(helper, hold.noCollision(AABB.ofSize(FarwatchHold.at(HoldHearing.STAND).add(0.0, 0.95, 0.0), 0.6, 1.8, 0.6)), "there should be room to stand there");
		check(helper, HoldHearing.letOff(0, 1) > HoldHearing.letOff(0, 3) && HoldHearing.letOff(5, 1) > HoldHearing.letOff(0, 1), "cases closed should help, and coming back shouldn't");
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Vec3 from = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.teleportTo(helper.getLevel(), from.x, from.y, from.z, Set.of(), 0.0F, 0.0F, true);
		HoldHearing.calls(player, 200);
		check(helper, FarwatchHold.inside(player) && player.hasAttached(HoldHearing.SUMMONS), "they should come to in the hearing room, not at %s", player.position());
		check(helper, HoldFile.of(player).heard() == 1, "and it should be in their file");
		player.teleportTo(helper.getLevel(), from.x, from.y, from.z, Set.of(), 0.0F, 0.0F, true);
		helper.runAfterDelay(30, () -> {
			check(helper, !player.hasAttached(HoldHearing.SUMMONS) && PatrolLaw.fine(player, HoldDesks.CRIME) == HoldDesks.CRIME, "leaving before it's done should be a warrant");
			PatrolLaw.settles(player);
			HoldHearing.calls(player, 200);
		});
		helper.runAfterDelay(500, () -> {
			// (no Kingdoms here, so nobody to read it out)
			check(helper, !player.hasAttached(HoldHearing.SUMMONS) && player.level() == helper.getLevel(), "with nobody to hear it they should be sent back");
			check(helper, PatrolLaw.fine(player, HoldDesks.CRIME) == 0L && HoldFile.of(player).heard() == 2, "with nothing against them");
			gone(helper, player);
			helper.succeed();
		});
	}

	/** Everyone who comes has a room with their name by it and frames on its wall; a blow on the training floor's only a touch; and whoever goes down is carried to a bed. */
	@GameTest(maxTicks = 700)
	public void theRoomsAreForYou(final GameTestHelper helper) {
		final ServerLevel hold = helper.getLevel().getServer().getLevel(FarwatchHold.LEVEL);
		for (int cx = -2; cx <= 1; cx++) {
			for (int cz = -2; cz <= 1; cz++) {
				hold.getChunk(cx, cz);
			}
		}
		for (int i = 0; i < HoldRooms.MANY; i++) {
			// (somebody another test put in the hold may have been given this room already)
			if (hold.getBlockState(HoldRooms.sign(i)).is(Blocks.DARK_OAK_WALL_SIGN)) {
				hold.removeBlock(HoldRooms.sign(i), false);
			}
			check(helper, hold.getBlockState(HoldRooms.sign(i)).isAir(), "there's something where room %s's name goes: %s", i, hold.getBlockState(HoldRooms.sign(i)));
			HoldRooms.ready(hold, i, "Somebody");
			check(helper, hold.getBlockState(HoldRooms.sign(i)).is(Blocks.DARK_OAK_WALL_SIGN) && hold.getBlockState(HoldRooms.sign(i)).canSurvive(hold, HoldRooms.sign(i)), "room %s should have a name by it", i);
			for (final BlockPos pos : HoldRooms.frames(i)) {
				check(helper, hold.getBlockState(pos).isAir() && hold.getBlockState(pos.west(HoldRooms.sign(i).getX() > 0 ? 1 : -1)).isSolid(), "there's no wall for a frame at %s", pos);
			}
		}
		for (int i = 0; i < 6; i++) {
			hold.getChunkAt(BlockPos.containing(FarwatchHold.at(HoldSickBay.bed(i))));
			check(helper, hold.noCollision(AABB.ofSize(FarwatchHold.at(HoldSickBay.bed(i)).add(0.0, 0.95, 0.0), 0.6, 1.8, 0.6)), "there's no room by bed %s", i);
		}
		final ServerPlayer one = FakePlayer.get(hold, new GameProfile(UUID.randomUUID(), "SparOne")), other = FakePlayer.get(hold, new GameProfile(UUID.randomUUID(), "SparOther"));
		final Vec3 floor = FarwatchHold.at(new Spot(-4.5, HoldPlan.TRAINING + 1.0, 0.5, 0.0F));
		hold.getChunkAt(BlockPos.containing(floor));
		one.setPos(floor.x, floor.y, floor.z);
		other.setPos(floor.x + 1.0, floor.y, floor.z);
		check(helper, HoldSpar.on(one) && HoldSpar.on(other), "they should be on the training floor, not at %s", one.position());
		check(helper, !HoldSpar.hurts(other, hold.damageSources().playerAttack(one), 9.0F), "a blow there shouldn't hurt");
		check(helper, HoldSpar.touches(one, other) == 1 && HoldSpar.touches(other, one) == 0, "it should be one touch, not %s", HoldSpar.touches(one, other));
		check(helper, HoldSpar.hurts(other, hold.damageSources().fall(), 9.0F), "a fall still hurts");
		other.setPos(floor.x, floor.y + 40.0, floor.z);
		check(helper, HoldSpar.hurts(other, hold.damageSources().playerAttack(one), 9.0F), "and so does a blow anywhere else");
		final ServerPlayer down = helper.makeMockServerPlayerInLevel();
		FarwatchHold.put(down, new Spot(0.5, 1.0, -11.5, 0.0F));
		HoldSickBay.carried(hold, down);
		check(helper, down.getY() - HoldLand.BASE > HoldPlan.UPPER && down.getX() > 38.0, "they should come round in the sick bay, not at %s", down.position());
		gone(helper, down);
		helper.succeed();
	}

	/** {@code player} has left the game, so no later test finds them still in it. */
	private static void gone(final GameTestHelper helper, final ServerPlayer player) {
		helper.getLevel().getServer().getPlayerList().remove(player);
	}

	private static ItemStack item(final String id) {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(JaymosPowers.id(id)));
	}
}
