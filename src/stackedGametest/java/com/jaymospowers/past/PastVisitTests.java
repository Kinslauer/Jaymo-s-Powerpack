package com.jaymospowers.past;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/** Going to a past day, in the world as it is on our server: stacked, with every world of ours there ({@link PastVisits}). */
public class PastVisitTests {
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
			// (what somebody else did there, undone: the evil you stopped at your own house)
			past.setBlockAndUpdate(free.below(down), Blocks.DIRT.defaultBlockState());
			PastChanges.Mark before = PastChanges.mark(slot);
			past.setBlockAndUpdate(free.below(down), Blocks.NETHERRACK.defaultBlockState());
			past.setBlockAndUpdate(sign.below(down), Blocks.AIR.defaultBlockState());
			PastChanges.undo(past, slot, before, free.below(down), 8);
			helper.assertTrue(past.getBlockState(free.below(down)).is(Blocks.DIRT) && past.getBlockState(sign.below(down)).is(Blocks.STONE), "what was burnt stays burnt");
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

	/** What a snuffer puts out goes to the Guttering, whose land is there to wake on and to walk to the candle over. */
	@GameTest(maxTicks = 4000)
	public void theGutteringHoldsWhatsPutOut(GameTestHelper helper) {
		ServerLevel level = helper.getLevel(), there = level.getServer().getLevel(Guttering.LEVEL);
		helper.assertTrue(there != null, "there's no Guttering");
		var zombie = helper.spawn(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		var cow = helper.spawn(net.minecraft.world.entity.EntityTypes.COW, new BlockPos(3, 2, 1));
		int before = there.getAttachedOrElse(Guttering.PUT_OUT, List.of()).size();
		ItemStack snuffer = new ItemStack(Snuffer.ITEM), taken = new ItemStack(Snuffer.TAKEN);
		snuffer.getItem().hurtEnemy(snuffer, zombie, cow);
		helper.assertTrue(zombie.isRemoved() && there.getAttachedOrElse(Guttering.PUT_OUT, List.of()).size() == Math.min(40, before + 1), "the zombie wasn't put out: spared " + Snuffer.spared(zombie, cow) + ", small " + Snuffer.small(zombie)
			+ ", removed " + zombie.isRemoved() + ", " + zombie.getHealth() + " of " + zombie.getMaxHealth() + ", name " + zombie.getCustomName() + ", tags " + zombie.entityTags());
		taken.getItem().hurtEnemy(taken, cow, cow);
		helper.assertTrue(cow.isRemoved() && there.getAttachedOrElse(Guttering.PUT_OUT, List.of()).size() == Math.min(40, before + 1), "a taken snuffer puts things out for good, and nowhere else");
		BlockPos wake = GutterLand.near(700 * Guttering.PIECE, 0);
		helper.onEachTick(() -> {
			if (level.getGameTime() % 20 == 0) {
				PastVisits.keep(there, Vec3.atCenterOf(wake));
			}
		});
		helper.succeedWhen(() -> {
			LevelChunk chunk = there.getChunkSource().getChunkNow(wake.getX() >> 4, wake.getZ() >> 4);
			helper.assertTrue(chunk != null, "not laid yet");
			helper.assertTrue(!chunk.getBlockState(wake.below()).isAir() && chunk.getBlockState(wake).isAir() && chunk.getBlockState(wake.above()).isAir(), "nowhere to stand");
		});
	}

	/** The Tinkerer's city stands: ground to come out on, a berth for each ship, his yard's roof, and it's on the ring. */
	@GameTest(maxTicks = 4000)
	public void theTinkerersCityStands(GameTestHelper helper) {
		ServerLevel level = helper.getLevel(), city = level.getServer().getLevel(TinkererYears.LEVEL);
		helper.assertTrue(city != null, "there's no city");
		helper.assertTrue(PastVisits.times(level.getServer()).contains("tink"), "it isn't on the ring");
		Vec3 out = PastVisits.time("tink").at();
		BlockPos berth = YearsLand.berth(3);
		helper.onEachTick(() -> {
			if (level.getGameTime() % 20 == 0) {
				PastVisits.keep(city, out);
				PastVisits.keep(city, Vec3.atCenterOf(berth));
			}
		});
		helper.succeedWhen(() -> {
			for (BlockPos pos : List.of(BlockPos.containing(out), berth)) {
				helper.assertTrue(city.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null, "not laid yet");
				helper.assertTrue(!city.getBlockState(pos.below()).isAir() && city.getBlockState(pos).isAir() && city.getBlockState(pos.above()).isAir(), "nowhere to stand at " + pos);
			}
		});
	}

	/** The Candlehall stands: ground to come out on, steps for the days, a stand for each world, and the great candle at the end. */
	@GameTest(maxTicks = 4000)
	public void theCandlehallStands(GameTestHelper helper) {
		ServerLevel level = helper.getLevel(), hall = level.getServer().getLevel(Candlehall.LEVEL);
		helper.assertTrue(hall != null, "there's no Candlehall");
		helper.onEachTick(() -> {
			if (level.getGameTime() % 20 == 0) {
				PastVisits.keep(hall, Candlehall.DOOR);
				PastVisits.keep(hall, Vec3.atCenterOf(CandleLand.GREAT));
			}
		});
		helper.succeedWhen(() -> {
			BlockPos door = BlockPos.containing(Candlehall.DOOR), day = CandleLand.day(0), world = CandleLand.world(0), great = CandleLand.GREAT;
			for (BlockPos pos : List.of(door, day, world, great)) {
				helper.assertTrue(hall.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null, "not laid yet");
			}
			helper.assertTrue(!hall.getBlockState(door.below()).isAir() && hall.getBlockState(door).isAir() && hall.getBlockState(door.above()).isAir(), "nowhere to come out");
			helper.assertTrue(hall.getBlockState(day.below()).is(Blocks.DARK_OAK_PLANKS) && !hall.getBlockState(world.below()).isAir(), "nothing for the candles to stand on");
			helper.assertTrue(hall.getBlockState(great.above(3)).is(Blocks.CALCITE) && hall.getBlockState(great.above(12)).is(Blocks.SHROOMLIGHT), "the great candle isn't there");
		});
	}

	private static CompletableFuture<PastSection> stood(BlockPos pos, int day) {
		return PastDays.stood(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4), SectionPos.blockToSectionCoord(pos.getY()), day);
	}
}
