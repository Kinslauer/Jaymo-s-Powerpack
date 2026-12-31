package com.jaymoskingdoms.speed;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.behavior.PoiCompetitorScan;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.TicketStorage;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;

/** Game tests that the server's savings of work still do the work: saving, scheduled ticks, blocks one stands in, jobs. */
public final class SpeedTests {
	/** A spread autosave leaves a changed chunk for later, and has saved it by the end. */
	@GameTest(maxTicks = 200)
	public void autosaveIsSpreadAndFinished(GameTestHelper helper) {
		// (a chunk that has only just come in isn't ready to be saved yet, by the game's own rule)
		helper.runAfterDelay(60, () -> {
			spreadOnce(helper);
			helper.succeed();
		});
	}

	private static void spreadOnce(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		helper.setBlock(new BlockPos(1, 2, 1), Blocks.STONE);
		ChunkAccess chunk = level.getChunk(helper.absolutePos(new BlockPos(1, 2, 1)));
		helper.spawn(EntityTypes.COW, new BlockPos(2, 2, 2));
		boolean noSave = level.noSave;
		level.noSave = false;
		try {
			helper.assertTrue(chunk.isUnsaved(), "the changed chunk wasn't waiting to be saved");
			SpreadSave.handOut(() -> {
				level.save(null, false, false);
				return true;
			});
			helper.assertTrue(chunk.isUnsaved(), "the chunk was saved at once, not spread");
			int before = SpreadSave.left(level);
			helper.assertTrue(before >= 2, "nothing was left to spread");
			SpreadSave.tick();
			int after = SpreadSave.left(level);
			helper.assertTrue(after < before && after >= before - before / SpreadSave.OVER - 2, "one tick saved " + (before - after) + " of " + before);
			for (int i = 1; i < SpreadSave.OVER; i++) {
				SpreadSave.tick();
			}
			helper.assertTrue(SpreadSave.left(level) == 0, "something was still left at the end");
			helper.assertFalse(chunk.isUnsaved(), "the changed chunk was never saved");
		} finally {
			level.noSave = noSave;
		}
	}

	/** While a save is spread, a chunk a creature comes into is put down to be saved again. */
	@GameTest
	public void whoeverMovesIsSavedAgain(GameTestHelper helper) throws ReflectiveOperationException {
		Field f = ServerLevel.class.getDeclaredField("entityManager");
		f.setAccessible(true);
		SpreadSave.Creatures creatures = (SpreadSave.Creatures) f.get(helper.getLevel());
		Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 2, 2));
		LongLinkedOpenHashSet left = new LongLinkedOpenHashSet();
		creatures.jaymoskingdoms$saving(left);
		cow.setPos(cow.getX() + 16, cow.getY(), cow.getZ());
		creatures.jaymoskingdoms$saving(null);
		helper.assertTrue(left.contains(cow.chunkPosition().pack()), "the chunk the cow came into would have been missed");
		cow.discard();
		helper.succeed();
	}

	/** A due tick in land that doesn't run is asked now and then, not every tick, and runs soon once the land does. */
	@GameTest
	public void farTicksRest(GameTestHelper helper) {
		boolean[] near = {false};
		int[] asked = {0};
		LevelTicks<Block> ticks = new LevelTicks<>(chunk -> {
			asked[0]++;
			return near[0];
		});
		ChunkPos chunk = new ChunkPos(3, 3);
		ticks.addContainer(chunk, new LevelChunkTicks<>());
		ticks.schedule(new ScheduledTick<>(Blocks.WATER, chunk.getWorldPosition(), 5L, 0L));
		List<BlockPos> ran = new ArrayList<>();
		long now = 0;
		for (; now < 200; now++) {
			ticks.tick(now, 100, (pos, block) -> ran.add(pos));
		}
		helper.assertTrue(ran.isEmpty(), "it ran though the land doesn't");
		helper.assertTrue(asked[0] >= 10 && asked[0] <= 25, "asked " + asked[0] + " times in 200 ticks");
		near[0] = true;
		for (; now < 211; now++) {
			ticks.tick(now, 100, (pos, block) -> ran.add(pos));
		}
		helper.assertTrue(ran.size() == 1, "it ran " + ran.size() + " times once somebody was near");
		ticks.schedule(new ScheduledTick<>(Blocks.WATER, chunk.getWorldPosition(), now + 2, 1L));
		for (int i = 0; i < 3; i++) {
			ticks.tick(now++, 100, (pos, block) -> ran.add(pos));
		}
		helper.assertTrue(ran.size() == 2, "a new one didn't run on its tick");
		helper.succeed();
	}

	/** A chunk that's held already is given without another ticket, and is the very same chunk. */
	@GameTest
	public void heldChunksNeedNoTicket(GameTestHelper helper) throws ReflectiveOperationException {
		ServerLevel level = helper.getLevel();
		ChunkPos pos = ChunkPos.containing(helper.absolutePos(BlockPos.ZERO));
		Field f = level.getChunkSource().getClass().getDeclaredField("ticketStorage");
		f.setAccessible(true);
		TicketStorage tickets = (TicketStorage) f.get(level.getChunkSource());
		int before = tickets.getTickets(pos.pack()).size();
		// (four others first: the game keeps the last four asked for at hand)
		for (int i = 1; i <= 4; i++) {
			level.getChunkSource().getChunkNow(pos.x() + i % 2, pos.z() + i / 2);
		}
		ChunkAccess chunk = level.getChunkSource().getChunk(pos.x(), pos.z(), ChunkStatus.FULL, true);
		helper.assertTrue(chunk != null && chunk == level.getChunkSource().getChunkNow(pos.x(), pos.z()), "another chunk was given");
		helper.assertTrue(tickets.getTickets(pos.pack()).size() == before, "a ticket was made for a chunk already held");
		helper.succeed();
	}

	/** A cube of stone is passed over; anything that acts put into it is seen at once. */
	@GameTest
	public void cubesKnowWhatActs(GameTestHelper helper) {
		for (Block block : List.of(Blocks.SWEET_BERRY_BUSH, Blocks.CACTUS, Blocks.COBWEB, Blocks.FIRE, Blocks.STONE_PRESSURE_PLATE, Blocks.TRIPWIRE,
			Blocks.POWDER_SNOW, Blocks.NETHER_PORTAL, Blocks.OAK_LEAVES, Blocks.OAK_DOOR, Blocks.OAK_TRAPDOOR, Blocks.OAK_FENCE_GATE, Blocks.WATER, Blocks.LAVA)) {
			LevelChunkSection cube = new LevelChunkSection(PalettedContainerFactory.create(helper.getLevel().registryAccess()));
			helper.assertFalse(InsideBlocks.acts(cube), "an empty cube acts");
			cube.setBlockState(1, 1, 1, Blocks.STONE.defaultBlockState());
			cube.setBlockState(2, 1, 1, Blocks.GRASS_BLOCK.defaultBlockState());
			helper.assertFalse(InsideBlocks.acts(cube), "stone and grass act");
			helper.assertFalse(InsideBlocks.acts(cube), "stone and grass act, asked again");
			cube.setBlockState(3, 1, 1, block.defaultBlockState());
			helper.assertTrue(InsideBlocks.acts(cube), block + " doesn't act");
		}
		helper.succeed();
	}

	/** A cow standing about still treads down a pressure plate that's put under it. */
	@GameTest
	public void cowStillPressesAPlate(GameTestHelper helper) {
		BlockPos at = new BlockPos(2, 2, 2);
		for (int x = 0; x < 5; x++) {
			for (int z = 0; z < 5; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
		Cow cow = helper.spawnWithNoFreeWill(EntityTypes.COW, at);
		helper.runAfterDelay(8, () -> helper.setBlock(cow.blockPosition().subtract(helper.absolutePos(BlockPos.ZERO)), Blocks.STONE_PRESSURE_PLATE));
		helper.runAfterDelay(14, () -> {
			helper.assertTrue(helper.getLevel().getBlockState(cow.blockPosition()).getOptionalValue(PressurePlateBlock.POWERED).orElse(false),
				"the plate under the cow wasn't pressed");
			helper.succeed();
		});
	}

	/** Two villagers with one workplace still settle who keeps it; two with their own both keep theirs. */
	@GameTest
	public void oneJobOneVillager(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		helper.setBlock(new BlockPos(1, 2, 1), Blocks.COMPOSTER);
		helper.setBlock(new BlockPos(3, 2, 3), Blocks.COMPOSTER);
		GlobalPos one = GlobalPos.of(level.dimension(), helper.absolutePos(new BlockPos(1, 2, 1)));
		GlobalPos two = GlobalPos.of(level.dimension(), helper.absolutePos(new BlockPos(3, 2, 3)));
		Villager old = farmer(level, one, 50), young = farmer(level, two, 0);
		settle(level, old, young);
		helper.assertTrue(old.getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE) && young.getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE),
			"one lost a workplace of their own");
		young.getBrain().setMemory(MemoryModuleType.JOB_SITE, one);
		settle(level, old, young);
		helper.assertTrue(old.getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE), "the old hand lost the workplace");
		helper.assertFalse(young.getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE), "both kept one workplace");
		helper.succeed();
	}

	private static Villager farmer(ServerLevel level, GlobalPos job, int xp) {
		Villager villager = new Villager(EntityTypes.VILLAGER, level);
		villager.setVillagerData(villager.getVillagerData().withProfession(level.registryAccess(), net.minecraft.world.entity.npc.villager.VillagerProfession.FARMER));
		villager.setVillagerXp(xp);
		villager.getBrain().setMemory(MemoryModuleType.JOB_SITE, job);
		return villager;
	}

	private static void settle(ServerLevel level, Villager body, Villager other) {
		body.getBrain().setMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES, List.of(other));
		PoiCompetitorScan.create().tryStart(level, body, level.getGameTime());
	}

	/** New land writes down no grid for a smithing table, and the crafting table still has its own. */
	@GameTest
	public void smithingTableHasNoGrid(GameTestHelper helper) {
		BlockPos smithing = new BlockPos(1, 2, 1), crafting = new BlockPos(3, 2, 1);
		helper.setBlock(smithing, Blocks.SMITHING_TABLE);
		helper.setBlock(crafting, Blocks.CRAFTING_TABLE);
		BlockPos at = helper.absolutePos(smithing);
		net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
		tag.putInt("x", at.getX());
		tag.putInt("y", at.getY());
		tag.putInt("z", at.getZ());
		tag.putString("id", "DUMMY");
		ChunkAccess chunk = helper.getLevel().getChunk(at);
		chunk.setBlockEntityNbt(tag);
		helper.assertTrue(chunk.getBlockEntityNbt(at) == null, "a grid was written down for a smithing table");
		helper.assertTrue(helper.getLevel().getBlockEntity(helper.absolutePos(crafting)) != null, "the crafting table lost its grid");
		helper.succeed();
	}
}
