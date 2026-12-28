package com.jaymospowers.power.zfighter.perrito;

import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.solmere.SolmereRegions;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;

/**
 * A little city on an island in a flat sea, written as the real map's game wrote its chunks (1.19.2): streets of stone, a tower of glowstone
 * with a glass top, a chest with something in it, a sign, grass and a tree. The real map is eight hundred megabytes on somebody else's page.
 */
public final class PerritoMade {
	/** The island: this many chunks across, the first at (0, 0); the sea goes {@code SEA} chunks further out. Its street, and how tall the tower is. */
	static final int ISLAND = 6, SEA = 7, STREET = 119, TOWER = 150;

	private PerritoMade() {
	}

	static RegionStorageInfo info() {
		return new RegionStorageInfo("test", ZFighterSpace.DESTS[ZFighterSpace.MAW].level(), "chunk");
	}

	/** Writes the map's region files into {@code raw}. */
	static void write(final Path raw) throws IOException {
		Files.createDirectories(raw);
		for (int x = -SEA; x < ISLAND + SEA; x++) {
			for (int z = -SEA; z < ISLAND + SEA; z++) {
				try (RegionFile file = SolmereRegions.open(info(), raw.resolve("r." + (x >> 5) + "." + (z >> 5) + ".mca"))) {
					SolmereRegions.write(file, new ChunkPos(x, z), chunk(x, z, x >= 0 && z >= 0 && x < ISLAND && z < ISLAND));
				}
			}
		}
	}

	private static CompoundTag chunk(final int cx, final int cz, final boolean land) {
		String[] palette = {"minecraft:air", "minecraft:stone", "minecraft:water", "minecraft:glowstone", "minecraft:glass", "minecraft:chest", "minecraft:oak_sign",
			"minecraft:grass_block", "minecraft:oak_leaves"};
		boolean tower = cx == 2 && cz == 2;
		CompoundTag chunk = new CompoundTag();
		chunk.putInt("DataVersion", 3120);
		chunk.putInt("xPos", cx);
		chunk.putInt("yPos", -4);
		chunk.putInt("zPos", cz);
		chunk.putString("Status", "full");
		chunk.putLong("LastUpdate", 1L);
		chunk.putLong("InhabitedTime", 500L);
		ListTag sections = new ListTag();
		for (int s = -4; s < 20; s++) {
			long[] data = new long[256];
			for (int i = 0; i < 4096; i++) {
				int y = s * 16 + (i >> 8), x = i & 15, z = i >> 4 & 15, block;
				if (!land) {
					block = y <= 42 ? 1 : y <= 62 ? 2 : 0;
				} else if (y < STREET) {
					block = 1;
				} else if (y == STREET) {
					block = tower ? 1 : 7;
				} else if (tower && x >= 4 && x < 12 && z >= 4 && z < 12) {
					block = y <= STREET + TOWER ? y % 5 == 0 ? 4 : 3 : 0;
				} else {
					block = y == STREET + 1 && x == 1 && z == 1 ? 5 : y == STREET + 1 && x == 2 && z == 1 ? 6 : y == STREET + 4 && x == 14 ? 8 : 0;
				}
				data[i / 16] |= (long) block << i % 16 * 4;
			}
			CompoundTag section = new CompoundTag(), states = new CompoundTag(), biomes = new CompoundTag();
			ListTag blocks = new ListTag(), biome = new ListTag();
			for (String name : palette) {
				CompoundTag state = new CompoundTag();
				state.putString("Name", name);
				blocks.add(state);
			}
			states.put("palette", blocks);
			states.putLongArray("data", data);
			biome.add(StringTag.valueOf("minecraft:plains"));
			biomes.put("palette", biome);
			section.putByte("Y", (byte) s);
			section.put("block_states", states);
			section.put("biomes", biomes);
			sections.add(section);
		}
		chunk.put("sections", sections);
		ListTag entities = new ListTag();
		if (land) {
			for (int i = 1; i <= 2; i++) {
				CompoundTag be = new CompoundTag();
				be.putString("id", i == 1 ? "minecraft:chest" : "minecraft:sign");
				be.putInt("x", cx * 16 + i);
				be.putInt("y", STREET + 1);
				be.putInt("z", cz * 16 + 1);
				be.putString("CustomName", "{\"text\":\"somebody's\"}");
				entities.add(be);
			}
		}
		chunk.put("block_entities", entities);
		CompoundTag maps = new CompoundTag();
		maps.putLongArray("OCEAN_FLOOR", heights(land ? STREET + 1 : 43));
		maps.putLongArray("MOTION_BLOCKING", heights(land ? STREET + 1 : 63));
		chunk.put("Heightmaps", maps);
		return chunk;
	}

	/** Every column's first open height, as the game packs them. */
	private static long[] heights(final int y) {
		long[] out = new long[37];
		for (int i = 0; i < 256; i++) {
			out[i / 7] |= (long) (y + 64) << i % 7 * 9;
		}
		return out;
	}
}
