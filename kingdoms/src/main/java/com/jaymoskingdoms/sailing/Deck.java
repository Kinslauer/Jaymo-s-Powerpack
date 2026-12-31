package com.jaymoskingdoms.sailing;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.179) The decks of a crewed ship, in her frame, for her crew to walk about: every place one can stand
 * ({@link Fleet#stations}: her open deck and the place inboard of each gun, not her wheel, and her stairs, ladders,
 * cabins and hold, which are walked through but not stood about in: {@link #open}), each joined to its neighbours a step
 * apart (or a stair's or a ladder's), and the way from one place to another along them. Her crew ride her, so nothing pathfinds
 * on her: they walk her deck by moving their station ({@link Ship#SEAT}) along these paths.
 */
public final class Deck {
	/** The most a neighbouring place may be above or below (blocks): a slab's step, no more. */
	static final double STEP = 0.6;
	/** The most a neighbouring place may be above or below at a stair or a ladder. */
	static final double CLIMB = 1.05;

	/** Every place on her deck (packed cell → where one stands there, in her frame). */
	public final Map<Long, Vec3> places = new HashMap<>();
	/** The place inboard of each gun (packed gun → where its gunner stands). */
	public final Map<Long, Vec3> guns;
	/** The hull this was worked out from. */
	final Hull of;
	/** The cells of her open deck and of her guns' places, and those one climbs at (stairs, ladders). */
	private final LongOpenHashSet open = new LongOpenHashSet(), climbs;

	Deck(Hull of, Fleet.Stations stations) {
		this.of = of;
		this.guns = stations.guns();
		this.climbs = stations.climbs();
		for (Vec3 p : stations.ways()) {
			this.places.put(cell(p), p);
		}
		for (Vec3 p : stations.deck()) {
			this.places.put(cell(p), p);
			this.open.add(cell(p));
		}
		for (Vec3 p : stations.guns().values()) {
			this.places.put(cell(p), p);
			this.open.add(cell(p));
		}
	}

	/** Whether {@code p} is on her open deck (not a stair, a ladder, or below). */
	public boolean open(Vec3 p) {
		return this.open.contains(cell(p));
	}

	/** Whether {@code p} is a stair or a ladder: nobody stops there. */
	public boolean climb(Vec3 p) {
		return this.climbs.contains(cell(p));
	}

	/** {@code ship}'s deck, worked out again only when her hull changes. Null with no hull. */
	public static @Nullable Deck of(Ship ship, Crew crew) {
		Hull h = ship.hull();
		if (h == null) {
			return null;
		}
		if (crew.deck == null || crew.deck.of != h) {
			crew.deck = new Deck(h, Fleet.stations(ship));
		}
		return crew.deck;
	}

	/** Whether {@code p} is at her rail: on her open deck, off her middle line, with no deck outboard of it. */
	public boolean rail(Vec3 p) {
		if (Math.abs(p.x) < 1.0 || !this.open(p) || this.guns.containsValue(p)) {
			return false;
		}
		int side = p.x > 0.0 ? 1 : -1;
		for (int dy = -1; dy <= 1; dy++) {
			if (this.places.containsKey(BlockPos.asLong(Mth.floor(p.x + 0.5) + side, Mth.floor(p.y + 0.01) + dy, Mth.floor(p.z + 0.5)))) {
				return false;
			}
		}
		return true;
	}

	/** Somewhere to sit: on top of a barrel, a chest, a step or a slab ({@code top}, in her frame), from the deck beside it ({@code from}). */
	public record Seat(Vec3 top, Vec3 from) {
	}

	/** How many of the four places beside {@code p} can be stood at too, at its height. */
	public int room(Vec3 p) {
		int n = 0;
		for (Vec3 q : this.neighbours(p)) {
			if (Math.abs(q.y - p.y) < 0.1) {
				n++;
			}
		}
		return n;
	}

	private @Nullable List<Seat> seats;
	/** Beside a mast ({@link #masts}) → the mast. */
	private @Nullable Map<Vec3, Vec3> masts;

	/** Everywhere on her open deck to sit (never on a powder barrel behind a gun). Worked out once. */
	public List<Seat> seats() {
		if (this.seats == null) {
			this.seats = new ArrayList<>();
			for (int i = 0; i < this.of.pieces.size(); i++) {
				Ship.Piece p = this.of.pieces.get(i);
				BlockState state = p.blockState();
				double top;
				if (state.getBlock() instanceof BarrelBlock || state.getBlock() instanceof ChestBlock || state.getBlock() instanceof ComposterBlock) {
					top = this.of.hi[i];
				} else if (state.getBlock() instanceof StairBlock && state.getValue(StairBlock.HALF) == Half.BOTTOM
					|| state.getBlock() instanceof SlabBlock && this.of.hi[i] < 0.9F) {
					top = 0.5;
				} else {
					continue;
				}
				if (!Fleet.clear(this.of, p.x(), p.y() + 1, p.z())) {
					continue;
				}
				Vec3 from = null;
				boolean powder = false;
				for (int[] s : STEPS) {
					int beside = this.of.at(p.x() + s[0], p.y(), p.z() + s[1]);
					powder |= beside >= 0 && this.of.pieces.get(beside).blockState().getBlock() instanceof ShipCannonBlock;
					Vec3 there = this.places.get(BlockPos.asLong(p.x() + s[0], p.y(), p.z() + s[1]));
					if (there != null && this.open(there) && !this.guns.containsValue(there)) {
						from = there;
					}
				}
				if (from != null && !powder) {
					this.seats.add(new Seat(new Vec3(p.x(), p.y() + top, p.z()), from));
				}
			}
		}
		return this.seats;
	}

	/** A mast stands at least this many blocks over her deck. */
	private static final int MAST = 6;

	/** The places on her open deck beside a mast, where her sails are worked from. Worked out once. */
	public List<Vec3> masts() {
		return new ArrayList<>(this.mastMap().keySet());
	}

	/** The mast beside {@code at} (one of {@link #masts}), or null. */
	public @Nullable Vec3 mast(Vec3 at) {
		return this.mastMap().get(at);
	}

	private Map<Vec3, Vec3> mastMap() {
		if (this.masts == null) {
			this.masts = new HashMap<>();
			for (Vec3 p : this.places.values()) {
				if (!this.open(p) || this.guns.containsValue(p)) {
					continue;
				}
				int x = Mth.floor(p.x + 0.5), y = Mth.floor(p.y + 0.01), z = Mth.floor(p.z + 0.5);
				for (int[] s : STEPS) {
					int up = 0;
					while (up < MAST) {
						int i = this.of.at(x + s[0], y + up, z + s[1]);
						if (i < 0 || this.of.hi[i] < 0.5F || this.of.pieces.get(i).blockState().is(net.minecraft.tags.BlockTags.WOOL)
							|| this.of.pieces.get(i).blockState().getBlock() instanceof SailBlock) {
							break;
						}
						up++;
					}
					if (up == MAST) {
						this.masts.put(p, new Vec3(x + s[0], p.y, z + s[1]));
						break;
					}
				}
			}
		}
		return this.masts;
	}

	public static long cell(Vec3 p) {
		return BlockPos.asLong(Mth.floor(p.x + 0.5), Mth.floor(p.y + 0.01), Mth.floor(p.z + 0.5));
	}

	/** The place nearest {@code at} (in her frame), or null with none. */
	public @Nullable Vec3 nearest(Vec3 at) {
		Vec3 best = null;
		double bestD = Double.MAX_VALUE;
		for (Vec3 p : this.places.values()) {
			double d = p.distanceToSqr(at);
			if (d < bestD) {
				best = p;
				bestD = d;
			}
		}
		return best;
	}

	/** The places a step from {@code p}: those beside it at much the same height, or up or down a stair or a ladder. */
	private List<Vec3> neighbours(Vec3 p) {
		List<Vec3> out = new ArrayList<>(4);
		int x = Mth.floor(p.x + 0.5), z = Mth.floor(p.z + 0.5), y = Mth.floor(p.y + 0.01);
		boolean climb = this.climbs.contains(BlockPos.asLong(x, y, z));
		for (int[] s : STEPS) {
			for (int dy = -1; dy <= 1; dy++) {
				long cell = BlockPos.asLong(x + s[0], y + dy, z + s[1]);
				Vec3 n = this.places.get(cell);
				if (n != null && Math.abs(n.y - p.y) <= (climb || this.climbs.contains(cell) ? CLIMB : STEP)) {
					out.add(n);
				}
			}
		}
		for (int dy = -1; dy <= 1; dy += 2) {
			// (up or down a ladder's own cells)
			long cell = BlockPos.asLong(x, y + dy, z);
			Vec3 n = this.places.get(cell);
			if (n != null && (climb || this.climbs.contains(cell))) {
				out.add(n);
			}
		}
		return out;
	}

	private static final int[][] STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

	/**
	 * The way along her deck from {@code from} (where one stands now, in her frame) to {@code to}: each place to walk
	 * through in turn, ending at {@code to}. Empty if one's there already; null if there's no way.
	 */
	public @Nullable List<Vec3> path(Vec3 from, Vec3 to) {
		Vec3 start = this.nearest(from);
		if (start == null || !this.places.containsKey(cell(to))) {
			return null;
		}
		Vec3 goal = this.places.get(cell(to));
		Map<Vec3, Vec3> came = new HashMap<>();
		ArrayDeque<Vec3> open = new ArrayDeque<>();
		came.put(start, start);
		open.add(start);
		while (!open.isEmpty()) {
			Vec3 p = open.poll();
			if (p == goal) {
				ArrayList<Vec3> way = new ArrayList<>();
				for (Vec3 q = p; q != start; q = came.get(q)) {
					way.add(0, q);
				}
				if (start.distanceToSqr(from) > 0.01) {
					way.add(0, start);
				}
				return way;
			}
			for (Vec3 n : this.neighbours(p)) {
				if (!came.containsKey(n)) {
					came.put(n, p);
					open.add(n);
				}
			}
		}
		return null;
	}

	/** Every place one can walk to from {@code from} (where one stands now, in her frame). */
	public List<Vec3> reachable(Vec3 from) {
		List<Vec3> out = new ArrayList<>();
		Vec3 start = this.nearest(from);
		if (start == null) {
			return out;
		}
		Map<Vec3, Boolean> seen = new HashMap<>();
		ArrayDeque<Vec3> open = new ArrayDeque<>();
		seen.put(start, true);
		open.add(start);
		while (!open.isEmpty()) {
			Vec3 p = open.poll();
			out.add(p);
			for (Vec3 n : this.neighbours(p)) {
				if (seen.putIfAbsent(n, true) == null) {
					open.add(n);
				}
			}
		}
		return out;
	}
}
