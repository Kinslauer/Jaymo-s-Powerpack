package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;

/**
 * Makes a downloaded world's region files fit to be the middle of ours, a chunk at a time, before the game ever reads them
 * (the game then brings each chunk up to date itself, as it loads):
 * <ul>
 * <li>Chunks the map's own game never finished are left out, so our world makes that ground instead.</li>
 * <li>A chunk with such a gap beside it is marked for blending, so the new sea bed and land lean to meet its edge instead of
 * standing against it as a cliff. It is brought up to date here first: the game strikes the mark off any older chunk that
 * isn't the Overworld's.</li>
 * <li>Command blocks, open Nether portals and monster spawners become air ({@link #AIRED}), and the ruins and villages the
 * map's game had marked there are forgotten: nothing of the pack's should take its cities for one.</li>
 * <li>The map's own villagers, traders, golems and monsters stay behind, with whatever lay dropped ({@link #LEFT_BEHIND}). Its
 * animals and its carts of goods come.</li>
 * </ul>
 */
public final class SolmereRegions {
	static final Set<String> AIRED = Set.of("minecraft:command_block", "minecraft:chain_command_block", "minecraft:repeating_command_block",
		"minecraft:nether_portal", "minecraft:spawner");
	static final Set<String> LEFT_BEHIND = Set.of("minecraft:villager", "minecraft:wandering_trader", "minecraft:trader_llama", "minecraft:iron_golem",
		"minecraft:falling_block", "minecraft:item", "minecraft:experience_orb", "minecraft:drowned", "minecraft:enderman", "minecraft:elder_guardian",
		"minecraft:guardian", "minecraft:zombie", "minecraft:zombie_villager", "minecraft:skeleton", "minecraft:creeper", "minecraft:spider",
		"minecraft:cave_spider", "minecraft:witch", "minecraft:slime", "minecraft:phantom", "minecraft:pillager", "minecraft:bogged", "minecraft:breeze",
		"minecraft:command_block_minecart", "minecraft:spawner_minecart", "minecraft:tnt_minecart");
	/** The sections (16 blocks high) our world's height runs over, as the blending mark gives them: from -64 up to 320. */
	static final int MIN_SECTION = -4, MAX_SECTION = 20;
	private static final String FULL = "minecraft:full";
	private static final Pattern NAME = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");

	/** What came through: chunks kept, left out, marked for blending; blocks' entries turned to air; entities kept, left behind. */
	public record Tally(int kept, int left, int blended, int aired, int entities, int behind) {
	}

	private SolmereRegions() {
	}

	/**
	 * Rewrites {@code raw/region} and {@code raw/entities} into {@code out/region} and {@code out/entities}. {@code step} is
	 * called after every file, twice over the regions; stops with an exception once {@code cancelled} says so.
	 */
	public static Tally rewrite(Path raw, Path out, BooleanSupplier cancelled, Runnable step) throws IOException {
		RegionStorageInfo info = new RegionStorageInfo("solmere", Solmere.LEVEL, "chunk");
		Set<Long> full = new HashSet<>();
		List<Path> regions = files(raw.resolve("region"));
		for (Path file : regions) {
			each(info, file, cancelled, (pos, in) -> {
				CollectFields status = new CollectFields(new FieldSelector(StringTag.TYPE, "Status"));
				NbtIo.parse(in, status, NbtAccounter.unlimitedHeap());
				if (status.getResult() instanceof CompoundTag tag && FULL.equals(tag.getStringOr("Status", ""))) {
					full.add(pos.pack());
				}
			});
			step.run();
		}
		int[] n = new int[6];
		Files.createDirectories(out.resolve("region"));
		for (Path file : regions) {
			try (RegionFile to = open(info, out.resolve("region").resolve(file.getFileName().toString()))) {
				each(info, file, cancelled, (pos, in) -> {
					if (!full.contains(pos.pack())) {
						n[1]++;
						return;
					}
					CompoundTag chunk = NbtIo.read(in);
					n[3] += clean(chunk);
					if (edge(full, pos)) {
						chunk = blend(chunk);
						n[2]++;
					}
					write(to, pos, chunk);
					n[0]++;
				});
			}
			step.run();
		}
		Files.createDirectories(out.resolve("entities"));
		for (Path file : files(raw.resolve("entities"))) {
			try (RegionFile to = open(info, out.resolve("entities").resolve(file.getFileName().toString()))) {
				each(info, file, cancelled, (pos, in) -> {
					if (!full.contains(pos.pack())) {
						return;
					}
					CompoundTag chunk = NbtIo.read(in);
					ListTag kept = new ListTag();
					for (Tag tag : chunk.getListOrEmpty("Entities")) {
						if (tag instanceof CompoundTag entity && !LEFT_BEHIND.contains(entity.getStringOr("id", ""))) {
							kept.add(entity);
							n[4]++;
						} else {
							n[5]++;
						}
					}
					if (!kept.isEmpty()) {
						chunk.put("Entities", kept);
						write(to, pos, chunk);
					}
				});
			}
			step.run();
		}
		return new Tally(n[0], n[1], n[2], n[3], n[4], n[5]);
	}

	/** Whether any chunk round {@code pos} is not among the {@code full} ones. */
	static boolean edge(Set<Long> full, ChunkPos pos) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (!full.contains(ChunkPos.pack(pos.x() + dx, pos.z() + dz))) {
					return true;
				}
			}
		}
		return false;
	}

	/** {@link #AIRED} out of {@code chunk}'s blocks, their block entities with them, and its marked structures forgotten. How many palette entries turned. */
	static int clean(CompoundTag chunk) {
		int turned = 0;
		for (Tag tag : chunk.getListOrEmpty("sections")) {
			if (tag instanceof CompoundTag section) {
				for (Tag entry : section.getCompoundOrEmpty("block_states").getListOrEmpty("palette")) {
					if (entry instanceof CompoundTag state && AIRED.contains(state.getStringOr("Name", ""))) {
						state.putString("Name", "minecraft:air");
						state.remove("Properties");
						turned++;
					}
				}
			}
		}
		if (turned > 0) {
			ListTag kept = new ListTag();
			for (Tag tag : chunk.getListOrEmpty("block_entities")) {
				if (tag instanceof CompoundTag be && !AIRED.contains(blockOf(be.getStringOr("id", "")))) {
					kept.add(be);
				}
			}
			chunk.put("block_entities", kept);
		}
		CompoundTag structures = new CompoundTag();
		structures.put("starts", new CompoundTag());
		structures.put("References", new CompoundTag());
		chunk.put("structures", structures);
		return turned;
	}

	/** A spawner's block entity goes by another name than its block. */
	private static String blockOf(String blockEntity) {
		return blockEntity.equals("minecraft:mob_spawner") ? "minecraft:spawner" : blockEntity;
	}

	/** {@code chunk} in today's format, marked as old ground that new ground beside it must lean to meet. */
	public static CompoundTag blend(CompoundTag chunk) {
		int now = SharedConstants.getCurrentVersion().dataVersion().version();
		CompoundTag context = new CompoundTag();
		context.putString("dimension", Level.OVERWORLD.identifier().toString());
		SimpleRegionStorage.injectDatafixingContext(chunk, context);
		CompoundTag today = DataFixTypes.CHUNK.update(DataFixers.getDataFixer(), chunk, NbtUtils.getDataVersion(chunk, -1), now);
		today.remove("__context");
		NbtUtils.addDataVersion(today, now);
		CompoundTag blending = new CompoundTag();
		blending.putInt("min_section", MIN_SECTION);
		blending.putInt("max_section", MAX_SECTION);
		today.put("blending_data", blending);
		return today;
	}

	// ---- region files (Los Perrito's are worked through with these too: PerritoRegions) -----------------------------

	public interface Visit {
		void at(ChunkPos pos, DataInputStream in) throws IOException;
	}

	public static List<Path> files(Path dir) throws IOException {
		if (!Files.isDirectory(dir)) {
			return List.of();
		}
		try (var list = Files.list(dir)) {
			return new ArrayList<>(list.filter(p -> NAME.matcher(p.getFileName().toString()).matches()).sorted().toList());
		}
	}

	public static RegionFile open(RegionStorageInfo info, Path file) throws IOException {
		return new RegionFile(info, file, file.getParent(), false);
	}

	/** Every chunk in {@code file}, one at a time; one that can't be read is passed over (and so made afresh by our world). */
	public static void each(RegionStorageInfo info, Path file, BooleanSupplier cancelled, Visit visit) throws IOException {
		Matcher name = NAME.matcher(file.getFileName().toString());
		if (!name.matches() || Files.size(file) == 0) {
			return;
		}
		int rx = Integer.parseInt(name.group(1)), rz = Integer.parseInt(name.group(2));
		try (RegionFile from = open(info, file)) {
			for (int i = 0; i < 1024; i++) {
				if (cancelled.getAsBoolean()) {
					throw new IOException("The world closed while the map was being placed");
				}
				ChunkPos pos = new ChunkPos((rx << 5) + (i & 31), (rz << 5) + (i >> 5));
				try (DataInputStream in = from.getChunkDataInputStream(pos)) {
					if (in != null) {
						visit.at(pos, in);
					}
				} catch (Unwritten e) {
					throw e.getCause();
				} catch (IOException | RuntimeException e) {
					JaymosPowers.LOGGER.warn("Couldn't read the map's chunk {}; it is left out", pos, e);
				}
			}
		}
	}

	/** A failure to write ours (a full disk), told apart from a chunk of the map's that won't read. */
	private static final class Unwritten extends UncheckedIOException {
		Unwritten(IOException cause) {
			super(cause);
		}
	}

	public static void write(RegionFile to, ChunkPos pos, CompoundTag chunk) {
		try (DataOutputStream out = to.getChunkDataOutputStream(pos)) {
			NbtIo.write(chunk, out);
		} catch (IOException e) {
			throw new Unwritten(e);
		}
	}
}
