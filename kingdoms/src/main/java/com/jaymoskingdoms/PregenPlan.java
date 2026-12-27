package com.jaymoskingdoms;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * What land is made ahead of time in a world, and in what order (Andy's fast flight picks, 2026-12-27: "Round where you
 * two are first, then on out to 6,000 blocks from spawn"). The world is cut into tiles of one region file
 * ({@link #TILE} blocks), each a few minutes of Chunky's work, so where to go next is asked again every few minutes and
 * nothing is stopped half way to change it. {@link PregenPacing} runs it.
 * <ol>
 * <li>Land within {@link #NEAR} blocks of a place where someone is staying now, nearest first.</li>
 * <li>The same round places they stayed before, the last one first.</li>
 * <li>Everything within {@link #WIDE} blocks of spawn, from the middle out.</li>
 * </ol>
 */
final class PregenPlan {
	/** Blocks along a tile's side: one region file. */
	static final int TILE = 512;
	/** Land this many blocks each way round a place someone stays is made. */
	static final int NEAR = 1500;
	/** Land this many blocks each way round spawn is made. */
	static final int WIDE = 6000;
	/** A stay within this many blocks of a place already kept is that place again. */
	static final int SAME_PLACE = 750;
	/** The most places kept; the longest unvisited goes. */
	static final int MOST_PLACES = 32;

	/** One tile, by its region's numbers. */
	record Tile(int x, int z) {
		/** The tile round the block {@code x, z}. */
		static Tile at(int x, int z) {
			return new Tile(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE));
		}

		int midX() {
			return this.x * TILE + TILE / 2;
		}

		int midZ() {
			return this.z * TILE + TILE / 2;
		}
	}

	/** A block column someone stayed round, or stands at. */
	record Place(int x, int z) {
		private boolean within(int reach, Place other) {
			return Math.abs(this.x - other.x) <= reach && Math.abs(this.z - other.z) <= reach;
		}
	}

	private final Set<Tile> done = new HashSet<>();
	/** Where people have stayed, the last visited at the end. */
	private final List<Place> places = new ArrayList<>();
	/** Someone wrote "off" in the file: nothing is made ahead here. */
	private boolean off;

	boolean off() {
		return this.off;
	}

	List<Place> places() {
		return List.copyOf(this.places);
	}

	/** {@code tile} is made. */
	void made(Tile tile) {
		this.done.add(tile);
	}

	/** Someone is staying at {@code here}: whether that's a place not kept before (one that is becomes the last visited). */
	boolean stay(Place here) {
		for (int i = this.places.size() - 1; i >= 0; i--) {
			if (this.places.get(i).within(SAME_PLACE, here)) {
				this.places.add(this.places.remove(i));
				return false;
			}
		}
		this.places.add(here);
		if (this.places.size() > MOST_PLACES) {
			this.places.removeFirst();
		}
		return true;
	}

	/** The tile to make next with players at {@code players} and spawn at {@code spawn}; null when all of it is made. */
	@Nullable Tile next(Place spawn, List<Place> players) {
		Tile best = null;
		double nearest = Double.MAX_VALUE;
		for (Place place : this.places) {
			// (round places someone is at now, by how far each tile is from that player's place: two players share the work)
			if (players.stream().noneMatch(p -> p.within(SAME_PLACE, place))) {
				continue;
			}
			Tile tile = nearest(place, NEAR);
			if (tile != null && distance(place, tile) < nearest) {
				nearest = distance(place, tile);
				best = tile;
			}
		}
		for (int i = this.places.size() - 1; best == null && i >= 0; i--) {
			best = nearest(this.places.get(i), NEAR);
		}
		return best != null ? best : nearest(spawn, WIDE);
	}

	/** The nearest tile not made yet whose middle is within {@code reach} blocks each way of {@code from}. */
	private @Nullable Tile nearest(Place from, int reach) {
		Tile best = null;
		Tile low = Tile.at(from.x() - reach, from.z() - reach), high = Tile.at(from.x() + reach, from.z() + reach);
		for (int x = low.x(); x <= high.x(); x++) {
			for (int z = low.z(); z <= high.z(); z++) {
				Tile tile = new Tile(x, z);
				if (Math.abs(tile.midX() - from.x()) <= reach && Math.abs(tile.midZ() - from.z()) <= reach && !this.done.contains(tile)
					&& (best == null || distance(from, tile) < distance(from, best))) {
					best = tile;
				}
			}
		}
		return best;
	}

	private static double distance(Place from, Tile tile) {
		return Math.hypot(tile.midX() - from.x(), tile.midZ() - from.z());
	}

	/** What {@code file} says; an empty plan when it isn't there or was written before there were tiles. */
	static PregenPlan read(Path file) throws IOException {
		PregenPlan plan = new PregenPlan();
		if (!Files.exists(file)) {
			return plan;
		}
		for (String line : Files.readAllLines(file)) {
			String[] words = line.trim().split("\\s+");
			if (words[0].equalsIgnoreCase("off")) {
				plan.off = true;
			} else if (words.length == 3 && words[1].matches("-?\\d{1,9}") && words[2].matches("-?\\d{1,9}")) {
				int x = Integer.parseInt(words[1]), z = Integer.parseInt(words[2]);
				if (words[0].equals("place")) {
					plan.places.add(new Place(x, z));
				} else if (words[0].equals("made")) {
					plan.done.add(new Tile(x, z));
				}
			}
		}
		return plan;
	}

	/** Writes it to {@code file}, whole or not at all. */
	void write(Path file) throws IOException {
		List<String> lines = new ArrayList<>();
		lines.add("# Land made ahead of time in this world. Put the word off on a line of its own to stop it.");
		if (this.off) {
			lines.add("off");
		}
		for (Place place : this.places) {
			lines.add("place " + place.x() + " " + place.z());
		}
		for (Tile tile : this.done) {
			lines.add("made " + tile.x() + " " + tile.z());
		}
		Path fresh = file.resolveSibling(file.getFileName() + ".new");
		Files.write(fresh, lines);
		Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
	}
}
