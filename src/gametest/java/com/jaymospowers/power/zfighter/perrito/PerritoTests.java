package com.jaymospowers.power.zfighter.perrito;

import com.jaymospowers.power.zfighter.solmere.SolmereRegions;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;

/** Los Perrito, on its way from its own map to the Maw: moved, dried out, emptied and broken, a little made-up map standing in for the real one. */
public class PerritoTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(String.format(Locale.ROOT, what, args));
		}
	}

	private static void delete(final Path dir) throws IOException {
		if (Files.isDirectory(dir)) {
			try (var files = Files.walk(dir)) {
				for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
					Files.delete(file);
				}
			}
		}
	}

	private static CompoundTag read(final Path dir, final int x, final int z) throws IOException {
		Path file = dir.resolve("r." + (x >> 5) + "." + (z >> 5) + ".mca");
		if (!Files.exists(file)) {
			return null;
		}
		try (RegionFile region = SolmereRegions.open(PerritoMade.info(), file); DataInputStream in = region.getChunkDataInputStream(new ChunkPos(x, z))) {
			return in == null ? null : NbtIo.read(in);
		}
	}

	@GameTest
	public void theMawHasItsAir(final GameTestHelper helper) {
		check(helper, helper.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).containsKey(Identifier.parse(PerritoRegions.BIOME)), "the city's own air should be there");
		check(helper, "r.-7.3.mca".equals(PerritoMap.regionFile("Los Perrito/region/r.-7.3.mca")) && PerritoMap.regionFile("Los Perrito/DIM-1/region/r.0.0.mca") == null
			&& PerritoMap.regionFile("Los Perrito/entities/r.0.0.mca") == null && PerritoMap.regionFile("Los Perrito/region/../r.0.0.mca") == null, "only the city's own ground is taken");
		PerritoMap.Place place = new PerritoMap.Place(40, -3, 90, 7, 44, -36);
		check(helper, place.equals(PerritoMap.Place.read(List.of("whose map it is", place.line()))), "where it lies should be read as it was written");
		helper.succeed();
	}

	@GameTest
	public void theCityComesRuined(final GameTestHelper helper) throws IOException {
		Path dir = Files.createTempDirectory("los_perrito_test"), raw = dir.resolve("raw"), out = dir.resolve("out");
		try {
			PerritoMade.write(raw);
			PerritoPlan.Plan plan = PerritoRegions.survey(raw, () -> false, () -> {
			});
			int wide = PerritoMade.ISLAND + 2 * PerritoPlan.SHORE;
			check(helper, plan.kept().size() == wide * wide, "the island and a strip of its sea bed should come, not %s chunks", plan.kept().size());
			check(helper, plan.minX() == PerritoPlan.WEST && plan.maxX() == PerritoPlan.WEST + wide - 1 && Math.abs(plan.minZ() + plan.maxZ()) <= 1, "it should lie east of the middle: %s", plan.minX());
			PerritoRegions.Tally tally = PerritoRegions.rewrite(raw, out, plan, () -> false, () -> {
			});
			check(helper, tally.kept() == wide * wide && tally.blended() == 4 * wide - 4, "every chunk along the edge should lean: %s", tally);
			check(helper, SolmereRegions.files(raw).isEmpty(), "the map as it came isn't kept");
			int x = plan.dx() + 1, z = plan.dz() + 1;
			CompoundTag chunk = read(out, x, z);
			check(helper, chunk != null && chunk.getIntOr("xPos", 0) == x && chunk.getIntOr("zPos", 0) == z, "a chunk should know where it is now");
			String all = chunk.toString();
			for (String gone : List.of("minecraft:water", "minecraft:oak_leaves", "minecraft:oak_sign", "minecraft:grass_block", "minecraft:plains", "somebody", "minecraft:sign")) {
				check(helper, !all.contains(gone), "%s should have stayed behind", gone);
			}
			check(helper, all.contains(PerritoRegions.BIOME) && all.contains("minecraft:coarse_dirt"), "the ground should be the Maw's");
			for (Tag tag : chunk.getListOrEmpty("block_entities")) {
				check(helper, tag instanceof CompoundTag be && be.size() == 4 && be.getIntOr("x", 0) == x * 16 + 1, "a chest should stand empty where it stood: %s", tag);
			}
			check(helper, !read(out, plan.dx() + 2, plan.dz() + 2).toString().contains("minecraft:glowstone"), "nothing should shine");
			check(helper, read(out, plan.dx() - PerritoPlan.SHORE, plan.dz()).contains("blending_data") && !chunk.contains("blending_data"), "the edge should be marked, and only the edge");
			check(helper, read(out, PerritoPlan.WEST - 1, z) == null, "the open sea should have stayed behind");
		} finally {
			delete(dir);
		}
		helper.succeed();
	}

	/** A city that waited for a restart is laid round what's been made since, not over it. */
	@GameTest
	public void nothingMadeIsWrittenOver(final GameTestHelper helper) throws IOException {
		Path dir = Files.createTempDirectory("los_perrito_test"), waiting = dir.resolve(PerritoMap.INCOMING).resolve("region"), there = dir.resolve("region");
		try {
			Files.createDirectories(waiting);
			Files.createDirectories(there);
			for (int x = 40; x < 43; x++) {
				put(waiting, x, "full", "city");
			}
			put(there, 40, "minecraft:full", "somebody's");
			put(there, 41, "minecraft:noise", "half made");
			Files.writeString(dir.resolve(PerritoMap.INCOMING).resolve(PerritoMap.MARKER), "place 40 0 42 0 40 0\n");
			PerritoMap.lay(dir);
			check(helper, read(there, 40, 0).getStringOr("whose", "").equals("somebody's"), "a finished chunk should be left alone");
			check(helper, read(there, 41, 0).getStringOr("whose", "").equals("city") && read(there, 42, 0).getStringOr("whose", "").equals("city"), "the rest should be the city's");
			check(helper, Files.exists(dir.resolve(PerritoMap.MARKER)) && !Files.exists(dir.resolve(PerritoMap.INCOMING)), "and then it's laid, once");
		} finally {
			delete(dir);
		}
		helper.succeed();
	}

	private static void put(final Path dir, final int x, final String status, final String whose) throws IOException {
		CompoundTag chunk = new CompoundTag();
		chunk.putString("Status", status);
		chunk.putString("whose", whose);
		try (RegionFile file = SolmereRegions.open(PerritoMade.info(), dir.resolve("r." + (x >> 5) + ".0.mca"))) {
			SolmereRegions.write(file, new ChunkPos(x, 0), chunk);
		}
	}

	/** Most towers are broken off, some stand, and a street is still a street. */
	@GameTest
	public void theCityIsBrokenNotFlattened(final GameTestHelper helper) {
		int whole = 0, low = 0, all = 0;
		for (int x = 0; x < 4000; x += 13) {
			for (int z = 0; z < 4000; z += 37) {
				double limit = PerritoRuin.limit(x, z, 64);
				whole += limit > 1000.0 ? 1 : 0;
				low += limit < 64 + 60 ? 1 : 0;
				all++;
				check(helper, limit >= 64 + PerritoRuin.LOWEST, "nothing should be cut into the street at %s %s", x, z);
			}
		}
		check(helper, whole > all / 20 && whole < all / 2 && low > all / 4, "of %s: %s whole, %s low", all, whole, low);
		helper.succeed();
	}
}
