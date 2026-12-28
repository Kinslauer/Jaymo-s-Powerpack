package com.jaymospowers.power.zfighter.perrito;

import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.solmere.SolmereRegions;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;

/**
 * Makes the downloaded city's region files into the Maw's own ground, a chunk at a time, before the game ever reads them (the
 * game then brings each chunk up to date itself, as it loads): the open sea left behind and the rest moved to its place
 * ({@link PerritoPlan}), every chunk ruined ({@link PerritoRuin}), with the Maw's own air over it ({@link #BIOME}). Nothing that
 * lived, hung or was written there comes along, and what stood full stands empty. A chunk with a gap beside it is marked so the
 * Maw's ground leans to meet it, as Solmere's homeland is ({@link SolmereRegions}).
 */
final class PerritoRegions {
	static final String BIOME = "jaymospowers:los_perrito";
	private static final int MIN_Y = -64, SECTIONS = 24, CELLS = 4096;
	/** What rubble is made of. */
	private static final String[] RUBBLE = {"minecraft:cobblestone", "minecraft:gravel", "minecraft:andesite", "minecraft:gravel"};
	/** What the map's chunks remember that means nothing here (ticks and light are the game's to make again). */
	private static final String[] FORGOTTEN = {"Heightmaps", "isLightOn", "Lights", "blending_data", "below_zero_retrogen", "carving_mask", "CarvingMasks",
		"UpgradeData", "PostProcessing", "block_ticks", "fluid_ticks", "ToBeTicked", "LiquidsToBeTicked", "entities"};

	/** What came of it: chunks kept, left behind, marked for blending. */
	record Tally(int kept, int left, int blended) {
	}

	private PerritoRegions() {
	}

	private static RegionStorageInfo info() {
		return new RegionStorageInfo("los_perrito", ZFighterSpace.DESTS[ZFighterSpace.MAW].level(), "chunk");
	}

	/** Reads through {@code raw}'s region files and settles what comes and where it goes. {@code step} is called after every file. */
	static PerritoPlan.Plan survey(Path raw, BooleanSupplier cancelled, Runnable step) throws IOException {
		Map<Long, PerritoPlan.Seen> seen = new HashMap<>();
		RegionStorageInfo info = info();
		for (Path file : SolmereRegions.files(raw)) {
			SolmereRegions.each(info, file, cancelled, (pos, in) -> {
				PerritoPlan.Seen chunk = seen(in);
				if (chunk != null) {
					seen.put(PerritoPlan.key(pos.x(), pos.z()), chunk);
				}
			});
			step.run();
		}
		PerritoPlan.Plan plan = PerritoPlan.plan(seen);
		if (plan == null) {
			throw new IOException("There is no city in the map's " + seen.size() + " chunks");
		}
		return plan;
	}

	/** What a chunk is like from its height maps alone, or null if the map's game never finished it. */
	private static PerritoPlan.Seen seen(DataInputStream in) throws IOException {
		CollectFields fields = new CollectFields(new FieldSelector(StringTag.TYPE, "Status"), new FieldSelector("Heightmaps", LongArrayTag.TYPE, "OCEAN_FLOOR"),
			new FieldSelector("Heightmaps", LongArrayTag.TYPE, "MOTION_BLOCKING"));
		NbtIo.parse(in, fields, NbtAccounter.unlimitedHeap());
		if (!(fields.getResult() instanceof CompoundTag tag) || !full(tag)) {
			return null;
		}
		CompoundTag maps = tag.getCompoundOrEmpty("Heightmaps");
		long[] floor = maps.getLongArray("OCEAN_FLOOR").orElse(null), top = maps.getLongArray("MOTION_BLOCKING").orElse(null);
		if (floor == null || top == null || floor.length != 37 || top.length != 37) {
			return new PerritoPlan.Seen(256, 64, 0);
		}
		int[] dry = new int[256];
		int n = 0;
		for (int i = 0; i < 256; i++) {
			int f = height(floor, i), t = height(top, i);
			// (over open water the first thing that stops you is the water, well over the sea's bed)
			if (f >= t - 1) {
				dry[n++] = MIN_Y + f - 1;
			}
		}
		if (n == 0) {
			return new PerritoPlan.Seen(0, 0, 0);
		}
		Arrays.sort(dry, 0, n);
		int low = dry[n / 5], tall = 0;
		for (int i = 0; i < n; i++) {
			tall += dry[i] > low + 5 ? 1 : 0;
		}
		return new PerritoPlan.Seen(n, low, tall);
	}

	/** Older games wrote "full" with no name before it. */
	static boolean full(CompoundTag chunk) {
		String status = chunk.getStringOr("Status", "");
		return status.equals("minecraft:full") || status.equals("full");
	}

	private static int height(long[] map, int i) {
		return (int)(map[i / 7] >> i % 7 * 9) & 511;
	}

	/** Writes the ruined city's region files into {@code out}, each file of {@code raw} deleted once it is worked through. */
	static Tally rewrite(Path raw, Path out, PerritoPlan.Plan plan, BooleanSupplier cancelled, Runnable step) throws IOException {
		RegionStorageInfo info = info();
		Files.createDirectories(out);
		int[] n = new int[3];
		for (Path file : SolmereRegions.files(raw)) {
			// (moved by whole chunks, one of the map's files lies across as many as four of ours)
			Map<Long, RegionFile> open = new HashMap<>();
			try {
				SolmereRegions.each(info, file, cancelled, (pos, in) -> {
					if (!plan.kept().contains(PerritoPlan.key(pos.x(), pos.z()))) {
						n[1]++;
						return;
					}
					ChunkPos to = new ChunkPos(pos.x() + plan.dx(), pos.z() + plan.dz());
					CompoundTag chunk = ruined(NbtIo.read(in), pos, to, plan);
					if (edge(plan, pos)) {
						chunk = SolmereRegions.blend(chunk);
						n[2]++;
					}
					long key = PerritoPlan.key(to.x() >> 5, to.z() >> 5);
					RegionFile region = open.get(key);
					if (region == null) {
						region = SolmereRegions.open(info, out.resolve("r." + (to.x() >> 5) + "." + (to.z() >> 5) + ".mca"));
						open.put(key, region);
					}
					SolmereRegions.write(region, to, chunk);
					n[0]++;
				});
			} finally {
				for (RegionFile region : open.values()) {
					region.close();
				}
			}
			Files.delete(file);
			step.run();
		}
		return new Tally(n[0], n[1], n[2]);
	}

	private static boolean edge(PerritoPlan.Plan plan, ChunkPos pos) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (!plan.kept().contains(PerritoPlan.key(pos.x() + dx, pos.z() + dz))) {
					return true;
				}
			}
		}
		return false;
	}

	// ---- one chunk --------------------------------------------------------------------------------------------------

	/** The blocks of one chunk, numbered as they come up. 0 is air. */
	private static final class Blocks {
		final Map<CompoundTag, Short> numbers = new HashMap<>();
		final List<CompoundTag> states = new ArrayList<>();
		byte[] kinds = new byte[64];

		Blocks() {
			number(named("minecraft:air"));
		}

		short number(CompoundTag state) {
			Short known = numbers.get(state);
			if (known != null) {
				return known;
			}
			short number = (short)states.size();
			states.add(state);
			numbers.put(state, number);
			if (number >= kinds.length) {
				kinds = Arrays.copyOf(kinds, kinds.length * 2);
			}
			kinds[number] = PerritoRuin.kind(state.getStringOr("Name", "minecraft:air"));
			return number;
		}
	}

	private static CompoundTag named(String block) {
		CompoundTag state = new CompoundTag();
		state.putString("Name", block);
		return state;
	}

	/** A block of the map's as it is in the ruin: another block, or the same one dry and unlit. */
	private static CompoundTag turned(CompoundTag state) {
		String name = state.getStringOr("Name", "minecraft:air"), into = PerritoRuin.turned(name);
		if (!into.equals(name)) {
			CompoundTag other = named(into);
			if (into.endsWith("carved_pumpkin")) {
				state.getCompound("Properties").ifPresent(p -> other.put("Properties", p));
			}
			return other;
		}
		CompoundTag properties = state.getCompoundOrEmpty("Properties");
		for (String off : new String[] {"waterlogged", "lit", "powered"}) {
			if (properties.getStringOr(off, "").equals("true")) {
				properties.putString(off, "false");
			}
		}
		return state;
	}

	/** The map's chunk {@code from} as the Maw's chunk {@code to}, in the map's own old format. */
	static CompoundTag ruined(CompoundTag chunk, ChunkPos from, ChunkPos to, PerritoPlan.Plan plan) {
		Blocks blocks = new Blocks();
		short[] rubble = new short[RUBBLE.length];
		for (int i = 0; i < rubble.length; i++) {
			rubble[i] = blocks.number(named(RUBBLE[i]));
		}
		short[] cells = new short[SECTIONS * CELLS];
		for (Tag tag : chunk.getListOrEmpty("sections")) {
			if (tag instanceof CompoundTag section) {
				int index = section.getByteOr("Y", (byte)-100) - (MIN_Y >> 4);
				if (index >= 0 && index < SECTIONS) {
					read(section.getCompoundOrEmpty("block_states"), blocks, cells, index * CELLS);
				}
			}
		}
		short[] was = cells.clone();
		PerritoRuin.work(cells, blocks.kinds, from.x(), from.z(), MIN_Y, plan::street, rubble);

		for (String key : FORGOTTEN) {
			chunk.remove(key);
		}
		chunk.putInt("xPos", to.x());
		chunk.putInt("zPos", to.z());
		chunk.putInt("yPos", MIN_Y >> 4);
		chunk.putLong("InhabitedTime", 0L);
		CompoundTag structures = new CompoundTag();
		structures.put("starts", new CompoundTag());
		structures.put("References", new CompoundTag());
		chunk.put("structures", structures);
		ListTag sections = new ListTag();
		for (int index = 0; index < SECTIONS; index++) {
			CompoundTag section = new CompoundTag();
			section.putByte("Y", (byte)(index + (MIN_Y >> 4)));
			section.put("block_states", write(blocks, cells, index * CELLS));
			CompoundTag biomes = new CompoundTag();
			ListTag one = new ListTag();
			one.add(StringTag.valueOf(BIOME));
			biomes.put("palette", one);
			section.put("biomes", biomes);
			sections.add(section);
		}
		chunk.put("sections", sections);
		ListTag kept = new ListTag();
		for (Tag tag : chunk.getListOrEmpty("block_entities")) {
			if (!(tag instanceof CompoundTag be)) {
				continue;
			}
			int x = be.getIntOr("x", 0), y = be.getIntOr("y", 0), z = be.getIntOr("z", 0), layer = y - MIN_Y;
			if (x >> 4 != from.x() || z >> 4 != from.z() || layer < 0 || layer >= SECTIONS * 16) {
				continue;
			}
			int at = layer * 256 + (z & 15) * 16 + (x & 15);
			// (a sign's or a banner's block was air already; whatever was in a chest or written on it stays behind)
			if (cells[at] != 0 && cells[at] == was[at]) {
				CompoundTag bare = new CompoundTag();
				bare.putString("id", be.getStringOr("id", ""));
				bare.putInt("x", x + (to.x() - from.x()) * 16);
				bare.putInt("y", y);
				bare.putInt("z", z + (to.z() - from.z()) * 16);
				kept.add(bare);
			}
		}
		chunk.put("block_entities", kept);
		return chunk;
	}

	private static void read(CompoundTag states, Blocks blocks, short[] cells, int at) {
		ListTag palette = states.getListOrEmpty("palette");
		if (palette.isEmpty()) {
			return;
		}
		short[] numbers = new short[palette.size()];
		for (int i = 0; i < numbers.length; i++) {
			numbers[i] = palette.get(i) instanceof CompoundTag state ? blocks.number(turned(state)) : 0;
		}
		long[] data = states.getLongArray("data").orElse(null);
		int bits = bits(numbers.length), each = 64 / bits;
		if (data == null || data.length < (CELLS + each - 1) / each) {
			Arrays.fill(cells, at, at + CELLS, numbers[0]);
			return;
		}
		long mask = (1L << bits) - 1L;
		for (int i = 0; i < CELLS; i++) {
			int number = (int)(data[i / each] >>> i % each * bits & mask);
			cells[at + i] = number < numbers.length ? numbers[number] : 0;
		}
	}

	private static CompoundTag write(Blocks blocks, short[] cells, int at) {
		CompoundTag states = new CompoundTag();
		ListTag palette = new ListTag();
		int[] places = new int[blocks.states.size()];
		for (int i = 0; i < CELLS; i++) {
			int number = cells[at + i];
			if (places[number] == 0) {
				palette.add(blocks.states.get(number).copy());
				places[number] = palette.size();
			}
		}
		states.put("palette", palette);
		if (palette.size() > 1) {
			int bits = bits(palette.size()), each = 64 / bits;
			long[] data = new long[(CELLS + each - 1) / each];
			for (int i = 0; i < CELLS; i++) {
				data[i / each] |= (long)(places[cells[at + i]] - 1) << i % each * bits;
			}
			states.putLongArray("data", data);
		}
		return states;
	}

	/** How many bits a block's number takes in a section with this many blocks in it. */
	private static int bits(int palette) {
		return Math.max(4, 32 - Integer.numberOfLeadingZeros(palette - 1));
	}
}
