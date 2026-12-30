package com.jaymospowers.past;

import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.component.DataComponents;
import net.fabricmc.fabric.api.entity.FakePlayer;
import com.mojang.authlib.GameProfile;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.pangaea.PangaeaDisk;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;

/** The Overworld's days are kept as they were ({@link PastDays}, {@link PastStore}, {@link PastSection}). */
public final class PastDaysTests {
	private static PastSection of(BlockState state) {
		BlockState[] blocks = new BlockState[PastSection.SIZE];
		Arrays.fill(blocks, state);
		return new PastSection(blocks, List.of());
	}

	/** What's written down comes back the same: one kind of block, a few, and more kinds than a byte can number. */
	@GameTest
	public void aSectionComesBackAsItWas(GameTestHelper helper) throws IOException {
		BlockState[] all = BuiltInRegistries.BLOCK.stream().flatMap(block -> block.getStateDefinition().getPossibleStates().stream()).limit(700).toArray(BlockState[]::new);
		for (int kinds : new int[] {1, 5, 256, 257, 700}) {
			BlockState[] blocks = new BlockState[PastSection.SIZE];
			for (int i = 0; i < blocks.length; i++) {
				blocks[i] = all[i * 7 % Math.min(kinds, all.length)];
			}
			CompoundTag holder = new CompoundTag();
			holder.putString("id", "minecraft:chest");
			holder.putInt("x", kinds);
			PastSection back = PastSection.read(new PastSection(blocks, List.of(holder)).write());
			helper.assertTrue(Arrays.equals(back.blocks(), blocks), kinds + " kinds of block didn't come back the same");
			helper.assertTrue(back.holders().equals(List.of(holder)), "the chest didn't come back the same");
		}
		int size = of(Blocks.STONE.defaultBlockState()).write().length;
		helper.assertTrue(size < 100, size + " bytes for nothing but stone");
		helper.succeed();
	}

	/** Each day is answered with the first copy that lasted that long, also after a restart and with a file cut short. */
	@GameTest
	public void everyDayHasItsOwn(GameTestHelper helper) throws IOException {
		Path folder = Files.createTempDirectory("past-days");
		long chunk = ChunkPos.pack(-3, 70);
		UUID player = new UUID(1L, 2L);
		try (PastStore store = PastStore.open(folder)) {
			store.keep(chunk, -4, 3, () -> of(Blocks.DIRT.defaultBlockState()));
			store.keep(chunk, -4, 7, () -> of(Blocks.OAK_PLANKS.defaultBlockState()));
			// (a server started again in the middle of day 8: a second copy, already changed)
			store.keep(chunk, -4, 7, () -> of(Blocks.TNT.defaultBlockState()));
			store.keep(chunk, 5, 1, () -> of(Blocks.GOLD_BLOCK.defaultBlockState()));
			Long2IntOpenHashMap found = new Long2IntOpenHashMap();
			found.put(chunk, 2);
			store.find(0, found);
			store.walked(4, player, List.of(new PastStore.Step(80, 1.5F, 64.0F, -2.0F, (byte) -90, (byte) 4, (byte) PastDays.SNEAKS)));
		}
		Path land;
		try (var files = Files.list(folder.resolve("land"))) {
			land = files.findFirst().orElseThrow();
		}
		Files.write(land, new byte[] {0, 0, 1, 0, 0, 0, 0, 9, 1}, StandardOpenOption.APPEND);
		Files.write(folder.resolve("found.dat"), new byte[] {1, 2, 3}, StandardOpenOption.APPEND);
		try (PastStore store = PastStore.open(folder)) {
			helper.assertTrue(store.found(0).get(chunk) == 2 && store.found(0).size() == 1, "found: " + store.found(0));
			store.keep(chunk, -4, 9, () -> of(Blocks.STONE.defaultBlockState()));
			Block[] want = {Blocks.DIRT, Blocks.DIRT, Blocks.DIRT, Blocks.DIRT, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS, Blocks.STONE, Blocks.STONE, null};
			for (int day = 0; day < want.length; day++) {
				PastSection stood = store.stood(chunk, -4, day).join();
				helper.assertTrue(want[day] == null ? stood == null : stood != null && stood.at(3, 4, 5).is(want[day]), "day " + day + " has " + (stood == null ? "nothing" : stood.at(3, 4, 5)));
			}
			helper.assertTrue(store.stood(chunk, 5, 1).join().at(0, 0, 0).is(Blocks.GOLD_BLOCK) && store.stood(chunk, 5, 2).join() == null, "another section is mixed up with it");
			helper.assertTrue(store.stood(ChunkPos.pack(-3, 71), -4, 1).join() == null, "another chunk is mixed up with it");
			List<PastStore.Step> walk = store.walk(4, player).join();
			helper.assertTrue(walk.size() == 1 && walk.getFirst().x() == 1.5F && walk.getFirst().yaw() == -90, "walked: " + walk);
		}
		helper.succeed();
	}

	/** The lands join on day 1005: the days before keep the old land, what's lying on the disk is still read, and a change made there goes no further. */
	@GameTest
	public void daysBeforeAJoiningKeepTheirLand(GameTestHelper helper) throws IOException {
		Path folder = Files.createTempDirectory("past-joined");
		long gone = ChunkPos.pack(40, -7), kept = ChunkPos.pack(41, -7);
		List<PastAges.Age> before = PastAges.all();
		PastAges.set(List.of(new PastAges.Age(Integer.MIN_VALUE, 0, LongSet.of()), new PastAges.Age(1005, 1, new LongOpenHashSet(new long[] {kept}))));
		try (PastStore store = PastStore.open(folder)) {
			for (long chunk : new long[] {gone, kept}) {
				store.keep(chunk, 4, 1002, () -> of(Blocks.OAK_PLANKS.defaultBlockState())).join();
				store.keep(chunk, 4, 1008, () -> of(Blocks.STONE.defaultBlockState())).join();
			}
			helper.assertTrue(store.stood(gone, 4, 1001).join().at(0, 0, 0).is(Blocks.OAK_PLANKS), "the old land's copy is gone");
			helper.assertTrue(store.stood(gone, 4, 1003).join() == null, "the joined land's copy stands in for the old");
			helper.assertTrue(store.stood(gone, 4, 1006).join().at(0, 0, 0).is(Blocks.STONE), "the joined land has no copy");
			helper.assertTrue(store.stood(kept, 4, 1003).join().at(0, 0, 0).is(Blocks.STONE), "land that was kept lost its copy");
			helper.assertTrue(PastAges.last(gone, 1003, 1010) == 1004 && PastAges.last(kept, 1003, 1010) == 1009 && PastAges.last(gone, 1006, 1010) == 1009, "it lasts up to the wrong day");
			helper.assertTrue(PastAges.fresh(gone, 1005) && !PastAges.fresh(gone, 1006) && !PastAges.fresh(kept, 1005), "it's new on the wrong day");
			store.thin(day -> PastDays.near(day, 1000, 1010) == day, 1010).join();
			helper.assertTrue(store.stood(gone, 4, 1000).join().at(0, 0, 0).is(Blocks.OAK_PLANKS) && store.stood(gone, 4, 1005).join().at(0, 0, 0).is(Blocks.STONE), "thinning mixed the lands up");
		} finally {
			PastAges.set(before);
		}
		Path region = Files.createDirectories(folder.resolve("region"));
		ChunkPos pos = new ChunkPos(-33, 5);
		CompoundTag tag = new CompoundTag();
		tag.putString("Status", "minecraft:full");
		try (RegionFile file = new RegionFile(new RegionStorageInfo("test", Level.OVERWORLD, "chunk"), region.resolve("r.-2.0.mca"), region, false); var out = file.getChunkDataOutputStream(pos)) {
			NbtIo.write(tag, out);
		}
		helper.assertTrue(tag.equals(PangaeaDisk.read(region, pos)) && PangaeaDisk.read(region, new ChunkPos(-32, 5)) == null && PangaeaDisk.read(region, new ChunkPos(5, 5)) == null,
			"land lying on the disk isn't read as it was written: " + PangaeaDisk.read(region, pos));
		helper.succeed();
	}

	/** When there's no more room the older days are thinned: every fifth is as it was, and it takes less room. */
	@GameTest
	public void olderDaysAreThinned(GameTestHelper helper) throws IOException {
		Path folder = Files.createTempDirectory("past-thin");
		List<Block> each = List.of(Blocks.STONE, Blocks.DIRT, Blocks.OAK_PLANKS, Blocks.GLASS, Blocks.BRICKS, Blocks.SAND, Blocks.CLAY);
		long chunk = ChunkPos.pack(-3, 70), quiet = ChunkPos.pack(-4, 70);
		long before;
		try (PastStore store = PastStore.open(folder)) {
			for (int day = 1; day <= 40; day++) {
				store.keep(chunk, 4, day, () -> of(Blocks.AIR.defaultBlockState())).join();
				int now = day;
				store.keep(chunk, 5, day, () -> of(each.get(now % each.size()).defaultBlockState())).join();
				store.walked(day, new UUID(1L, 2L), List.of(new PastStore.Step(day * 24000, 0.0F, 64.0F, 0.0F, (byte) 0, (byte) 0, (byte) 0)));
			}
			store.keep(quiet, 5, 17, () -> of(Blocks.GOLD_BLOCK.defaultBlockState())).join();
			store.settled().join();
			before = store.size();
			store.thin(day -> PastDays.near(day, 2, 30) == day, 30).join();
			helper.assertTrue(store.size() < before * 2 / 3, "it takes " + store.size() + " of " + before + " bytes still");
		}
		try (PastStore store = PastStore.open(folder)) {
			for (int day = 2; day <= 40; day++) {
				if (PastDays.near(day, 2, 30) == day) {
					PastSection then = store.stood(chunk, 5, day).join();
					helper.assertTrue(then != null && then.at(0, 0, 0).is(each.get(day % each.size())), "day " + day + " isn't as it was");
					helper.assertTrue(store.walk(day, new UUID(1L, 2L)).join().size() == 1, "nobody walked on day " + day);
				} else {
					helper.assertTrue(store.walk(day, new UUID(1L, 2L)).join().isEmpty(), "somebody's still about on day " + day);
				}
			}
			helper.assertTrue(store.stood(quiet, 5, 10).join().at(0, 0, 0).is(Blocks.GOLD_BLOCK), "a copy that a day still there needs is gone");
		}
		helper.assertTrue(PastDays.near(13, 2, 30) == 10 && PastDays.near(4, 2, 30) == 2 && PastDays.near(31, 2, 30) == 31, "a thinned day leads to the wrong one");
		helper.assertTrue(PastDays.thinTo(Integer.MIN_VALUE, 3, 100) == 50 && PastDays.thinTo(50, 3, 100) == 75 && PastDays.thinTo(90, 3, 100) == 90, "they're thinned up to the wrong day");
		helper.succeed();
	}

	/** Growing and flowing aren't changes, building is. */
	@GameTest
	public void weatherIsNoChange(GameTestHelper helper) {
		BlockState air = Blocks.AIR.defaultBlockState(), water = Blocks.WATER.defaultBlockState(), grass = Blocks.GRASS_BLOCK.defaultBlockState(), planks = Blocks.OAK_PLANKS.defaultBlockState();
		helper.assertTrue(PastDays.weather(water, Blocks.ICE.defaultBlockState()) && PastDays.weather(Blocks.SHORT_GRASS.defaultBlockState(), air)
			&& PastDays.weather(grass, Blocks.DIRT.defaultBlockState()) && PastDays.weather(air, Blocks.SNOW.defaultBlockState()), "weather counts as a change");
		helper.assertTrue(!PastDays.weather(air, planks) && !PastDays.weather(planks, air) && !PastDays.weather(grass, air) && !PastDays.weather(water, grass)
			&& !PastDays.weather(Blocks.OAK_LEAVES.defaultBlockState(), air), "building or digging doesn't");
		helper.succeed();
	}

	/** What stood in the world yesterday, chest and all, can still be read after it's changed today; and only one copy is made. */
	@GameTest(maxTicks = 200)
	public void yesterdayIsStillThere(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.WATERLOGGED, true);
		helper.setBlock(2, 2, 2, stairs);
		helper.setBlock(3, 2, 2, Blocks.CHEST);
		BlockPos step = helper.absolutePos(new BlockPos(2, 2, 2)), box = helper.absolutePos(new BlockPos(3, 2, 2));
		((ChestBlockEntity) level.getBlockEntity(box)).setItem(4, new ItemStack(Items.DIAMOND, 7));
		// (found the day before today, and nothing in it copied yet)
		int day = PastDays.today() - 1;
		// (whatever room the machine that runs the tests has left)
		PastDays.full = false;
		for (BlockPos pos : List.of(step, box)) {
			PastDays.find(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4), Integer.MIN_VALUE);
			LevelChunk chunk = level.getChunkAt(pos);
			((PastMark) chunk).jaymospowers$pastTurn(PastDays.today(), false);
		}
		((ChestBlockEntity) level.getBlockEntity(box)).setChanged();
		((ChestBlockEntity) level.getBlockEntity(box)).setItem(4, ItemStack.EMPTY);
		helper.setBlock(2, 2, 2, Blocks.GOLD_BLOCK);
		helper.setBlock(3, 2, 2, Blocks.AIR);
		helper.setBlock(2, 2, 2, Blocks.DIAMOND_BLOCK);
		CompletableFuture<PastSection> was = stood(step, day), held = stood(box, day), now = stood(step, day + 1);
		helper.succeedWhen(() -> {
			helper.assertTrue(was.isDone() && held.isDone() && now.isDone(), "not read yet");
			helper.assertTrue(now.join() == null, "today has a copy of its own");
			helper.assertTrue(was.join() != null && was.join().at(step.getX(), step.getY(), step.getZ()) == stairs, "yesterday's stairs aren't there");
			helper.assertTrue(held.join() != null && held.join().at(box.getX(), box.getY(), box.getZ()).is(Blocks.CHEST), "yesterday's chest isn't there");
			helper.assertTrue(held.join().holders().stream().anyMatch(tag -> tag.toString().contains("diamond") && tag.getIntOr("x", 0) == box.getX() && tag.getIntOr("z", 0) == box.getZ()),
				"nothing in yesterday's chest: " + held.join().holders());
		});
	}

	/** Whoever was about that day comes back out of the files as they went in, with the face they had then; and is where they were. */
	@GameTest
	public void everybodyIsWhereTheyWere(GameTestHelper helper) throws IOException {
		Path folder = Files.createTempDirectory("past-days");
		UUID player = new UUID(1L, 2L), one = new UUID(3L, 4L);
		CompoundTag young = new CompoundTag(), old = new CompoundTag();
		young.putString("name", "Wenna");
		old.putString("name", "Old Wenna");
		try (PastStore store = PastStore.open(folder)) {
			store.walked(5, player, List.of(step(1000, 0.0F), step(1010, 4.0F), step(9000, 8.0F)));
			store.folk(5, java.util.Map.of(one, step(1200, 2.0F)));
			store.folk(5, java.util.Map.of(one, step(1300, 3.0F)));
			store.face(one, 4, young);
			store.face(one, 6, young.copy());
			store.face(one, 7, old);
		}
		try (PastStore store = PastStore.open(folder)) {
			PastStore.Cast cast = store.cast(5).join(), later = store.cast(8).join();
			helper.assertTrue(cast.players().keySet().equals(java.util.Set.of(player)) && cast.players().get(player).size() == 3, "players: " + cast.players());
			helper.assertTrue(cast.folk().get(one).equals(List.of(step(1200, 2.0F), step(1300, 3.0F))), "folk: " + cast.folk());
			helper.assertTrue(young.equals(cast.faces().get(one)), "the face they had that day: " + cast.faces());
			helper.assertTrue(later.players().isEmpty() && later.folk().isEmpty(), "nobody was about on day 8");
			List<PastStore.Step> steps = cast.players().get(player);
			helper.assertTrue(PastFigures.where(steps, 0, 1005, 60).x == 2.0, "halfway: " + PastFigures.where(steps, 0, 1005, 60));
			helper.assertTrue(PastFigures.where(steps, 1, 8000, 60).x == 4.0, "stood still: " + PastFigures.where(steps, 1, 8000, 60));
			helper.assertTrue(PastFigures.where(steps, 1, 8970, 60).x == 6.0, "off again: " + PastFigures.where(steps, 1, 8970, 60));
			helper.assertTrue(PastFigures.where(steps, 2, 12000, 60) == null && PastFigures.where(steps, -1, 10, 60) == null, "there before or after they were");
		}
		helper.succeed();
	}

	private static PastStore.Step step(int time, float x) {
		return new PastStore.Step(time, x, 64.0F, 0.0F, (byte) 0, (byte) 0, (byte) PastDays.GROUND);
	}

	/** One thing comes home from a day, the rest is dust; and what was brought there is still there. */
	@GameTest
	public void oneThingComesHome(GameTestHelper helper) {
		UUID id = UUID.randomUUID();
		ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "past" + id.toString().substring(0, 8)));
		var bag = player.getInventory();
		ItemStack box = new ItemStack(Items.SHULKER_BOX);
		box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.APPLE))));
		bag.setItem(1, new ItemStack(Items.TORCH, 20));
		bag.setItem(2, box.copy());
		bag.setItem(3, new ItemStack(Items.IRON_SWORD));
		PastLuggage.packs(player);
		// (nine torches used, five more found in another slot; the box filled with diamonds; the sword worn; diamonds in hand and in the bag)
		bag.setItem(1, new ItemStack(Items.TORCH, 11));
		bag.setItem(4, new ItemStack(Items.TORCH, 5));
		bag.getItem(2).set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 64))));
		bag.getItem(3).setDamageValue(30);
		bag.setItem(5, new ItemStack(Items.DIAMOND, 9));
		bag.setItem(bag.getSelectedSlot(), new ItemStack(Items.DIAMOND, 7));
		PastLuggage.home(player, 3, true);
		helper.assertTrue(player.getMainHandItem().is(Items.DIAMOND) && player.getMainHandItem().getCount() == 7, "what was in hand: " + player.getMainHandItem());
		helper.assertTrue(bag.countItem(Items.DIAMOND) == 7, bag.countItem(Items.DIAMOND) + " diamonds");
		helper.assertTrue(bag.countItem(Items.TORCH) == 16, bag.countItem(Items.TORCH) + " torches, of the twenty brought and nine used");
		helper.assertTrue(ItemStack.isSameItemSameComponents(bag.getItem(2), box), "the box has something else in it: " + bag.getItem(2).getComponents());
		helper.assertTrue(bag.getItem(3).is(Items.IRON_SWORD) && bag.getItem(3).getDamageValue() == 30, "the sword: " + bag.getItem(3));
		PastLuggage.Taken taken = player.getAttached(PastLuggage.TAKEN);
		helper.assertTrue(taken != null && taken.what().getCount() == 7 && taken.day() == 3, "nothing written down as taken: " + taken);
		helper.succeed();
	}

	private static CompletableFuture<PastSection> stood(BlockPos pos, int day) {
		return PastDays.stood(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4), SectionPos.blockToSectionCoord(pos.getY()), day);
	}

	/** A desk with your name in the Farwatch's case room, and crates of what was in their old rock; and the ring turns further as they promote you. */
	@GameTest
	public void theCaseRoomHasADeskAndCrates(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos floor = helper.absolutePos(BlockPos.ZERO).above(100);
		ServerPlayer player = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "Runner"));
		CaseRoom.desk(level, floor, 1, player);
		helper.assertTrue(level.getBlockState(floor.offset(5, 1, -7)).is(Blocks.BARREL) && level.getBlockState(floor.offset(5, 1, -6)).is(Blocks.DARK_OAK_STAIRS), "no desk by the wall");
		helper.assertTrue(level.getBlockEntity(floor.offset(5, 2, -7)) instanceof net.minecraft.world.level.block.entity.SignBlockEntity, "no name over the desk");
		java.util.List<ItemStack> many = new java.util.ArrayList<>();
		for (int i = 0; i < 16 * 27 + 3; i++) {
			many.add(new ItemStack(Items.IRON_SWORD));
		}
		helper.assertTrue(CaseRoom.crates(level, floor, many).size() == 3, "sixteen crates should take all but three");
		helper.assertTrue(level.getBlockEntity(floor.offset(1, 1, 3)) instanceof net.minecraft.world.Container crate && crate.getItem(0).is(Items.IRON_SWORD), "the first crate should be full");
		helper.assertTrue(Cases.rank(0) == 0 && Cases.rank(1) == 0 && Cases.rank(2) == 1 && Cases.rank(5) == 2 && Cases.rank(40) == 3, "promotions come at the wrong count");
		for (BlockPos pos : BlockPos.betweenClosed(floor.offset(1, 0, -7), floor.offset(6, 3, 7))) {
			level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		}
		helper.succeed();
	}

	/** One of the Patrol works off the same board: a closed case counts as an arrest and may promote them, and a warrant on them shuts it. */
	@GameTest
	public void aClosedCaseCountsForThePatrol(GameTestHelper helper) {
		ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Patrolled"));
		helper.assertTrue(!Cases.may(player) && ZFighterPatrol.caseClosed(player) == null, "somebody who's neither works cases");
		player.setAttached(ZFighterPatrol.MEMBER, new ZFighterPatrol.Member(1, 0L));
		helper.assertTrue(Cases.may(player) && ZFighterPatrol.standing(player) == 0 && ZFighterPatrol.nextRank(player) == 3, "a Rookie should have the board, and two to go");
		ZFighterPatrol.caseClosed(player);
		helper.assertTrue(ZFighterPatrol.arrests(player) == 2 && ZFighterPatrol.standing(player) == 0, "a case should count as an arrest");
		ZFighterPatrol.caseClosed(player);
		helper.assertTrue(ZFighterPatrol.arrests(player) == 3 && ZFighterPatrol.officerRank(player) == 1, "the third should make an Officer");
		ZFighterPatrol.shotOneDown(player);
		helper.assertTrue(!Cases.may(player), "a warrant should shut the board");
		helper.succeed();
	}

	/** In the Candlehall each day's candle is somewhere of its own, and is found again from there; the worlds' too. */
	@GameTest
	public void everyDayHasACandle(GameTestHelper helper) {
		java.util.Set<BlockPos> all = new java.util.HashSet<>();
		int many = 0;
		for (BlockPos at = CandleLand.day(0); at != null; at = CandleLand.day(++many)) {
			helper.assertTrue(all.add(at) && CandleLand.day(at) == many && CandleLand.world(at) < 0, "day " + many + "'s candle isn't its own: " + at + ", " + CandleLand.day(at));
		}
		helper.assertTrue(many > 1500, "room for only " + many + " days");
		for (int i = 0; i < CandleLand.MANY; i++) {
			BlockPos at = CandleLand.world(i);
			helper.assertTrue(all.add(at) && CandleLand.world(at) == i && CandleLand.day(at) < 0, "world " + i + "'s candle isn't its own");
		}
		helper.succeed();
	}
}
