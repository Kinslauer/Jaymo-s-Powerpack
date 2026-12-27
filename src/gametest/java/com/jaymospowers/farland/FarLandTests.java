package com.jaymospowers.farland;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;

/** The thin copy of a chunk that the server sends for far land ({@link ThinLand}, {@link FarLand}). */
public final class FarLandTests {
	/** What can be seen from outside comes through as it is; what's buried comes through solid, caves and all, and small. */
	@GameTest
	public void theSurfaceComesThroughAndTheRestIsFilled(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		PalettedContainerFactory kinds = PalettedContainerFactory.create(level.registryAccess());
		LevelChunkSection[] land = new LevelChunkSection[level.getSectionsCount()];
		for (int i = 0; i < 3; i++) {
			land[i] = new LevelChunkSection(kinds);
		}
		BlockState slate = Blocks.DEEPSLATE.defaultBlockState(), grass = Blocks.GRASS_BLOCK.defaultBlockState();
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				for (int y = 0; y < 16; y++) {
					// (a cave through the middle of the lowest, and one just under the grass)
					land[0].setBlockState(x, y, z, y > 4 && y < 9 ? Blocks.AIR.defaultBlockState() : slate, false);
					land[1].setBlockState(x, y, z, slate, false);
					if (y <= 5 && y != 3) {
						land[2].setBlockState(x, y, z, grass, false);
					}
				}
			}
		}
		// (a shaft down through the ground, all the way into the second)
		for (int y = 0; y < 16; y++) {
			land[2].setBlockState(3, y, 7, Blocks.AIR.defaultBlockState(), false);
			land[1].setBlockState(3, y, 7, y > 9 ? Blocks.AIR.defaultBlockState() : slate, false);
		}
		land[2].setBlockState(3, 6, 8, Blocks.TORCH.defaultBlockState(), false);
		FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
		ThinLand.write(wire, land, 0, land.length, level);
		int size = wire.readableBytes();
		LevelChunkSection[] back = new ThinLand.Reader(level).read(wire, 0, land.length);
		helper.assertTrue(wire.readableBytes() == 0, wire.readableBytes() + " bytes left over");
		helper.assertTrue(back.length == land.length, back.length + " sections");
		for (int i = 0; i < 16 * 16 * 16; i++) {
			int x = i & 15, z = i >> 4 & 15, y = i >> 8;
			helper.assertTrue(back[2].getBlockState(x, y, z) == land[2].getBlockState(x, y, z), "the top is wrong at " + x + " " + y + " " + z);
			helper.assertTrue(back[1].getBlockState(x, y, z) == land[1].getBlockState(x, y, z), "the shaft is wrong at " + x + " " + y + " " + z);
			helper.assertTrue(back[0].getBlockState(x, y, z) == slate, "what's buried isn't solid at " + x + " " + y + " " + z);
		}
		helper.assertTrue(back[3].hasOnlyAir(), "something in the sky");
		helper.assertTrue(size < 10_000, size + " bytes for one chunk");
		helper.succeed();
	}

	/** A chunk as the world's files keep it goes through whole on top; one that isn't finished isn't sent. */
	@GameTest
	public void savedLandIsSentOnceItsFinished(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		helper.setBlock(2, 3, 2, Blocks.GOLD_BLOCK);
		BlockPos gold = helper.absolutePos(new BlockPos(2, 3, 2));
		ChunkAccess chunk = level.getChunk(gold);
		CompoundTag saved = SerializableChunkData.copyOf(level, chunk).write();
		PalettedContainerFactory kinds = PalettedContainerFactory.create(level.registryAccess());
		int[] band = ThinLand.band(level);
		byte[] land = FarLand.thin(level, kinds, saved, band[0], band[1]);
		helper.assertTrue(land.length > 0, "nothing sent for a finished chunk");
		LevelChunkSection[] back = new ThinLand.Reader(level).read(new FriendlyByteBuf(Unpooled.wrappedBuffer(land)), band[0], band[1]);
		BlockState there = back[level.getSectionIndex(gold.getY())].getBlockState(gold.getX() & 15, gold.getY() & 15, gold.getZ() & 15);
		helper.assertTrue(there.is(Blocks.GOLD_BLOCK), "it's " + there + " where the gold is");
		saved.putString("Status", "minecraft:features");
		helper.assertTrue(FarLand.thin(level, kinds, saved, band[0], band[1]).length == 0, "land that isn't finished was sent");
		helper.succeed();
	}
}
