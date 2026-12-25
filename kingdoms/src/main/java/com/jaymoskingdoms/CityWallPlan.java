package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.jspecify.annotations.Nullable;

/**
 * The plan of a city wall ({@link CityWalls}): where the ring runs, how high its walk stands, where its gates and towers
 * are, and what goes in every block of it. Only numbers, no game types, so it can be laid out and looked at outside the
 * game.
 * <p>
 * The ring is measured on {@link #SPOKES} spokes out from the city's middle: each has the wall's inner face's distance
 * ({@link #r}) and the height of the walk's floor ({@link #top}). Across the ring, from the inside out: the inner skin,
 * a gallery inside the wall with arrow slits through the outer skin, the outer skin with the battlements on it, a berm,
 * then the ditch (a moat where it lies low by water). The walk is {@link #WALK_OUT} wide and steps a block at a time
 * as the land rises and falls; the gallery under it and the towers' landings follow it.
 */
final class CityWallPlan {
	// ================================================================================================================
	// Tuning
	/** Spokes round the ring (one a degree). */
	static final int SPOKES = 360;
	/** The clear lane between the town's outermost building and the wall's inner face. */
	static final int MARGIN = 8;
	/** The least a ring may be from its middle. */
	static final int MIN_RADIUS = 28;
	/** An Epic town walls itself only when its ring would lie this far from its middle on average (Andy's pick c2: towns above a set size). */
	static final int TOWN_MEAN = 48;
	/** Two gates below this mean radius, three below the next, else four. */
	static final int GATES_TWO = 56, GATES_THREE = 80;
	/** Across the wall, out from its inner face: the gallery's inner and outer edge, the walk's outer edge, the wall's outer face. */
	static final double GALLERY_IN = 1.2, GALLERY_OUT = 3.0, WALK_OUT = 3.4, THICK = 4.6;
	/** Out from the inner face: the berm's end, the ditch's end and (by a moat) the outer bank's end. */
	static final double BERM_OUT = 6.0, DITCH_OUT = 10.0, BANK_OUT = 11.5;
	/** How far round the ring from water its ditch may be a moat. */
	static final int MOAT_REACH = 40;
	/** How deep a dry ditch is dug. */
	static final int DITCH_DEEP = 3;
	/** The walk's floor over the land round it, and the least it may be over the land under it. */
	static final int HIGH = 12, LEAST_HIGH = 8;
	/** The gallery's floor below the walk's (its room is the three blocks over it). */
	static final int GALLERY_DOWN = 7;
	/** Towers: half their width (7 across), their least height over the ground and over the walk, and the arc between them. */
	static final int TOWER_HALF = 3, TOWER_HIGH = 16, TOWER_OVER = 5, TOWER_SPACING = 24;
	/** Gatehouses: half their width, their depth, how far they stand in from the wall's inner face, the passage's half width. */
	static final int GATE_HALF = 6, GATE_DEPTH = 10, GATE_IN = 3, PASSAGE_HALF = 2;
	/** The causeway out over the ditch and the approach inside: their length and half width. */
	static final int CAUSEWAY = 8, CAUSEWAY_HALF = 3, APPROACH = 4, APPROACH_HALF = 2;
	/** How far past the inner face the ring's works reach at most (the causeways' ends): all of it must lie in the structure's reach. */
	static final int OUTER = 16;
	/** Arc between arrow slits, lanterns on the battlements and torches in the gallery. */
	static final int SLIT_SPACING = 6, LANTERN_SPACING = 10, TORCH_SPACING = 10;
	/** The most the ring's radius changes from one spoke to the next: steeper, and the wall runs so slant across its spokes that it thins. */
	static final double SLOPE = 0.4;
	/**
	 * The most the walk climbs from one spoke to the next: a block every three spokes, so even where the ring is smallest
	 * (a block of it spans about three spokes) the walk and the gallery never step more than a block.
	 */
	static final double CLIMB = 1.0 / 3.0;
	/** No water by the ring. */
	static final int NONE = Integer.MIN_VALUE;

	// ================================================================================================================
	// What goes in a block: a kind in the low byte, a facing (east, south, west, north) in bits 8-9
	static final int KEEP = 0, AIR = 1, WALL = 2, FOOT = 3, FLOOR = 4, PATH = 5, BARS = 6, HATCH = 7, LOG = 8, PLANKS = 9,
		FENCE = 10, WOOD_SLAB = 11, LANTERN = 12, HANGING = 13, TORCH = 14, STAIR = 15, WATER = 16, FILL = 17, LADDER = 18;
	static final int[] DX = {1, 0, -1, 0}, DZ = {0, 1, 0, -1};

	static int faced(int code, int dir) {
		return code | (dir & 3) << 8;
	}

	static int kind(int code) {
		return code & 0xFF;
	}

	static int dir(int code) {
		return code >> 8 & 3;
	}

	// What a column is
	static final int C_NONE = 0, C_BAND = 1, C_TOWER = 2, C_GATE = 3, C_CAUSEWAY = 4, C_APPROACH = 5, C_BERM = 6, C_DITCH = 7, C_BANK = 8,
		C_STOOP = 9, C_BRIDGE = 10;

	/** A column of the ring, as {@link #classify} finds it. */
	static final class Cell {
		int kind, x, z;
		/** Out from the inner face (band, berm, ditch, bank). */
		double d;
		/** Its nearest spoke, and the arc round the ring there. */
		int spoke;
		double theta, radius;
		/** Its tower or gate; the tower's dx, dz or the gate's depth in and offset across; the causeway's or approach's step out. */
		int index, a, b, k;
	}

	/** The land under the ring, read where the plan is laid out. */
	interface Ground {
		/** The top solid block's y (the bed under any water). */
		int floor(int x, int z);

		/** The top block's y, water included. */
		int surface(int x, int z);
	}

	/** The tower's stair runs round its inside: these 16 cells in turn, a block up each. */
	static final int[][] RING = {{-2, -2}, {-1, -2}, {0, -2}, {1, -2}, {2, -2}, {2, -1}, {2, 0}, {2, 1}, {2, 2}, {1, 2}, {0, 2}, {-1, 2},
		{-2, 2}, {-2, 1}, {-2, 0}, {-2, -1}};

	// ================================================================================================================
	int cx, cz;
	final float[] r;
	final int[] top;
	final boolean[] moat;
	int water;
	/** Per gate: spoke, facing (0 east .. 3 north), floor, the inner face's distance along its axis. */
	final int[] gates;
	/** Per tower: x, z, spoke, ground floor, roof, walk, stair phase. */
	final int[] towers;
	/** 0 poor, 1 middling, 2 rich. */
	final int wealth;
	final long seed;
	/** Per tower: its doors (dx, dz, floor level), whether it has a gallery landing, and the faces with slits (bit per facing). */
	private int[][] doors;
	/** Per tower: the two blocks of level ground outside its door from the town (x, z, step out). */
	private int[][] stoops;
	private boolean[] galleries;
	private int[] slits;
	/** Hatches down from the walk into the gallery, one midway along each stretch between towers and gates (x, z, facing). */
	private int[] hatches = new int[0];
	/**
	 * (walled-city pick g2) Posterns, a small door out through the foot of a tower midway between two gates, and the plank
	 * footbridge over the ditch before it: per postern its tower, the door's dx, dz on the tower's outer face, the way out
	 * (nx, nz), the bridge's length (columns out from the face) and where its tops start in {@link #bridgeTops}.
	 */
	private int[] posterns = new int[0];
	static final int POSTERN_FIELDS = 7;

	CityWallPlan(int cx, int cz, float[] r, int[] top, boolean[] moat, int water, int[] gates, int[] towers, int wealth, long seed) {
		this.cx = cx;
		this.cz = cz;
		this.r = r;
		this.top = top;
		this.moat = moat;
		this.water = water;
		this.gates = gates;
		this.towers = towers;
		this.wealth = wealth;
		this.seed = seed;
		this.fitTowers();
		this.fitPosterns();
		this.fitHatches();
	}

	int gateCount() {
		return this.gates.length / 4;
	}

	int towerCount() {
		return this.towers.length / 7;
	}

	// ---- in play: where gates shut, guards stand and the watch walks -------------------------------------------------

	/** The way gate {@code g} faces out (0 east, 1 south, 2 west, 3 north). */
	int gateOut(int g) {
		return this.gates[g * 4 + 1];
	}

	/** Gate {@code g}'s passage floor. */
	int gateFloor(int g) {
		return this.gates[g * 4 + 2];
	}

	/** The world x, z of the point {@code a} blocks out from gate {@code g}'s inner face, {@code v} across its passage. */
	int[] gateAt(int g, int a, int v) {
		int k = this.gates[g * 4 + 1], u = this.gates[g * 4 + 3] + a;
		return new int[] {this.cx + DX[k] * u - DZ[k] * v, this.cz + DZ[k] * u + DX[k] * v};
	}

	/**
	 * The blocks gate {@code g}'s portcullis fills when let down ({@code doors} false), or its doors when shut (true): x, y, z
	 * triples, a plane across the passage. The portcullis's teeth, which always show under the guard room, are left out.
	 */
	int[] gateLeaf(int g, boolean doors) {
		int a = doors ? 1 : GATE_DEPTH - 2, floor = this.gateFloor(g);
		int[] out = new int[(2 * PASSAGE_HALF + 1) * 5 * 3];
		int i = 0;
		for (int v = -PASSAGE_HALF; v <= PASSAGE_HALF; v++) {
			int[] xz = this.gateAt(g, a, v);
			for (int y = floor + 1; y <= floor + 5; y++) {
				out[i++] = xz[0];
				out[i++] = y;
				out[i++] = xz[1];
			}
		}
		return out;
	}

	/** Where gate {@code g}'s guard stands in the guard room over the passage, by the murder holes: x, y, z. */
	int[] guardRoom(int g) {
		int[] xz = this.gateAt(g, 4, 1);
		return new int[] {xz[0], this.gateFloor(g) + 8, xz[1]};
	}

	/** Where an archer stands on tower {@code t}'s roof: on its landing, a block out from the newel toward the land outside. */
	int[] towerPost(int t) {
		int x = this.towers[t * 7], z = this.towers[t * 7 + 1], roof = this.towers[t * 7 + 4];
		int ox = x - this.cx, oz = z - this.cz;
		int k = Math.abs(ox) >= Math.abs(oz) ? (ox >= 0 ? 0 : 2) : (oz >= 0 ? 1 : 3);
		return new int[] {x + DX[k], roof + 1, z + DZ[k]};
	}

	/** A point on the wall walk at {@code spoke}, in the middle of the walk: x, y (standing), z. */
	int[] walkAt(int spoke) {
		double a = spoke * 2.0 * Math.PI / SPOKES;
		Cell c = new Cell();
		int[] fallback = null;
		for (double d : new double[] {WALK_OUT / 2.0, 1.0, 2.4, 0.4, 3.0}) {
			int x = (int)Math.floor(this.cx + Math.cos(a) * (this.r[spoke] + d)), z = (int)Math.floor(this.cz + Math.sin(a) * (this.r[spoke] + d));
			if (!this.classify(x, z, c)) {
				continue;
			}
			if (c.kind == C_BAND && c.d < WALK_OUT) {
				// (the walk's floor is its own column's: the walk steps a block at a time round a slope)
				return new int[] {x, this.top[c.spoke] + 1, z};
			} else if (c.kind == C_GATE && fallback == null) {
				fallback = new int[] {x, this.gateFloor(c.index) + HIGH + 1, z};
			}
		}
		return fallback != null ? fallback : new int[] {(int)Math.floor(this.cx + Math.cos(a) * (this.r[spoke] + 1.7)), this.top[spoke] + 1,
			(int)Math.floor(this.cz + Math.sin(a) * (this.r[spoke] + 1.7))};
	}

	/** The watch's round of the wall walk: a stop halfway along each stretch between two towers, in order round the ring. */
	List<int[]> rampart() {
		int n = this.towerCount();
		List<int[]> out = new ArrayList<>();
		if (n == 0) {
			return out;
		}
		int[] spokes = new int[n];
		for (int t = 0; t < n; t++) {
			spokes[t] = this.towers[t * 7 + 2];
		}
		Arrays.sort(spokes);
		for (int t = 0; t < n; t++) {
			int from = spokes[t], to = t + 1 < n ? spokes[t + 1] : spokes[0] + SPOKES;
			out.add(this.walkAt(wrap((from + to) / 2)));
		}
		return out;
	}

	/** Moved with its piece. */
	void shift(int dx, int dy, int dz) {
		this.cx += dx;
		this.cz += dz;
		for (int i = 0; i < this.top.length; i++) {
			this.top[i] += dy;
		}
		if (this.water != NONE) {
			this.water += dy;
		}
		for (int g = 0; g < this.gateCount(); g++) {
			this.gates[g * 4 + 2] += dy;
		}
		for (int t = 0; t < this.towerCount(); t++) {
			this.towers[t * 7] += dx;
			this.towers[t * 7 + 1] += dz;
			this.towers[t * 7 + 3] += dy;
			this.towers[t * 7 + 4] += dy;
			this.towers[t * 7 + 5] += dy;
		}
		for (int[] d : this.doors) {
			for (int i = 2; i < d.length; i += 3) {
				d[i] += dy;
			}
		}
		for (int[] st : this.stoops) {
			for (int i = 0; i < st.length; i += 3) {
				st[i] += dx;
				st[i + 1] += dz;
			}
		}
		for (int i = 0; i < this.hatches.length; i += 3) {
			this.hatches[i] += dx;
			this.hatches[i + 1] += dz;
		}
		// (posterns are kept relative to their towers; their bridges' tops are heights)
		for (int i = 0; i < this.bridgeTops.length; i++) {
			this.bridgeTops[i] += dy;
		}
	}

	// ================================================================================================================
	// Laying it out

	/**
	 * The ring round a town whose pieces stand in {@code boxes} (min x, min z, max x, max z each), every part of it within
	 * {@code reach} (min x, min z, max x, max z); null if it won't fit or (a town's) its mean radius is under
	 * {@code leastMean}. A seat compound's ring ({@code seat}) is the richer.
	 */
	static @Nullable CityWallPlan lay(List<int[]> boxes, int[] reach, Ground ground, long seed, int leastMean, boolean seat) {
		if (boxes.isEmpty()) {
			return null;
		}
		int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
		for (int[] b : boxes) {
			x0 = Math.min(x0, b[0]);
			z0 = Math.min(z0, b[1]);
			x1 = Math.max(x1, b[2]);
			z1 = Math.max(z1, b[3]);
		}
		int cx = Math.floorDiv(x0 + x1, 2), cz = Math.floorDiv(z0 + z1, 2);
		int n = SPOKES;
		// how far out the town reaches along each spoke
		double[] raw = new double[n];
		for (int[] b : boxes) {
			perimeter(b, (px, pz) -> {
				int s = spokeOf(px - cx, pz - cz);
				raw[s] = Math.max(raw[s], Math.hypot(px - cx, pz - cz));
			});
		}
		double[] wide = maxFilter(raw, 8), near = maxFilter(raw, 2);
		for (int i = 0; i < n; i++) {
			wide[i] = Math.max(wide[i] + MARGIN, MIN_RADIUS);
		}
		double[] smooth = average(wide, 10);
		double[] r = new double[n];
		for (int i = 0; i < n; i++) {
			r[i] = Math.max(Math.max(smooth[i], near[i] + MARGIN), MIN_RADIUS);
		}
		raise(r, SLOPE);
		double mean = Arrays.stream(r).average().orElse(0);
		if (mean < leastMean) {
			return null;
		}
		// everything within the structure's reach
		double[] most = new double[n];
		for (int i = 0; i < n; i++) {
			double a = angle(i), cos = Math.cos(a), sin = Math.sin(a), t = Double.MAX_VALUE;
			if (cos > 1e-6) {
				t = Math.min(t, (reach[2] - cx) / cos);
			} else if (cos < -1e-6) {
				t = Math.min(t, (reach[0] - cx) / cos);
			}
			if (sin > 1e-6) {
				t = Math.min(t, (reach[3] - cz) / sin);
			} else if (sin < -1e-6) {
				t = Math.min(t, (reach[1] - cz) / sin);
			}
			most[i] = t - OUTER;
			r[i] = Math.min(r[i], most[i]);
		}
		lower(r, SLOPE);
		for (int i = 0; i < n; i++) {
			if (r[i] < MIN_RADIUS) {
				return null;
			}
		}
		Random random = new Random(seed);
		// the gates: two to four by the city's size, on the four quarters whose ground suits best (dry, level)
		int count = mean < GATES_TWO ? 2 : mean < GATES_THREE ? 3 : 4;
		double[] score = new double[4];
		for (int k = 0; k < 4; k++) {
			int s = k * n / 4;
			double band = r[s] + 2, a = angle(s);
			int x = cx + (int)Math.round(Math.cos(a) * band), z = cz + (int)Math.round(Math.sin(a) * band);
			int ix = cx + (int)Math.round(Math.cos(a) * (r[s] - 6)), iz = cz + (int)Math.round(Math.sin(a) * (r[s] - 6));
			int ox = cx + (int)Math.round(Math.cos(a) * (r[s] + 12)), oz = cz + (int)Math.round(Math.sin(a) * (r[s] + 12));
			score[k] = (ground.surface(x, z) > ground.floor(x, z) ? 100 : 0) + (ground.surface(ox, oz) > ground.floor(ox, oz) ? 50 : 0)
				+ Math.abs(ground.surface(ix, iz) - ground.surface(ox, oz)) + random.nextDouble();
		}
		List<Integer> order = new ArrayList<>(List.of(0, 1, 2, 3));
		order.sort((p, q) -> Double.compare(score[p], score[q]));
		List<Integer> picked = new ArrayList<>(order.subList(0, count));
		picked.sort(Integer::compare);
		// a gate's stretch is drawn straight across, the ring eased back to its own line round it
		int[] gateRadius = new int[picked.size()];
		for (int g = 0; g < picked.size(); g++) {
			int s = picked.get(g) * n / 4;
			int rg = (int)Math.round(r[s]);
			gateRadius[g] = rg;
			int w = window(GATE_HALF + 2, rg);
			for (int j = -w; j <= w; j++) {
				r[wrap(s + j)] = rg;
			}
			for (int side = -1; side <= 1; side += 2) {
				for (int j = w + 1; j < n / 4 - w - 1; j++) {
					int i = wrap(s + side * j), prev = wrap(s + side * (j - 1));
					double eased = Math.min(Math.max(r[i], r[prev] - SLOPE), Math.min(r[prev] + SLOPE, most[i]));
					if (eased == r[i]) {
						break;
					}
					r[i] = eased;
				}
			}
		}
		// the land along the wall (every other spoke, the rest between), and any water by it
		int[] surf = new int[n], bed = new int[n], ditch = new int[n];
		List<Integer> waters = new ArrayList<>(), wetSpokes = new ArrayList<>();
		for (int i = 0; i < n; i += 2) {
			double a = angle(i), band = r[i] + 2;
			int x = cx + (int)Math.round(Math.cos(a) * band), z = cz + (int)Math.round(Math.sin(a) * band);
			surf[i] = ground.surface(x, z);
			bed[i] = ground.floor(x, z);
			if (surf[i] > bed[i]) {
				waters.add(surf[i]);
				wetSpokes.add(i);
			}
		}
		for (int i = 1; i < n; i += 2) {
			surf[i] = (surf[i - 1] + surf[wrap(i + 1)] + 1) / 2;
			bed[i] = (bed[i - 1] + bed[wrap(i + 1)] + 1) / 2;
		}
		for (int i = 0; i < n; i += 4) {
			double a = angle(i), out = r[i] + (BERM_OUT + DITCH_OUT) / 2.0;
			int x = cx + (int)Math.round(Math.cos(a) * out), z = cz + (int)Math.round(Math.sin(a) * out);
			int s = ground.surface(x, z), f = ground.floor(x, z);
			if (s > f) {
				waters.add(s);
				wetSpokes.add(i);
			}
			for (int j = 0; j < 4; j++) {
				ditch[i + j] = f;
			}
		}
		int level = mode(waters);
		boolean[] moat = new boolean[n];
		if (level != NONE) {
			for (int i = 0; i < n; i++) {
				// (only where the water is near: low ground far round the ring from it keeps a dry ditch)
				double closest = Double.MAX_VALUE;
				for (int w : wetSpokes) {
					int apart = Math.abs(i - w);
					closest = Math.min(closest, Math.min(apart, n - apart) * r[i] * 2.0 * Math.PI / n);
				}
				moat[i] = ditch[i] <= level + 2 && closest <= MOAT_REACH;
			}
			dropShortRuns(moat, 8);
			boolean any = false;
			for (boolean m : moat) {
				any |= m;
			}
			if (!any) {
				level = NONE;
			}
		}
		// the walk: HIGH over the lie of the land, never under LEAST_HIGH over the ground beneath, a block's step at most
		double[] lie = average(toDouble(surf), 6);
		double[] walk = new double[n];
		for (int i = 0; i < n; i++) {
			walk[i] = Math.max((int)Math.round(lie[i]) + HIGH, surf[i] + LEAST_HIGH);
		}
		// (a gate's passage floor, HIGH under its walk, is never below the ground across it)
		int[] gateSpokes = picked.stream().mapToInt(k -> k * n / 4).toArray();
		for (int s : gateSpokes) {
			int w = window(GATE_HALF + 2, r[s]), least = Integer.MIN_VALUE;
			for (int j = -w; j <= w; j++) {
				least = Math.max(least, surf[wrap(s + j)] + HIGH);
			}
			for (int j = -w; j <= w; j++) {
				walk[wrap(s + j)] = Math.max(walk[wrap(s + j)], least);
			}
		}
		raise(walk, CLIMB);
		// the towers, evenly between the gates
		List<int[]> towerSpots = new ArrayList<>();
		for (int g = 0; g < gateSpokes.length; g++) {
			int from = gateSpokes[g], to = gateSpokes[(g + 1) % gateSpokes.length];
			int span = Math.floorMod(to - from, n);
			if (span == 0) {
				span = n;
			}
			double[] arc = new double[span + 1];
			for (int j = 1; j <= span; j++) {
				arc[j] = arc[j - 1] + r[wrap(from + j)] * 2.0 * Math.PI / n;
			}
			double length = arc[span];
			int k = Math.max(0, (int)Math.round(length / TOWER_SPACING) - 1);
			for (int t = 1; t <= k; t++) {
				double want = length * t / (k + 1);
				int j = 0;
				while (j < span && arc[j] < want) {
					j++;
				}
				if (arc[j] < GATE_HALF + TOWER_HALF + 4 || length - arc[j] < GATE_HALF + TOWER_HALF + 4) {
					continue;
				}
				towerSpots.add(new int[] {wrap(from + j)});
			}
		}
		// a tower's walk and a gate's are level across them
		List<int[]> windows = new ArrayList<>();
		for (int s : gateSpokes) {
			int w = window(GATE_HALF + 2, r[s]);
			windows.add(new int[] {s - w, s + w});
		}
		for (int[] t : towerSpots) {
			int w = window(TOWER_HALF + 2, r[t[0]]);
			windows.add(new int[] {t[0] - w, t[0] + w});
		}
		for (int pass = 0; pass < 4; pass++) {
			for (int[] w : windows) {
				double m = Double.NEGATIVE_INFINITY;
				for (int j = w[0]; j <= w[1]; j++) {
					m = Math.max(m, walk[wrap(j)]);
				}
				for (int j = w[0]; j <= w[1]; j++) {
					walk[wrap(j)] = m;
				}
			}
			raise(walk, CLIMB);
		}
		int[] top = new int[n];
		for (int i = 0; i < n; i++) {
			top[i] = (int)Math.ceil(walk[i] - 1e-9);
		}
		int[] gates = new int[gateSpokes.length * 4];
		for (int g = 0; g < gateSpokes.length; g++) {
			gates[g * 4] = gateSpokes[g];
			gates[g * 4 + 1] = picked.get(g);
			gates[g * 4 + 2] = top[gateSpokes[g]] - HIGH;
			gates[g * 4 + 3] = gateRadius[g] - GATE_IN;
		}
		int[] towers = new int[towerSpots.size() * 7];
		for (int t = 0; t < towerSpots.size(); t++) {
			int s = towerSpots.get(t)[0];
			double a = angle(s), mid = r[s] + THICK / 2.0;
			int x = cx + (int)Math.round(Math.cos(a) * mid), z = cz + (int)Math.round(Math.sin(a) * mid);
			int g = ground.surface(x, z);
			towers[t * 7] = x;
			towers[t * 7 + 1] = z;
			towers[t * 7 + 2] = s;
			towers[t * 7 + 3] = g;
			towers[t * 7 + 4] = Math.max(g + TOWER_HIGH, top[s] + TOWER_OVER);
			towers[t * 7 + 5] = top[s];
		}
		// the city's purse, guessed from its size (world generation can't know its realm yet): a seat is the richer
		double rich = (mean - 40.0) / 30.0 + random.nextGaussian() * 0.5 + (seat ? 1.0 : 0.0);
		int wealth = (int)Math.max(0, Math.min(2, Math.round(rich)));
		float[] radii = new float[n];
		for (int i = 0; i < n; i++) {
			radii[i] = (float)r[i];
		}
		CityWallPlan plan = new CityWallPlan(cx, cz, radii, top, moat, level, gates, towers, wealth, seed);
		plan.bridges(ground);
		return plan;
	}

	/**
	 * Whether a town piece standing over {@code box} is well inside the ring (out of the wall's and its gates' way). A piece
	 * the reach cut the ring in over is left out of the town.
	 */
	boolean holds(int[] box) {
		boolean[] ok = {true};
		perimeter(box, (x, z) -> {
			if (ok[0] && this.offset(x, z) > -(GATE_IN + 2)) {
				ok[0] = false;
			}
		});
		if (!ok[0]) {
			return false;
		}
		for (int g = 0; g < this.gateCount(); g++) {
			int k = this.gates[g * 4 + 1], u0 = this.gates[g * 4 + 3];
			for (int x = box[0]; x <= box[2]; x++) {
				for (int z : new int[] {box[1], box[3]}) {
					if (this.inApproach(k, u0, x, z)) {
						return false;
					}
				}
			}
			for (int z = box[1]; z <= box[3]; z++) {
				for (int x : new int[] {box[0], box[2]}) {
					if (this.inApproach(k, u0, x, z)) {
						return false;
					}
				}
			}
		}
		return true;
	}

	private boolean inApproach(int k, int u0, int x, int z) {
		int ox = x - this.cx, oz = z - this.cz;
		int u = ox * DX[k] + oz * DZ[k], v = -ox * DZ[k] + oz * DX[k];
		return u >= u0 - APPROACH - 1 && u < u0 && Math.abs(v) <= GATE_HALF;
	}

	/** The box (min x, min z, max x, max z) all of the ring's works stand in. */
	int[] extent() {
		int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
		for (int i = 0; i < this.r.length; i++) {
			double a = angle(i), out = this.r[i] + OUTER - 1;
			int x = this.cx + (int)Math.round(Math.cos(a) * out), z = this.cz + (int)Math.round(Math.sin(a) * out);
			x0 = Math.min(x0, x - 1);
			z0 = Math.min(z0, z - 1);
			x1 = Math.max(x1, x + 1);
			z1 = Math.max(z1, z + 1);
		}
		return new int[] {x0, z0, x1, z1};
	}

	/** The lowest and highest any part of it stands: lowest walk less the gallery and a footing, highest tower and gatehouse. */
	int[] heights() {
		int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
		for (int t : this.top) {
			low = Math.min(low, t - HIGH - LEAST_HIGH - 24);
			high = Math.max(high, t + 4);
		}
		for (int t = 0; t < this.towerCount(); t++) {
			high = Math.max(high, this.towers[t * 7 + 4] + 4);
		}
		for (int g = 0; g < this.gateCount(); g++) {
			high = Math.max(high, this.gates[g * 4 + 2] + HIGH + 4);
		}
		return new int[] {low, high};
	}

	// ================================================================================================================
	// Where things are

	static double angle(int spoke) {
		return spoke * 2.0 * Math.PI / SPOKES;
	}

	static int wrap(int spoke) {
		return Math.floorMod(spoke, SPOKES);
	}

	static int spokeOf(double ox, double oz) {
		double a = Math.atan2(oz, ox);
		if (a < 0) {
			a += 2.0 * Math.PI;
		}
		return wrap((int)Math.round(a / (2.0 * Math.PI) * SPOKES));
	}

	/** Spokes either side covering {@code half} blocks of arc at {@code radius}. */
	static int window(double half, double radius) {
		return (int)Math.ceil(half / Math.max(radius, 1.0) * SPOKES / (2.0 * Math.PI));
	}

	/** The wall's inner face's distance from the middle at angle {@code a}. */
	double radius(double a) {
		double s = a / (2.0 * Math.PI) * SPOKES;
		int i0 = (int)Math.floor(s);
		double f = s - i0;
		return this.r[wrap(i0)] * (1.0 - f) + this.r[wrap(i0 + 1)] * f;
	}

	static double theta(double ox, double oz) {
		double a = Math.atan2(oz, ox);
		return a < 0 ? a + 2.0 * Math.PI : a;
	}

	/** How far {@code x, z} lies out past the wall's inner face (less than 0 inside it). */
	double offset(int x, int z) {
		double ox = x - this.cx, oz = z - this.cz;
		return Math.hypot(ox, oz) - this.radius(theta(ox, oz));
	}

	/** Whether the box {@code minX..maxX, minZ..maxZ} lies inside the wall with {@code margin} to spare at every corner. */
	boolean within(int minX, int minZ, int maxX, int maxZ, double margin) {
		for (int x : new int[] {minX, maxX}) {
			for (int z : new int[] {minZ, maxZ}) {
				if (this.offset(x, z) >= -margin) {
					return false;
				}
			}
		}
		return true;
	}

	/** How far from {@code x, z} the ring reaches at its furthest, ditch and bank included. */
	double far(int x, int z) {
		double most = 0.0;
		for (int i = 0; i < SPOKES; i++) {
			double a = i * 2.0 * Math.PI / SPOKES, d = this.r[i] + BANK_OUT;
			most = Math.max(most, Math.hypot(this.cx + Math.cos(a) * d - x, this.cz + Math.sin(a) * d - z));
		}
		return most;
	}

	/** Whether {@code x, z} lies inside the wall, clear of it. */
	boolean inside(int x, int z) {
		return this.offset(x, z) < -1.0;
	}

	/** What the column at {@code x, z} is; false if none of the ring's. */
	boolean classify(int x, int z, Cell c) {
		c.x = x;
		c.z = z;
		int ox = x - this.cx, oz = z - this.cz;
		for (int g = 0; g < this.gateCount(); g++) {
			int k = this.gates[g * 4 + 1], u0 = this.gates[g * 4 + 3];
			int u = ox * DX[k] + oz * DZ[k], v = -ox * DZ[k] + oz * DX[k];
			c.index = g;
			if (u >= u0 && u < u0 + GATE_DEPTH && Math.abs(v) <= GATE_HALF) {
				c.kind = C_GATE;
				c.a = u - u0;
				c.b = v;
				return true;
			}
			if (u >= u0 + GATE_DEPTH && u < u0 + GATE_DEPTH + CAUSEWAY && Math.abs(v) <= CAUSEWAY_HALF) {
				c.kind = C_CAUSEWAY;
				c.k = u - (u0 + GATE_DEPTH - 1);
				c.b = v;
				return true;
			}
			if (u >= u0 - APPROACH && u < u0 && Math.abs(v) <= APPROACH_HALF) {
				c.kind = C_APPROACH;
				c.k = u0 - u;
				c.b = v;
				return true;
			}
		}
		for (int p = 0; p < this.posternCount(); p++) {
			int t = this.posterns[p * POSTERN_FIELDS], bx = this.posterns[p * POSTERN_FIELDS + 1], bz = this.posterns[p * POSTERN_FIELDS + 2];
			int nx = this.posterns[p * POSTERN_FIELDS + 3], nz = this.posterns[p * POSTERN_FIELDS + 4], len = this.posterns[p * POSTERN_FIELDS + 5];
			int rx = x - (this.towers[t * 7] + bx), rz = z - (this.towers[t * 7 + 1] + bz);
			int k = nx != 0 ? rx * nx : rz * nz;
			if (k >= 1 && k <= len && (nx != 0 ? rz == 0 : rx == 0)) {
				c.kind = C_BRIDGE;
				c.index = p;
				c.k = k;
				double a = theta(ox, oz);
				c.theta = a;
				c.radius = this.radius(a);
				c.d = Math.hypot(ox, oz) - c.radius;
				c.spoke = wrap((int)Math.round(a / (2.0 * Math.PI) * SPOKES));
				return true;
			}
		}
		for (int t = 0; this.stoops != null && t < this.stoops.length; t++) {
			int[] st = this.stoops[t];
			for (int i = 0; i < st.length; i += 3) {
				if (st[i] == x && st[i + 1] == z) {
					c.kind = C_STOOP;
					c.index = t;
					c.k = st[i + 2];
					return true;
				}
			}
		}
		for (int t = 0; t < this.towerCount(); t++) {
			int dx = x - this.towers[t * 7], dz = z - this.towers[t * 7 + 1];
			if (Math.abs(dx) <= TOWER_HALF && Math.abs(dz) <= TOWER_HALF) {
				c.kind = C_TOWER;
				c.index = t;
				c.a = dx;
				c.b = dz;
				return true;
			}
		}
		double dist = Math.hypot(ox, oz);
		double a = theta(ox, oz);
		double radius = this.radius(a);
		double d = dist - radius;
		if (d < 0 || d >= BANK_OUT) {
			return false;
		}
		c.d = d;
		c.theta = a;
		c.radius = radius;
		c.spoke = wrap((int)Math.round(a / (2.0 * Math.PI) * SPOKES));
		boolean wet = this.water != NONE && this.moat[c.spoke];
		if (d < THICK) {
			c.kind = C_BAND;
		} else if (d < BERM_OUT) {
			c.kind = C_BERM;
		} else if (d < DITCH_OUT) {
			c.kind = C_DITCH;
		} else {
			c.kind = C_BANK;
		}
		return c.kind == C_BAND || c.kind == C_DITCH || wet;
	}

	// ================================================================================================================
	// What goes in each block

	/** The lowest block of the column this plan sets, given the ground ({@code ground}: its top solid block). */
	int low(Cell c, int ground) {
		return switch (c.kind) {
			case C_BAND -> Math.min(ground - 1, this.top[c.spoke] - GALLERY_DOWN - 1);
			case C_TOWER -> Math.min(ground - 1, this.towers[c.index * 7 + 3] - 1);
			case C_GATE -> Math.min(ground - 1, this.gates[c.index * 4 + 2] - 1);
			case C_CAUSEWAY, C_APPROACH -> Math.min(ground, this.road(c, ground)) - 1;
			case C_DITCH -> Math.min(ground, this.ditchFloor(c, ground));
			case C_STOOP -> Math.min(ground, this.stoop(c, ground));
			case C_BRIDGE -> this.overDitch(c) ? Math.min(ground, this.ditchFloor(c, ground)) : Math.min(ground, this.bridge(c));
			default -> ground + 1;
		};
	}

	/** The highest block of the column this plan sets. */
	int high(Cell c, int ground) {
		return switch (c.kind) {
			case C_BAND -> this.top[c.spoke] + 4;
			case C_TOWER -> this.towers[c.index * 7 + 4] + 4;
			case C_GATE -> this.gates[c.index * 4 + 2] + HIGH + 3;
			case C_CAUSEWAY, C_APPROACH -> Math.max(ground, this.road(c, ground)) + 3;
			case C_DITCH -> Math.max(ground, this.water == NONE ? ground : this.water);
			case C_STOOP -> Math.max(ground, this.stoop(c, ground) + 2);
			case C_BRIDGE -> Math.max(ground, this.bridge(c) + 2);
			default -> this.water + 1;
		};
	}

	/** Whether the column stands on footings filled down to solid ground. */
	static boolean footed(Cell c) {
		return c.kind == C_BAND || c.kind == C_TOWER || c.kind == C_GATE;
	}

	/** The block at {@code y} in column {@code c}, whose ground's top solid block is {@code ground}; {@code wet}: water stands over it. */
	int code(Cell c, int y, int ground, boolean wet) {
		return switch (c.kind) {
			case C_BAND -> this.band(c, y, ground);
			case C_TOWER -> this.tower(c, y, ground);
			case C_GATE -> this.gate(c, y, ground);
			case C_CAUSEWAY, C_APPROACH -> this.roadBlock(c, y, ground);
			case C_DITCH -> wet ? KEEP : this.ditchBlock(c, y, ground);
			case C_STOOP -> {
				int h = this.stoop(c, ground);
				yield y <= h ? (y > ground ? FILL : KEEP) : AIR;
			}
			case C_BRIDGE -> this.bridgeBlock(c, y, ground, wet);
			default -> !wet && y > ground && y <= this.water + 1 ? FILL : KEEP;
		};
	}

	private int masonry(int y, int ground) {
		return y <= ground + 1 ? FOOT : WALL;
	}

	private int band(Cell c, int y, int ground) {
		int t = this.top[c.spoke];
		double d = c.d;
		if (y > t + 4) {
			return KEEP;
		}
		if (d >= WALK_OUT) {
			// the battlements
			if (y == t + 1) {
				return WALL;
			} else if (y == t + 2) {
				return this.merlon(c) ? WALL : AIR;
			} else if (y == t + 3) {
				return this.merlon(c) && spaced(c.theta * (c.radius + (WALK_OUT + THICK) / 2.0), LANTERN_SPACING, 0.5) ? LANTERN : AIR;
			} else if (y > t) {
				return AIR;
			}
		} else if (y > t) {
			return AIR;
		}
		int hatch = this.hatchAt(c.x, c.z);
		if (hatch >= 0 && y > t - GALLERY_DOWN && y <= t) {
			return y == t ? faced(HATCH, hatch) : faced(LADDER, hatch);
		}
		if (d >= GALLERY_IN && d < GALLERY_OUT && y > t - GALLERY_DOWN && y < t - 3) {
			if (y == t - 5 && d < GALLERY_IN + 0.9 && spaced(c.theta * (c.radius + (GALLERY_IN + GALLERY_OUT) / 2.0), TORCH_SPACING, 0.5)) {
				int dir = this.outward(c.x, c.z);
				Cell behind = new Cell();
				if (this.classify(c.x - DX[dir], c.z - DZ[dir], behind) && behind.kind == C_BAND && behind.d < GALLERY_IN) {
					return faced(TORCH, dir);
				}
			}
			return AIR;
		}
		// (a block high, at the eyes of one stood in the gallery: nothing taller than a child gets through)
		if (d >= GALLERY_OUT && y == t - 5 && spaced(c.theta * (c.radius + (GALLERY_OUT + THICK) / 2.0), SLIT_SPACING, 0.6)) {
			return AIR;
		}
		return this.masonry(y, ground);
	}

	/** The facing of the hatch's ladder at {@code x, z}, or -1 if there's none. */
	private int hatchAt(int x, int z) {
		for (int i = 0; i < this.hatches.length; i += 3) {
			if (this.hatches[i] == x && this.hatches[i + 1] == z) {
				return this.hatches[i + 2];
			}
		}
		return -1;
	}

	/**
	 * A hatch midway along each stretch of wall between towers and gates, its ladder against the inner skin, so every
	 * stretch of the gallery can be reached whichever doors its towers could fit.
	 */
	private void fitHatches() {
		List<Integer> marks = new ArrayList<>();
		for (int g = 0; g < this.gateCount(); g++) {
			marks.add(this.gates[g * 4]);
		}
		for (int t = 0; t < this.towerCount(); t++) {
			marks.add(this.towers[t * 7 + 2]);
		}
		marks.sort(Integer::compare);
		List<Integer> out = new ArrayList<>();
		Cell c = new Cell(), behind = new Cell();
		for (int i = 0; i < marks.size(); i++) {
			int from = marks.get(i), to = marks.get((i + 1) % marks.size());
			int span = Math.floorMod(to - from, SPOKES);
			if (span == 0) {
				span = SPOKES;
			}
			int mid = wrap(from + span / 2);
			double a = angle(mid);
			found:
			for (double d = GALLERY_IN + 0.25; d < GALLERY_OUT; d += 0.25) {
				for (int nudge = 0; nudge <= 2; nudge++) {
					for (int sign = -1; sign <= 1; sign += 2) {
						double b = a + sign * nudge / Math.max(this.r[mid], 1.0);
						double out2 = this.radius(theta(Math.cos(b), Math.sin(b))) + d;
						int x = this.cx + (int)Math.round(Math.cos(b) * out2), z = this.cz + (int)Math.round(Math.sin(b) * out2);
						if (!this.classify(x, z, c) || c.kind != C_BAND || c.d < GALLERY_IN || c.d >= GALLERY_OUT) {
							continue;
						}
						int dir = this.outward(x, z);
						if (this.classify(x - DX[dir], z - DZ[dir], behind) && behind.kind == C_BAND && behind.d < GALLERY_IN) {
							out.add(x);
							out.add(z);
							out.add(dir);
							break found;
						}
					}
				}
			}
		}
		this.hatches = out.stream().mapToInt(Integer::intValue).toArray();
	}

	private boolean merlon(Cell c) {
		return Math.floorMod((int)Math.floor(c.theta * (c.radius + (WALK_OUT + THICK) / 2.0) / 2.0), 2) == 0;
	}

	/** Whether {@code arc} lies within {@code half} of a multiple of {@code spacing}. */
	static boolean spaced(double arc, double spacing, double half) {
		double off = arc - spacing * Math.round(arc / spacing);
		return Math.abs(off) < half;
	}

	/** The facing (east, south, west, north) nearest the way out from the middle at {@code x, z}. */
	int outward(int x, int z) {
		int ox = x - this.cx, oz = z - this.cz;
		if (Math.abs(ox) >= Math.abs(oz)) {
			return ox >= 0 ? 0 : 2;
		}
		return oz >= 0 ? 1 : 3;
	}

	// ---- towers ----------------------------------------------------------------------------------------------------

	static int ringIndex(int dx, int dz) {
		for (int i = 0; i < RING.length; i++) {
			if (RING[i][0] == dx && RING[i][1] == dz) {
				return i;
			}
		}
		return -1;
	}

	/** Whether tower {@code t}'s stair has a step in ring cell {@code cell} at {@code y}. */
	boolean stairAt(int t, int cell, int y) {
		int g = this.towers[t * 7 + 3], roof = this.towers[t * 7 + 4], phase = this.towers[t * 7 + 6];
		return stairAt(g, roof, phase, cell, y);
	}

	static boolean stairAt(int ground, int roof, int phase, int cell, int y) {
		int s = y - ground - 1;
		return s >= 0 && s <= roof - ground - 1 && Math.floorMod(phase + s, RING.length) == cell;
	}

	/** Whether a tower's floor stands at {@code y}: the walk's, the gallery's if it opens on it, and the roof. */
	private boolean landing(int t, int y) {
		int walk = this.towers[t * 7 + 5];
		return y == walk || y == this.towers[t * 7 + 4] || this.galleries[t] && y == walk - GALLERY_DOWN;
	}

	private int tower(Cell c, int y, int ground) {
		int t = c.index, dx = c.a, dz = c.b;
		int g = this.towers[t * 7 + 3], roof = this.towers[t * 7 + 4];
		int m = Math.max(Math.abs(dx), Math.abs(dz));
		if (y > roof + 4) {
			return KEEP;
		}
		if (y > roof) {
			return this.towerTop(dx, dz, y - roof);
		}
		if (m == TOWER_HALF) {
			int[] doors = this.doors[t];
			for (int i = 0; i < doors.length; i += 3) {
				if (doors[i] == dx && doors[i + 1] == dz && (y == doors[i + 2] + 1 || y == doors[i + 2] + 2)) {
					return AIR;
				}
			}
			if ((dx == 0 || dz == 0) && (this.slits[t] >> this.faceOf(dx, dz) & 1) != 0) {
				int up = y - g - 4;
				// (a block high: an arrow goes through, nobody climbs out)
				if (up >= 0 && y < roof - 2 && Math.floorMod(up, 5) == 1) {
					return AIR;
				}
			}
			return this.masonry(y, ground);
		}
		if (m == 0 || y < g) {
			// the newel the stair turns round
			return this.masonry(y, ground);
		} else if (y == g || y == roof) {
			if (m == 2 && y == roof) {
				int cell = ringIndex(dx, dz);
				if (stairAt(t, cell, y)) {
					return faced(STAIR, this.stairFacing(cell));
				}
				return this.hole(t, cell, y) ? AIR : FLOOR;
			}
			return FLOOR;
		}
		if (m == 1) {
			// the landings, a ring round the newel the stair leaves free
			if (this.landing(t, y)) {
				return FLOOR;
			}
			if ((dx == 0 || dz == 0) && Math.floorMod(y - g - 3, 5) == 0 && y < roof - 1) {
				return faced(TORCH, facing(dx, dz));
			}
			return AIR;
		}
		// the stair, round the outside of the landings
		int cell = ringIndex(dx, dz);
		if (stairAt(t, cell, y)) {
			return faced(STAIR, this.stairFacing(cell));
		}
		if (this.landing(t, y)) {
			return this.hole(t, cell, y) ? AIR : FLOOR;
		}
		return AIR;
	}

	/** The way the stair climbs out of ring cell {@code cell}. */
	private int stairFacing(int cell) {
		int[] here = RING[cell], next = RING[(cell + 1) % RING.length];
		return facing(next[0] - here[0], next[1] - here[1]);
	}

	/** Whether a floor at {@code y} would be over a step too near (a step needs three blocks of room over it). */
	private boolean hole(int t, int cell, int y) {
		return this.stairAt(t, cell, y - 1) || this.stairAt(t, cell, y - 2) || this.stairAt(t, cell, y - 3);
	}

	/** A tower's top, {@code k} over its roof: stone battlements, a timber parapet if the city is poor, covered hoardings if rich. */
	private int towerTop(int dx, int dz, int k) {
		int m = Math.max(Math.abs(dx), Math.abs(dz));
		boolean corner = Math.abs(dx) == TOWER_HALF && Math.abs(dz) == TOWER_HALF;
		boolean merlon = ((dx + dz) & 1) == 0;
		int along = Math.abs(dx) == TOWER_HALF ? 1 : 0;
		if (m < TOWER_HALF) {
			if (k == 1 && dx == 0 && dz == 0) {
				return LANTERN;
			}
			return this.wealth >= 2 && k == 4 ? WOOD_SLAB : AIR;
		}
		if (this.wealth >= 2) {
			if (k == 4) {
				return WOOD_SLAB;
			}
			if (corner) {
				return LOG;
			}
			return k == 1 ? PLANKS : k == 2 ? faced(FENCE, along) : AIR;
		}
		if (this.wealth <= 0) {
			if (k == 1) {
				return corner ? LOG : PLANKS;
			}
			return k == 2 && merlon ? faced(FENCE, along) : AIR;
		}
		if (k == 1) {
			return WALL;
		}
		return k == 2 && merlon ? WALL : AIR;
	}

	static int facing(int dx, int dz) {
		if (dx > 0) {
			return 0;
		} else if (dz > 0) {
			return 1;
		} else if (dx < 0) {
			return 2;
		}
		return 3;
	}

	private int faceOf(int dx, int dz) {
		return facing(Integer.signum(dx), Integer.signum(dz));
	}

	/**
	 * Each tower's stair phase and doors: one in from the town at its foot, one on to the walk each side, one into the
	 * gallery each side where it opens on one, each at a cell the stair leaves room at; and the faces looking out of the
	 * city get arrow slits.
	 */
	private void fitTowers() {
		int n = this.towerCount();
		this.doors = new int[n][];
		this.stoops = new int[n][];
		Arrays.fill(this.stoops, new int[0]);
		this.galleries = new boolean[n];
		this.slits = new int[n];
		Cell c = new Cell();
		for (int t = 0; t < n; t++) {
			int tx = this.towers[t * 7], tz = this.towers[t * 7 + 1], g = this.towers[t * 7 + 3], roof = this.towers[t * 7 + 4];
			int walk = this.towers[t * 7 + 5], gallery = walk - GALLERY_DOWN;
			// door groups: from the town, the walk either side, the gallery either side
			List<List<int[]>> groups = new ArrayList<>();
			for (int i = 0; i < 5; i++) {
				groups.add(new ArrayList<>());
			}
			int rx = tx - this.cx, rz = tz - this.cz;
			for (int dir = 0; dir < 4; dir++) {
				int nx = DX[dir], nz = DZ[dir];
				for (int along = -TOWER_HALF + 1; along <= TOWER_HALF - 1; along++) {
					int bx = nx != 0 ? nx * TOWER_HALF : along, bz = nz != 0 ? nz * TOWER_HALF : along;
					int ox = tx + bx + nx, oz = tz + bz + nz;
					int[] door = {bx, bz, ringIndex(bx - nx, bz - nz)};
					boolean ours = this.classify(ox, oz, c);
					if (!ours && this.inside(ox, oz)) {
						groups.get(0).add(door);
					} else if (ours && c.kind == C_BAND) {
						boolean side = (long)rx * (oz - tz) - (long)rz * (ox - tx) > 0;
						if (c.d < WALK_OUT) {
							groups.get(side ? 1 : 2).add(door);
						}
						if (c.d >= GALLERY_IN && c.d < GALLERY_OUT) {
							groups.get(side ? 3 : 4).add(door);
						}
					}
					if (along == 0 && !ours && !this.inside(ox, oz) && nx * rx + nz * rz > 0) {
						this.slits[t] |= 1 << dir;
					}
				}
			}
			boolean galleryRoom = gallery - g >= 3;
			int[] levels = {g, walk, walk, gallery, gallery};
			int[] weights = {8, 4, 4, galleryRoom ? 1 : 0, galleryRoom ? 1 : 0};
			int best = 0, bestScore = -1;
			for (int phase = 0; phase < RING.length; phase++) {
				// where the stair comes level with a landing it must step off on to it: not from a corner of its ring
				if (corner(g, phase, walk) || galleryRoom && corner(g, phase, gallery)) {
					continue;
				}
				int score = 0;
				for (int i = 0; i < 5; i++) {
					for (int[] door : groups.get(i)) {
						if (opens(g, roof, phase, door[2], levels[i])) {
							score += weights[i];
							break;
						}
					}
				}
				if (score > bestScore) {
					bestScore = score;
					best = phase;
				}
			}
			this.towers[t * 7 + 6] = best;
			List<Integer> chosen = new ArrayList<>();
			for (int i = 0; i < 5; i++) {
				if (weights[i] == 0 || groups.get(i).isEmpty()) {
					continue;
				}
				int[] pick = groups.get(i).get(groups.get(i).size() / 2);
				for (int[] door : groups.get(i)) {
					if (opens(g, roof, best, door[2], levels[i])) {
						pick = door;
						break;
					}
				}
				chosen.add(pick[0]);
				chosen.add(pick[1]);
				chosen.add(levels[i]);
				if (i == 0) {
					int nx = Math.abs(pick[0]) == TOWER_HALF ? Integer.signum(pick[0]) : 0, nz = nx == 0 ? Integer.signum(pick[1]) : 0;
					this.stoops[t] = new int[] {tx + pick[0] + nx, tz + pick[1] + nz, 1, tx + pick[0] + 2 * nx, tz + pick[1] + 2 * nz, 2};
				}
				if (i >= 3) {
					this.galleries[t] = true;
				}
			}
			this.doors[t] = chosen.stream().mapToInt(Integer::intValue).toArray();
		}
	}

	/** Whether the stair comes level with {@code level} in a corner of its ring. */
	static boolean corner(int ground, int phase, int level) {
		int cell = Math.floorMod(phase + level - ground - 1, RING.length);
		return Math.abs(RING[cell][0]) == 2 && Math.abs(RING[cell][1]) == 2;
	}

	/**
	 * Whether a door at floor {@code level} into ring cell {@code cell} reaches the landing: the cell clear, and if it's a
	 * corner of the ring (no side on the landing ring) a clear cell beside it.
	 */
	static boolean opens(int ground, int roof, int phase, int cell, int level) {
		if (!clear(ground, roof, phase, cell, level)) {
			return false;
		}
		if (Math.abs(RING[cell][0]) == 2 && Math.abs(RING[cell][1]) == 2) {
			return clear(ground, roof, phase, (cell + 1) % RING.length, level)
				|| clear(ground, roof, phase, (cell + RING.length - 1) % RING.length, level);
		}
		return true;
	}

	/** Whether a door at floor {@code level} opens on ring cell {@code cell} with no step of the stair in its way or over its head. */
	static boolean clear(int ground, int roof, int phase, int cell, int level) {
		for (int dy : new int[] {-3, -2, -1, 1, 2}) {
			if (stairAt(ground, roof, phase, cell, level + dy)) {
				return false;
			}
		}
		return true;
	}

	// ---- gatehouses ------------------------------------------------------------------------------------------------

	private int gate(Cell c, int y, int ground) {
		int g = c.index, k = this.gates[g * 4 + 1], floor = this.gates[g * 4 + 2];
		int a = c.a, v = c.b, av = Math.abs(v);
		int out = k, in = (k + 2) % 4, across = (k + 1) % 4;
		int roof = floor + HIGH;
		int last = GATE_DEPTH - 1;
		if (y < floor) {
			return this.masonry(y, ground);
		}
		if (y > roof + 3) {
			return KEEP;
		}
		if (y == roof) {
			// the stair up from the guard room comes out through the roof
			if (av == 5 && a >= 4 && a <= 6) {
				return AIR;
			} else if (av == 5 && a == 3) {
				return faced(STAIR, in);
			}
			return WALL;
		}
		if (y > roof) {
			int up = y - roof;
			if (a == last) {
				boolean merlon = (v & 1) == 0;
				if (up == 1) {
					return WALL;
				} else if (up == 2) {
					return merlon ? WALL : AIR;
				}
				return merlon && (av == GATE_HALF || v == 0) ? LANTERN : AIR;
			}
			return a == 0 && up == 1 ? WALL : AIR;
		}
		if (av <= PASSAGE_HALF) {
			// the passage, the portcullis's teeth showing at its outer end, and the guard room over it
			if (y == floor) {
				return PATH;
			} else if (y <= floor + 6) {
				if (y == floor + 6 && a == last - 1) {
					return faced(BARS, across);
				} else if (y == floor + 6 && av == PASSAGE_HALF && (a == 2 || a == 7)) {
					return HANGING;
				}
				return AIR;
			} else if (y == floor + 7) {
				// murder holes over the passage, hatched
				return v == 0 && (a == 3 || a == 5 || a == 7) ? HATCH : WALL;
			} else if (a == 0 || a == last) {
				return WALL;
			} else if (y <= floor + 10) {
				return a == 1 && v == 0 && y == floor + 9 ? faced(TORCH, out) : AIR;
			}
			return WALL;
		}
		if (av == PASSAGE_HALF + 1) {
			if (a == 0 && y > floor && y <= floor + 6) {
				return LOG;
			} else if (a == last - 1 && (y == floor + 8 || y == floor + 9)) {
				return AIR;
			}
			return WALL;
		}
		if (av == GATE_HALF || a == 0 || a == last) {
			if (a == 0 && av == 4 && (y == floor + 1 || y == floor + 2)) {
				return AIR;
			} else if (av == GATE_HALF && a == GATE_IN + 2 && (y == floor + HIGH - GALLERY_DOWN + 1 || y == floor + HIGH - GALLERY_DOWN + 2)) {
				// the wall's gallery opens on the stairwell
				return AIR;
			} else if (a == last && av == 5 && (y == floor + 4 || y == floor + 5)) {
				return AIR;
			}
			return this.masonry(y, ground);
		}
		// the flanking stairwells: up from the town to the guard room, then on up to the roof
		if (y == floor) {
			return FLOOR;
		}
		if (a == last - 1 && y == floor + 7) {
			return FLOOR;
		} else if (av == 5 && (a == 4 || a == 5) && y == floor + HIGH - GALLERY_DOWN) {
			// (the gallery's door steps on to the stair from here)
			return FLOOR;
		}
		if (av == 4) {
			int step = a - 1;
			return step <= 6 && y == floor + 1 + step ? faced(STAIR, out) : AIR;
		}
		int step = last - 2 - a;
		if (step >= 0 && step <= 4 && y == floor + 8 + step) {
			return faced(STAIR, in);
		}
		if (a == 1 && y == floor + 3) {
			return faced(TORCH, out);
		} else if (a == last - 1 && y == floor + 10) {
			return faced(TORCH, in);
		}
		return AIR;
	}

	/** The ground's top at a tower's stoop: level with its floor at the door, then a step toward the land. */
	int stoop(Cell c, int ground) {
		int g = this.towers[c.index * 7 + 3];
		return c.k == 1 ? g : Math.max(g - 1, Math.min(g + 1, ground));
	}

	// ---- posterns (walled-city pick g2) ------------------------------------------------------------------------------

	/**
	 * The towers that could hold a postern, between each two gates: those nearest midway (round the ring) whose outer face
	 * has room for a door at the tower's ground floor clear of the stair (gap, tower, dx, dz, nx, nz each). Which of them get
	 * one is down to the land ({@link #bridges}).
	 */
	private final List<int[]> posternRoom = new ArrayList<>();

	private void fitPosterns() {
		int gates = this.gateCount();
		if (gates < 2 || this.towerCount() == 0) {
			return;
		}
		int[] gs = new int[gates];
		for (int g = 0; g < gates; g++) {
			gs[g] = this.gates[g * 4];
		}
		Arrays.sort(gs);
		for (int i = 0; i < gates; i++) {
			int from = gs[i], to = i + 1 < gates ? gs[i + 1] : gs[0] + SPOKES;
			int mid = wrap((from + to) / 2);
			Integer[] order = new Integer[this.towerCount()];
			for (int t = 0; t < order.length; t++) {
				order[t] = t;
			}
			Arrays.sort(order, (p, q) -> Integer.compare(arc(this.towers[p * 7 + 2], mid), arc(this.towers[q * 7 + 2], mid)));
			int found = 0;
			for (int t : order) {
				int s = this.towers[t * 7 + 2];
				if (found >= 3 || arc(s, mid) > (to - from) / 3) {
					break;
				}
				if (arc(s, from) < 12 || arc(s, to) < 12) {
					continue;
				}
				int[] door = this.posternDoor(t);
				if (door != null) {
					this.posternRoom.add(new int[] {i, t, door[0], door[1], door[2], door[3]});
					found++;
				}
			}
		}
	}

	/** Spokes between {@code a} and {@code b}, the short way round. */
	private static int arc(int a, int b) {
		int d = Math.floorMod(a - b, SPOKES);
		return Math.min(d, SPOKES - d);
	}

	/** Where in tower {@code t}'s outer face a postern's door fits (dx, dz, nx, nz), or null. */
	private int @Nullable [] posternDoor(int t) {
		int tx = this.towers[t * 7], tz = this.towers[t * 7 + 1], g = this.towers[t * 7 + 3], roof = this.towers[t * 7 + 4], phase = this.towers[t * 7 + 6];
		int rx = tx - this.cx, rz = tz - this.cz;
		int dir = 0;
		for (int k = 1; k < 4; k++) {
			if (DX[k] * rx + DZ[k] * rz > DX[dir] * rx + DZ[dir] * rz) {
				dir = k;
			}
		}
		int nx = DX[dir], nz = DZ[dir];
		for (int along : new int[] {0, -1, 1}) {
			int bx = nx != 0 ? nx * TOWER_HALF : along, bz = nz != 0 ? nz * TOWER_HALF : along;
			if (opens(g, roof, phase, ringIndex(bx - nx, bz - nz), g)) {
				return new int[] {bx, bz, nx, nz};
			}
		}
		return null;
	}

	/** The longest a postern's footbridge runs, out from its door. */
	static final int BRIDGE_MOST = 24;

	/**
	 * The posterns the land allows, one between each two gates where any fits: its footbridge runs straight out from the
	 * door, level across the ditch (over a moat's water), and then a block up or down a step to meet the land past the
	 * bank. A tower whose bridge would run into a lake, or not meet the land within {@link #BRIDGE_MOST}, gets none.
	 */
	void bridges(Ground ground) {
		List<Integer> fields = new ArrayList<>(), tops = new ArrayList<>();
		Cell c = new Cell();
		int done = -1;
		for (int[] room : this.posternRoom) {
			if (room[0] == done) {
				continue;
			}
			int t = room[1], bx = room[2], bz = room[3], nx = room[4], nz = room[5];
			int x0 = this.towers[t * 7] + bx, z0 = this.towers[t * 7 + 1] + bz;
			int prev = this.towers[t * 7 + 3];
			List<Integer> mine = new ArrayList<>();
			int len = 0;
			for (int k = 1; k <= BRIDGE_MOST; k++) {
				int x = x0 + nx * k, z = z0 + nz * k;
				if (this.classify(x, z, c) && (c.kind == C_GATE || c.kind == C_CAUSEWAY || c.kind == C_APPROACH || c.kind == C_TOWER
					|| c.kind == C_STOOP || c.kind == C_BAND)) {
					break;
				}
				double off = this.offset(x, z);
				int floor = ground.floor(x, z);
				boolean ditch = off >= BERM_OUT && off < DITCH_OUT;
				boolean moat = this.water != NONE && this.moat[wrap((int)Math.round(theta(x - this.cx, z - this.cz) / (2.0 * Math.PI) * SPOKES))];
				if (!ditch && ground.surface(x, z) > floor) {
					// (it would run into a lake)
					break;
				}
				int want = ditch ? (moat ? this.water + 1 : prev) : floor;
				int h = Math.max(prev - 1, Math.min(prev + 1, want));
				mine.add(h);
				prev = h;
				if (off >= BANK_OUT + 1.0 && Math.abs(h - floor) <= 1) {
					len = k;
					break;
				}
			}
			if (len == 0) {
				continue;
			}
			fields.addAll(List.of(t, bx, bz, nx, nz, len, tops.size()));
			tops.addAll(mine);
			done = room[0];
		}
		this.setPosterns(fields.stream().mapToInt(Integer::intValue).toArray(), tops.stream().mapToInt(Integer::intValue).toArray());
	}

	/** The posterns this ring has ({@link #bridges}, or as saved with its piece): their doors open in their towers' faces. */
	void setPosterns(int[] fields, int[] tops) {
		this.posterns = fields;
		this.bridgeTops = tops;
		for (int p = 0; p < this.posternCount(); p++) {
			int t = fields[p * POSTERN_FIELDS];
			int[] grown = Arrays.copyOf(this.doors[t], this.doors[t].length + 3);
			grown[grown.length - 3] = fields[p * POSTERN_FIELDS + 1];
			grown[grown.length - 2] = fields[p * POSTERN_FIELDS + 2];
			grown[grown.length - 1] = this.towers[t * 7 + 3];
			this.doors[t] = grown;
		}
	}

	/** Each postern's footbridge's tops, column by column out from its door. */
	int[] bridgeTops = new int[0];

	int posternCount() {
		return this.posterns.length / POSTERN_FIELDS;
	}

	/** The posterns' fields, as saved with the wall's piece. */
	int[] posternFields() {
		return this.posterns;
	}

	/** Postern {@code p}'s floor (its tower's ground floor). */
	int posternFloor(int p) {
		return this.towers[this.posterns[p * POSTERN_FIELDS] * 7 + 3];
	}

	/** The tower postern {@code p} goes out through. */
	int posternTower(int p) {
		return this.posterns[p * POSTERN_FIELDS];
	}

	/** The world x, z of the column {@code k} out from postern {@code p}'s door (0: the doorway itself, in the tower's face). */
	int[] posternAt(int p, int k) {
		int t = this.posterns[p * POSTERN_FIELDS];
		int x = this.towers[t * 7] + this.posterns[p * POSTERN_FIELDS + 1] + this.posterns[p * POSTERN_FIELDS + 3] * k;
		int z = this.towers[t * 7 + 1] + this.posterns[p * POSTERN_FIELDS + 2] + this.posterns[p * POSTERN_FIELDS + 4] * k;
		return new int[] {x, z};
	}

	/** Postern {@code p}'s bridge's length (columns out from the door). */
	int posternReach(int p) {
		return this.posterns[p * POSTERN_FIELDS + 5];
	}

	/** Where one stands at the far end of postern {@code p}'s bridge: x, y, z. */
	int[] posternEnd(int p) {
		int[] xz = this.posternAt(p, this.posternReach(p));
		return new int[] {xz[0], this.bridgeTops[this.posterns[p * POSTERN_FIELDS + 6] + this.posternReach(p) - 1] + 1, xz[1]};
	}

	/** The two blocks postern {@code p}'s door fills when barred: x, y, z triples. */
	int[] posternLeaf(int p) {
		int[] xz = this.posternAt(p, 0);
		int floor = this.posternFloor(p);
		return new int[] {xz[0], floor + 1, xz[1], xz[0], floor + 2, xz[1]};
	}

	/** The top of bridge column {@code c}. */
	int bridge(Cell c) {
		return this.bridgeTops[this.posterns[c.index * POSTERN_FIELDS + 6] + c.k - 1];
	}

	/** Whether bridge column {@code c} spans the ditch. */
	private boolean overDitch(Cell c) {
		double off = this.offset(c.x, c.z);
		return off >= BERM_OUT && off < DITCH_OUT;
	}

	private int bridgeBlock(Cell c, int y, int ground, boolean wet) {
		int h = this.bridge(c);
		if (y > h) {
			return y <= Math.max(ground, h + 2) ? AIR : KEEP;
		}
		if (!this.overDitch(c)) {
			if (y == h) {
				return h > ground ? PLANKS : KEEP;
			}
			return y > ground ? FILL : KEEP;
		}
		if (y == h) {
			return PLANKS;
		}
		if (wet) {
			return KEEP;
		}
		int f = this.ditchFloor(c, ground);
		if (this.water != NONE && this.moat[c.spoke]) {
			return y <= f ? (y > ground ? FILL : KEEP) : y <= this.water ? WATER : AIR;
		}
		return y <= f ? KEEP : AIR;
	}

	// ---- causeways, approaches and the ditch -------------------------------------------------------------------------

	/** The road's top at a causeway or approach column: sloping a block a step from the gate's floor to the land. */
	int road(Cell c, int ground) {
		int floor = this.gates[c.index * 4 + 2];
		int h = Math.max(floor - c.k, Math.min(floor + c.k, ground));
		if (c.kind == C_CAUSEWAY && this.water != NONE) {
			h = Math.max(h, this.water + 1);
		}
		return h;
	}

	private int roadBlock(Cell c, int y, int ground) {
		int h = this.road(c, ground);
		if (y == h) {
			return PATH;
		} else if (y < h) {
			return y <= ground ? KEEP : FILL;
		}
		// a raised causeway's low walls
		if (c.kind == C_CAUSEWAY && Math.abs(c.b) == CAUSEWAY_HALF && y == h + 1 && h > ground + 1) {
			return WALL;
		}
		return y <= Math.max(ground, h + 2) ? AIR : KEEP;
	}

	int ditchFloor(Cell c, int ground) {
		if (this.water != NONE && this.moat[c.spoke]) {
			return this.water - 2;
		}
		int f = ground - DITCH_DEEP;
		return this.water != NONE ? Math.max(f, this.water + 1) : f;
	}

	private int ditchBlock(Cell c, int y, int ground) {
		int f = this.ditchFloor(c, ground);
		if (this.water != NONE && this.moat[c.spoke]) {
			if (y <= f) {
				return y > ground ? FILL : KEEP;
			} else if (y <= this.water) {
				return WATER;
			}
			return y <= ground ? AIR : KEEP;
		}
		return y > f && y <= ground ? AIR : KEEP;
	}

	// ================================================================================================================
	// Under siege (CitySieges)

	interface BlockSink {
		void at(int x, int y, int z);
	}

	/**
	 * What a siege needs of the wall ({@link CitySieges}, kept here so the wall walk-through can check them): half the
	 * width of the breach and of the earth heaped before it, how much higher the breach's sides stand, where the party
	 * rallies (out from the inner face), the walls a ladder's set against, and the walls the great tower meets.
	 */
	static final double SIEGE_HALF = 2.5, SIEGE_BREACH_SLOPE = 0.35, SIEGE_RALLY_OUT = BANK_OUT + 8.0;
	static final int SIEGE_LADDER_LOW = 9, SIEGE_LADDER_HIGH = 17, SIEGE_TOWER_LOW = 9, SIEGE_TOWER_HIGH = 17;

	/** Stretches further round than this from the way a party comes (radians) aren't taken for its front. */
	static final double FRONT_ROUND = Math.PI * 0.4;

	/**
	 * The spoke of the middle of the stretch between two towers a party coming from the angle {@code want} (radians) takes
	 * for its front: one near that way round the ring, and of those the one whose face stands least high over the land
	 * outside ({@code land}), the easiest to climb and to bring down.
	 */
	int frontSpoke(double want, Heights land) {
		Cell c = new Cell();
		int spoke = -1;
		double best = Double.MAX_VALUE;
		for (int[] stop : this.rampart()) {
			if (!this.classify(stop[0], stop[2], c) || c.kind != C_BAND) {
				continue;
			}
			double off = Math.abs(Math.IEEEremainder(c.theta - want, 2.0 * Math.PI));
			if (off > FRONT_ROUND) {
				continue;
			}
			int[] foot = this.foot(c.spoke);
			double score = off / (Math.PI / 6.0) + Math.max(0, this.top[c.spoke] + 2 - land.standing(foot[0], foot[1]) - SIEGE_LADDER_HIGH);
			if (score < best) {
				spoke = c.spoke;
				best = score;
			}
		}
		return spoke >= 0 ? spoke : wrap((int)Math.round(want / (2.0 * Math.PI) * SPOKES));
	}

	/** The gate whose spoke lies nearest {@code spoke} round the ring, or -1 with none. */
	int nearestGate(int spoke) {
		int gate = -1;
		double best = Double.MAX_VALUE;
		for (int g = 0; g < this.gateCount(); g++) {
			double off = Math.abs(Math.IEEEremainder(angle(this.gates[g * 4]) - angle(spoke), 2.0 * Math.PI));
			if (off < best) {
				gate = g;
				best = off;
			}
		}
		return gate;
	}

	/** The world x, z at {@code d} out from the inner face along {@code spoke}. */
	double[] out(int spoke, double d) {
		double a = angle(spoke);
		return new double[] {this.cx + Math.cos(a) * (this.r[spoke] + d), this.cz + Math.sin(a) * (this.r[spoke] + d)};
	}

	/** The column at the wall's outer foot along {@code spoke}: the first out from the band that isn't the wall's (x, z). */
	int[] foot(int spoke) {
		Cell c = new Cell();
		for (double d = THICK; d < DITCH_OUT; d += 0.2) {
			double[] xz = this.out(spoke, d);
			int x = (int)Math.floor(xz[0]), z = (int)Math.floor(xz[1]);
			this.classify(x, z, c);
			if (c.kind == C_BERM || c.kind == C_DITCH) {
				return new int[] {x, z};
			}
		}
		double[] xz = this.out(spoke, BERM_OUT);
		return new int[] {(int)Math.floor(xz[0]), (int)Math.floor(xz[1])};
	}

	/** How far the column {@code x, z} lies across from the line out along {@code spoke} (blocks, either side). */
	double across(int spoke, int x, int z) {
		double a = angle(spoke);
		return -Math.sin(a) * (x + 0.5 - this.cx) + Math.cos(a) * (z + 0.5 - this.cz);
	}

	/** Where one would stand on a column outside the wall's band as the land lies now: over its top solid block, or over the water on it. */
	interface Heights {
		int standing(int x, int z);
	}

	/**
	 * The ground a siege leaves at the front along {@code spoke}, {@code half} across either side: earth heaped before it
	 * (the ditch filled, and a ramp on over the bank where the land outside lies low) and a gap through the band, so that one
	 * can walk from the land outside, over the filled ditch, through the breach, into the town, never more than a block up or
	 * down at a step. Every column's height is the highest the land round it allows (the land inside and outside the wall
	 * as {@code land} finds it, less a block for each block away), and never lower than its land is now.
	 */
	static final class Assault {
		/** The columns before the front, outermost first: x, z, and where one stands once earth is heaped there (up out of any water). */
		final int[] fill;
		/** The band's columns the breach goes through: x, z, and where one stands on what's left of the wall. */
		final int[] breach;

		Assault(int[] fill, int[] breach) {
			this.fill = fill;
			this.breach = breach;
		}

		/** Where one stands on column {@code x, z} once the earth's heaped, or {@code otherwise} if none is heaped there. */
		int filled(int x, int z, int otherwise) {
			for (int i = 0; i < this.fill.length; i += 3) {
				if (this.fill[i] == x && this.fill[i + 1] == z) {
					return this.fill[i + 2];
				}
			}
			return otherwise;
		}
	}

	/** How far out from the bank the ramp may run (blocks). */
	static final int RAMP_OUT = 10;

	Assault assault(int spoke, double half, Heights land) {
		double[] mid = this.out(spoke, (BANK_OUT + RAMP_OUT) / 2.0);
		int reach = (int)Math.ceil(BANK_OUT + RAMP_OUT + half);
		Cell c = new Cell();
		// x, z, kind (0 inside, 1 band, 2 outside), height now (outside and inside), d
		List<double[]> cols = new ArrayList<>();
		for (int x = (int)Math.floor(mid[0]) - reach; x <= (int)Math.floor(mid[0]) + reach; x++) {
			for (int z = (int)Math.floor(mid[1]) - reach; z <= (int)Math.floor(mid[1]) + reach; z++) {
				double d = this.offset(x, z);
				if (d < -3.0 || d > BANK_OUT + RAMP_OUT || Math.abs(this.across(spoke, x, z)) > half) {
					continue;
				}
				// (only the band's own stretch between towers: never a tower, a gatehouse or its road)
				boolean ring = this.classify(x, z, c);
				if (c.kind == C_TOWER || c.kind == C_GATE || c.kind == C_CAUSEWAY || c.kind == C_APPROACH || c.kind == C_STOOP) {
					continue;
				}
				int kind = d < 0 ? 0 : ring && c.kind == C_BAND ? 1 : 2;
				cols.add(new double[] {x, z, kind, kind == 1 ? 0 : land.standing(x, z), d});
			}
		}
		int n = cols.size();
		int[] at = new int[n];
		for (int i = 0; i < n; i++) {
			double[] p = cols.get(i);
			int best = p[2] == 1 ? Integer.MIN_VALUE : (int)p[3];
			for (double[] q : cols) {
				if (q[2] != 1) {
					best = Math.max(best, (int)q[3] - (int)(Math.abs(q[0] - p[0]) + Math.abs(q[1] - p[1])));
				}
			}
			at[i] = best;
		}
		List<double[]> fill = new ArrayList<>(), breach = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			double[] p = cols.get(i);
			if (p[2] == 1) {
				breach.add(new double[] {p[0], p[1], at[i], p[4]});
			} else if (p[2] == 2) {
				fill.add(new double[] {p[0], p[1], at[i], p[4]});
			}
		}
		fill.sort((p, q) -> Double.compare(q[3], p[3]));
		return new Assault(flat(fill), flat(breach));
	}

	private static int[] flat(List<double[]> rows) {
		int[] out = new int[rows.size() * 3];
		for (int i = 0; i < rows.size(); i++) {
			out[i * 3] = (int)rows.get(i)[0];
			out[i * 3 + 1] = (int)rows.get(i)[1];
			out[i * 3 + 2] = (int)rows.get(i)[2];
		}
		return out;
	}

	/**
	 * The blocks of {@code assault}'s breach at {@code spoke} once {@code share} of it (0 to 1) has come down: from three over
	 * the walk down toward where one will stand on what's left, deepest in the middle, its sides {@code slope} of the way
	 * higher at {@code half} across.
	 */
	void breach(int spoke, Assault assault, double share, double half, double slope, BlockSink sink) {
		int high = this.top[spoke] + 3;
		int least = Integer.MAX_VALUE;
		for (int i = 0; i < assault.breach.length; i += 3) {
			least = Math.min(least, assault.breach[i + 2]);
		}
		double depth = (high - least + 1) * share;
		for (int i = 0; i < assault.breach.length; i += 3) {
			int x = assault.breach[i], z = assault.breach[i + 1];
			double side = Math.abs(this.across(spoke, x, z));
			double here = depth * (1.0 - slope * Math.max(0.0, side - 0.5) / half);
			int low = Math.max(assault.breach[i + 2], (int)Math.ceil(high + 1 - here));
			for (int y = high; y >= low; y--) {
				sink.at(x, y, z);
			}
		}
	}

	// ================================================================================================================
	// Helpers

	interface PointSink {
		void at(int x, int z);
	}

	/** Every other block round a box's edge, and its corners. */
	static void perimeter(int[] b, PointSink sink) {
		for (int x = b[0]; x <= b[2]; x += 2) {
			sink.at(x, b[1]);
			sink.at(x, b[3]);
		}
		for (int z = b[1]; z <= b[3]; z += 2) {
			sink.at(b[0], z);
			sink.at(b[2], z);
		}
		sink.at(b[2], b[1]);
		sink.at(b[0], b[3]);
		sink.at(b[2], b[3]);
	}

	static double[] maxFilter(double[] v, int half) {
		double[] out = new double[v.length];
		for (int i = 0; i < v.length; i++) {
			double m = 0;
			for (int j = -half; j <= half; j++) {
				m = Math.max(m, v[Math.floorMod(i + j, v.length)]);
			}
			out[i] = m;
		}
		return out;
	}

	static double[] average(double[] v, int half) {
		double[] out = new double[v.length];
		for (int i = 0; i < v.length; i++) {
			double sum = 0;
			for (int j = -half; j <= half; j++) {
				sum += v[Math.floorMod(i + j, v.length)];
			}
			out[i] = sum / (2 * half + 1);
		}
		return out;
	}

	static double[] toDouble(int[] v) {
		double[] out = new double[v.length];
		for (int i = 0; i < v.length; i++) {
			out[i] = v[i];
		}
		return out;
	}

	/** Raised where needed so no two neighbouring spokes differ by more than {@code step} (round the ring both ways, twice). */
	static void raise(double[] v, double step) {
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i < v.length * 2; i++) {
				v[i % v.length] = Math.max(v[i % v.length], v[Math.floorMod(i - 1, v.length)] - step);
			}
			for (int i = v.length * 2; i >= 0; i--) {
				v[i % v.length] = Math.max(v[i % v.length], v[(i + 1) % v.length] - step);
			}
		}
	}

	/** Lowered where needed so no two neighbouring spokes differ by more than {@code step}. */
	static void lower(double[] v, double step) {
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i < v.length * 2; i++) {
				v[i % v.length] = Math.min(v[i % v.length], v[Math.floorMod(i - 1, v.length)] + step);
			}
			for (int i = v.length * 2; i >= 0; i--) {
				v[i % v.length] = Math.min(v[i % v.length], v[(i + 1) % v.length] + step);
			}
		}
	}

	static int mode(List<Integer> values) {
		if (values.isEmpty()) {
			return NONE;
		}
		java.util.Map<Integer, Integer> counts = new java.util.HashMap<>();
		int best = NONE, most = 0;
		for (int v : values) {
			int c = counts.merge(v, 1, Integer::sum);
			if (c > most || c == most && v < best) {
				most = c;
				best = v;
			}
		}
		return best;
	}

	/** Runs of true shorter than {@code least} spokes made false. */
	static void dropShortRuns(boolean[] v, int least) {
		int n = v.length, start = -1;
		for (int i = 0; i < n; i++) {
			if (!v[i]) {
				start = i;
				break;
			}
		}
		if (start < 0) {
			return;
		}
		int i = 0;
		while (i < n) {
			int at = (start + i) % n;
			if (!v[at]) {
				i++;
				continue;
			}
			int len = 0;
			while (i + len < n && v[(start + i + len) % n]) {
				len++;
			}
			if (len < least) {
				for (int j = 0; j < len; j++) {
					v[(start + i + j) % n] = false;
				}
			}
			i += len;
		}
	}
}
