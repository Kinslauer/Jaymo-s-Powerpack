package com.jaymospowers.past;

import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.component.DataComponents;
import net.fabricmc.fabric.api.entity.FakePlayer;
import com.mojang.authlib.GameProfile;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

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
			store.find(found);
			store.walked(4, player, List.of(new PastStore.Step(80, 1.5F, 64.0F, -2.0F, (byte) -90, (byte) 4, (byte) PastDays.SNEAKS)));
		}
		Path land;
		try (var files = Files.list(folder.resolve("land"))) {
			land = files.findFirst().orElseThrow();
		}
		Files.write(land, new byte[] {0, 0, 1, 0, 0, 0, 0, 9, 1}, StandardOpenOption.APPEND);
		Files.write(folder.resolve("found.dat"), new byte[] {1, 2, 3}, StandardOpenOption.APPEND);
		try (PastStore store = PastStore.open(folder)) {
			helper.assertTrue(store.found().get(chunk) == 2 && store.found().size() == 1, "found: " + store.found());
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

	/**
	 * A past day's land is laid as it was: what has changed since from its copy, the rest from today, chests and all; and nothing where nobody had been. What's
	 * done there reaches today where the ground is still the same, but never through a chest with something in it.
	 */
	@GameTest(maxTicks = 12000)
	public void aPastDayCanBeWalkedAndChanged(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		// (well above the other tests, whose copies would be first)
		BlockPos step = helper.absolutePos(new BlockPos(1, 2, 1)).above(48), box = step.east(), sign = step.south(), free = box.south();
		level.setBlockAndUpdate(step, Blocks.OAK_STAIRS.defaultBlockState());
		level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
		level.setBlockAndUpdate(sign, Blocks.STONE.defaultBlockState());
		((ChestBlockEntity) level.getBlockEntity(box)).setItem(4, new ItemStack(Items.DIAMOND, 7));
		int day = PastDays.today() - 1;
		PastDays.full = false;
		for (BlockPos pos : List.of(step, box, sign, free)) {
			PastDays.find(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4), Integer.MIN_VALUE);
			((PastMark) level.getChunkAt(pos)).jaymospowers$pastTurn(PastDays.today(), false);
		}
		level.setBlockAndUpdate(step, Blocks.GOLD_BLOCK.defaultBlockState());
		int slot = PastVisits.open(level.getServer(), day);
		helper.assertTrue(slot >= 0, "no world for the day");
		ServerLevel past = level.getServer().getLevel(PastVisits.LEVELS.get(slot));
		int down = PastLand.shift(level) << 4;
		// (a chunk far from any test, which nobody has found)
		BlockPos nowhere = step.offset(0, 0, 4096);
		boolean[] done = new boolean[1];
		helper.onEachTick(() -> {
			if (!done[0] && level.getGameTime() % 20 == 0) {
				PastVisits.open(level.getServer(), day);
				PastVisits.keep(past, Vec3.atCenterOf(step));
				PastVisits.keep(past, Vec3.atCenterOf(nowhere));
			}
		});
		helper.startSequence().thenWaitUntil(() -> {
			LevelChunk there = past.getChunkSource().getChunkNow(step.getX() >> 4, step.getZ() >> 4), held = past.getChunkSource().getChunkNow(box.getX() >> 4, box.getZ() >> 4),
				next = past.getChunkSource().getChunkNow(free.getX() >> 4, free.getZ() >> 4), none = past.getChunkSource().getChunkNow(nowhere.getX() >> 4, nowhere.getZ() >> 4);
			helper.assertTrue(there != null && held != null && next != null && none != null, "not laid yet");
			helper.assertTrue(there.getBlockState(step.below(down)).is(Blocks.OAK_STAIRS), "yesterday's stairs aren't there: " + there.getBlockState(step.below(down)));
			helper.assertTrue(held.getBlockEntity(box.below(down)) instanceof ChestBlockEntity chest && chest.getItem(4).is(Items.DIAMOND), "yesterday's chest is empty, or gone");
			helper.assertTrue(java.util.Arrays.stream(none.getSections()).allMatch(section -> section.hasOnlyAir()), "there's land where nobody had been");
		}).thenExecute(() -> {
			past.setBlockAndUpdate(step.below(down), Blocks.BRICKS.defaultBlockState());
			past.setBlockAndUpdate(box.below(down), Blocks.AIR.defaultBlockState());
			past.setBlockAndUpdate(sign.below(down), Blocks.OAK_PLANKS.defaultBlockState());
			past.setBlockAndUpdate(free.below(down), Blocks.GLASS.defaultBlockState());
			PastChanges.end(slot, day, past, level, false);
			done[0] = true;
		}).thenWaitUntil(() -> {
			helper.assertTrue(level.getBlockState(sign).is(Blocks.OAK_PLANKS) && level.getBlockState(free).is(Blocks.GLASS),
				"what was changed yesterday isn't so today: " + level.getBlockState(sign) + ", " + level.getBlockState(free));
			helper.assertTrue(PastChanges.settled(), "still at it");
			helper.assertTrue(level.getBlockState(step).is(Blocks.GOLD_BLOCK), "what was built since is gone: " + level.getBlockState(step));
			helper.assertTrue(level.getBlockEntity(box) instanceof ChestBlockEntity chest && chest.getItem(4).is(Items.DIAMOND), "a full chest was lost to the past");
			CompletableFuture<PastSection> then = stood(sign, day);
			helper.assertTrue(then.join() != null && then.join().at(sign.getX(), sign.getY(), sign.getZ()).is(Blocks.OAK_PLANKS), "yesterday has forgotten the change");
			helper.assertTrue(stood(step, day).join().at(step.getX(), step.getY(), step.getZ()).is(Blocks.BRICKS), "yesterday has forgotten what didn't reach today");
		}).thenSucceed();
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
}
