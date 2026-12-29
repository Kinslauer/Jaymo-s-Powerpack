package com.jaymospowers.past;

import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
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
	/** A past day's land is laid as it was: what has changed since from its copy, the rest from today, chests and all; and nothing where nobody had been. */
	@GameTest(maxTicks = 6000)
	public void aPastDayCanBeWalked(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		helper.setBlock(1, 2, 1, Blocks.OAK_STAIRS);
		helper.setBlock(2, 2, 1, Blocks.CHEST);
		BlockPos step = helper.absolutePos(new BlockPos(1, 2, 1)), box = helper.absolutePos(new BlockPos(2, 2, 1));
		((ChestBlockEntity) level.getBlockEntity(box)).setItem(4, new ItemStack(Items.DIAMOND, 7));
		int day = PastDays.today() - 1;
		PastDays.full = false;
		for (BlockPos pos : List.of(step, box)) {
			PastDays.find(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4), Integer.MIN_VALUE);
			((PastMark) level.getChunkAt(pos)).jaymospowers$pastTurn(PastDays.today(), false);
		}
		helper.setBlock(1, 2, 1, Blocks.GOLD_BLOCK);
		// (two worlds, and no other test opens one)
		int slot = PastVisits.open(level.getServer(), day);
		helper.assertTrue(slot >= 0, "no world for the day");
		ServerLevel past = level.getServer().getLevel(PastVisits.LEVELS.get(slot));
		int down = PastLand.shift(level) << 4;
		// (a chunk far from any test, which nobody has found)
		BlockPos nowhere = step.offset(0, 0, 4096);
		helper.onEachTick(() -> {
			if (past.getGameTime() % 20 == 0 && PastVisits.day(slot) == day) {
				PastVisits.open(level.getServer(), day);
				PastVisits.keep(past, Vec3.atCenterOf(step));
				PastVisits.keep(past, Vec3.atCenterOf(nowhere));
			}
		});
		helper.succeedWhen(() -> {
			LevelChunk there = past.getChunkSource().getChunkNow(step.getX() >> 4, step.getZ() >> 4), held = past.getChunkSource().getChunkNow(box.getX() >> 4, box.getZ() >> 4),
				none = past.getChunkSource().getChunkNow(nowhere.getX() >> 4, nowhere.getZ() >> 4);
			helper.assertTrue(there != null && held != null && none != null, "not laid yet");
			helper.assertTrue(there.getBlockState(step.below(down)).is(Blocks.OAK_STAIRS), "yesterday's stairs aren't there: " + there.getBlockState(step.below(down)));
			helper.assertTrue(held.getBlockEntity(box.below(down)) instanceof ChestBlockEntity chest && chest.getItem(4).is(Items.DIAMOND), "yesterday's chest is empty, or gone");
			helper.assertTrue(java.util.Arrays.stream(none.getSections()).allMatch(section -> section.hasOnlyAir()), "there's land where nobody had been");
		});
	}
}
