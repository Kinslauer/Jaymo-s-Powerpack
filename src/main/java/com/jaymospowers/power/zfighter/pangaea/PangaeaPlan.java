package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Where everything lies on the joined land: one continent in one sea, broken into pieces about {@link #CELL} blocks across,
 * each a piece of one world. Everything here is worked out from the seed and the worlds that go in, and nothing is kept, so
 * any chunk can be asked about on any thread and a piece is the same every time it's asked for.
 * <p>
 * About a third of the pieces are the Overworld's ({@link #HOME}); the world that fell has one, by the middle; the rest are
 * dealt out evenly, the Nether and the Aether twice as often as a lost world, and no world is laid beside itself where that
 * can be helped. The Maw's two, its ruins and Los Perrito, have a piece each, inland and side by side; and so do the two halves of
 * the Spared, the east of it to the east, with the seam between them where its own line ran.
 */
public final class PangaeaPlan {
	/** How wide a piece is, and how far from the middle the land runs (blocks). */
	public static final int CELL = 800, REACH = 2900;
	/** What of the land is the Overworld's own. */
	static final double HOME = 1.0 / 3.0;
	/** How far the seams wander off straight, broadly and finely (blocks). */
	private static final double WANDER = 190.0, WANDER_WIDE = 330.0, RAGGED = 16.0, RAGGED_WIDE = 23.0;

	/** The worlds a piece can be of. */
	public enum World {
		OVERWORLD, NETHER, AETHER, FELL, MOON, RUSTFALL, GLACIA, CINDER, VERDANT, SOLMERE, WROTH, HALFDAY, FATHOM, TWAIN, CULLET, LONGBONE, WORKS,
		// (told apart by their places here in every joined land there is already: a new one goes last)
		MAW, PERRITO,
		// (the Spared, on either side of its line)
		SPARED_EAST, SPARED_WEST;

		/** The Far Shore's world this is, or null for one of our own. */
		public @Nullable ShoreWorld shore() {
			return this.ordinal() < HALFDAY.ordinal() || this.maw() || this.half() ? null : ShoreWorld.valueOf(this.name());
		}

		/** The Maw's ground, its ruins or its city: cut out of the Maw as it stands, not made afresh ({@link PangaeaCut}). */
		public boolean maw() {
			return this == MAW || this == PERRITO;
		}

		/** Whether it's one half of the Spared, which has a lord on either side of its line. */
		public boolean half() {
			return this == SPARED_EAST || this == SPARED_WEST;
		}

		/** The other half of the Spared, or null for anywhere else. */
		public @Nullable World other() {
			return this == SPARED_EAST ? SPARED_WEST : this == SPARED_WEST ? SPARED_EAST : null;
		}

		/**
		 * Whether a piece of it has people on it, and a lord: nobody lived on the Far Shore's but beasts, and they came along; and
		 * nobody has lived in the Maw's streets since it broke.
		 */
		public boolean peopled() {
			return this != OVERWORLD && this.shore() == null && !this.maw();
		}
	}

	/** A world that came down after the lands had joined, and which piece it took. */
	public record Landed(World world, int cellX, int cellZ) {
	}

	/**
	 * What lies at a spot: whose piece it is and which ({@code cellX}, {@code cellZ}), how far it is to the next piece
	 * ({@code seam}), and how far inland from the sea ({@code shore}, less than 0 out at sea). Blocks, near enough.
	 */
	public record Spot(World world, int cellX, int cellZ, double seam, double shore) {
		public boolean land() {
			return this.shore > 0.0;
		}
	}

	private final long seed;
	private final int middleX, middleZ;
	private final Map<Long, World> pieces;

	/** Of the pieces that came later, those that came down in the sea and made land of their own there. */
	private final Set<Long> risen = new HashSet<>();

	public PangaeaPlan(long seed, int middleX, int middleZ, List<World> joined) {
		this(seed, middleX, middleZ, joined, List.of());
	}

	public PangaeaPlan(long seed, int middleX, int middleZ, List<World> joined, List<Landed> landed) {
		this.seed = seed * 31L + 7L;
		this.middleX = middleX;
		this.middleZ = middleZ;
		Map<Long, World> dealt = this.deal(joined);
		if (!landed.isEmpty()) {
			dealt = new HashMap<>(dealt);
			for (Landed one : landed) {
				double[] heart = this.heart(one.cellX, one.cellZ);
				if (this.shore((int) heart[0], (int) heart[1]) < INLAND) {
					this.risen.add(key(one.cellX, one.cellZ));
				}
				dealt.put(key(one.cellX, one.cellZ), one.world);
			}
			dealt = Map.copyOf(dealt);
		}
		this.pieces = dealt;
	}

	/** A piece whose heart is this far in from the sea is on the land already; one that isn't makes its own, this far in from its edge (blocks). */
	static final double INLAND = 120.0;
	private static final double RIM = 46.0;

	/** The pieces a world could come down on: the Overworld's own, well inland; and, for when there's none of those left, those in the sea off the coast, nearest first. */
	List<int[]> wild() {
		List<int[]> land = new ArrayList<>(), sea = new ArrayList<>();
		int most = REACH / CELL + 4;
		for (int i = -most; i <= most; i++) {
			for (int j = -most; j <= most; j++) {
				double[] at = this.heart(i, j);
				double shore = this.shore((int) at[0], (int) at[1]);
				World world = this.pieces.get(key(i, j));
				if (world == World.OVERWORLD && shore > INLAND * 2.0) {
					land.add(new int[] {i, j});
				} else if (world == null && shore < -CELL * 0.5) {
					sea.add(new int[] {i, j});
				}
			}
		}
		sea.sort(Comparator.comparingDouble(c -> -this.shore((int) this.heart(c[0], c[1])[0], (int) this.heart(c[0], c[1])[1])));
		land.addAll(sea);
		return land;
	}

	/** The first piece there is of {@code world} ({x, z}), or null. */
	int @Nullable [] of(World world) {
		for (Map.Entry<Long, World> piece : this.pieces.entrySet()) {
			if (piece.getValue() == world) {
				return new int[] {(int) (piece.getKey() >> 32), piece.getKey().intValue()};
			}
		}
		return null;
	}

	/** Every piece with land in it, and whose it is. */
	public Map<Long, World> pieces() {
		return this.pieces;
	}

	long seed() {
		return this.seed;
	}

	public int middleX() {
		return this.middleX;
	}

	public int middleZ() {
		return this.middleZ;
	}

	/** The middle of a piece (x, z), before its seams wander. */
	public double[] heart(int cellX, int cellZ) {
		return new double[] {this.middleX + (cellX + 0.15 + 0.7 * hash(this.seed + 21L, cellX, cellZ)) * CELL,
			this.middleZ + (cellZ + 0.15 + 0.7 * hash(this.seed + 22L, cellX, cellZ)) * CELL};
	}

	public Spot at(int x, int z) {
		double wx = x + (broad(this.seed + 3L, x / WANDER_WIDE, z / WANDER_WIDE) - 0.5) * WANDER * 2.0
			+ (broad(this.seed + 5L, x / RAGGED_WIDE, z / RAGGED_WIDE) - 0.5) * RAGGED;
		double wz = z + (broad(this.seed + 4L, x / WANDER_WIDE, z / WANDER_WIDE) - 0.5) * WANDER * 2.0
			+ (broad(this.seed + 6L, x / RAGGED_WIDE, z / RAGGED_WIDE) - 0.5) * RAGGED;
		int cx = floor((wx - this.middleX) / CELL), cz = floor((wz - this.middleZ) / CELL);
		double near = Double.MAX_VALUE, next = Double.MAX_VALUE;
		int nx = 0, nz = 0;
		double hx = 0.0, hz = 0.0, ox = 0.0, oz = 0.0;
		for (int i = cx - 2; i <= cx + 2; i++) {
			for (int j = cz - 2; j <= cz + 2; j++) {
				double px = this.middleX + (i + 0.15 + 0.7 * hash(this.seed + 21L, i, j)) * CELL;
				double pz = this.middleZ + (j + 0.15 + 0.7 * hash(this.seed + 22L, i, j)) * CELL;
				double d = (px - wx) * (px - wx) + (pz - wz) * (pz - wz);
				if (d < near) {
					next = near;
					ox = hx;
					oz = hz;
					near = d;
					nx = i;
					nz = j;
					hx = px;
					hz = pz;
				} else if (d < next) {
					next = d;
					ox = px;
					oz = pz;
				}
			}
		}
		// the way to the line halfway between the two nearest middles
		double apart = Math.sqrt((ox - hx) * (ox - hx) + (oz - hz) * (oz - hz));
		double seam = apart < 1.0 ? 0.0 : (next - near) / (2.0 * apart);
		return new Spot(this.pieces.getOrDefault(key(nx, nz), World.OVERWORLD), nx, nz, seam,
			this.risen.contains(key(nx, nz)) ? Math.max(this.shore(x, z), seam - RIM + (broad(this.seed + 43L, x / 170.0, z / 170.0) - 0.5) * 50.0) : this.shore(x, z));
	}

	/** How far inland (x, z) is, less than 0 at sea. */
	double shore(int x, int z) {
		double dx = (x - this.middleX) / 1.12, dz = z - this.middleZ;
		double coast = broad(this.seed + 41L, x / 900.0, z / 900.0) - 0.5, inlets = broad(this.seed + 43L, x / 170.0, z / 170.0) - 0.5;
		return REACH - Math.sqrt(dx * dx + dz * dz) + coast * 1500.0 + inlets * 170.0;
	}

	/** The height the land is drawn to at its seams and shores, over the sea: every piece can work it out without its neighbour. */
	public double line(int x, int z) {
		return 5.0 + 24.0 * Math.pow(broad(this.seed + 51L, x / 420.0, z / 420.0), 1.6) + 3.0 * (broad(this.seed + 52L, x / 40.0, z / 40.0) - 0.5);
	}

	/** Whether the seam gapes at (x, z), and how badly: 0 where it holds, up to 1. */
	public double gape(int x, int z) {
		return Math.clamp((broad(this.seed + 61L, x / 130.0, z / 130.0) - 0.52) * 6.0, 0.0, 1.0);
	}

	/** A slow roll over a piece's own ground (0 to 1), for what comes and goes inside it: a Nether piece's roof, islands over the Aether's. */
	public double patch(int x, int z) {
		return broad(this.seed + 71L, x / 150.0, z / 150.0);
	}

	private Map<Long, World> deal(List<World> joined) {
		List<int[]> cells = new ArrayList<>();
		int most = REACH / CELL + 3;
		for (int i = -most; i <= most; i++) {
			for (int j = -most; j <= most; j++) {
				double[] at = this.heart(i, j);
				if (this.shore((int) at[0], (int) at[1]) > -CELL * 0.45) {
					cells.add(new int[] {i, j});
				}
			}
		}
		Map<Long, World> dealt = new HashMap<>();
		List<World> others = new ArrayList<>();
		for (World world : joined) {
			if (world == World.FELL || world == World.OVERWORLD || world.maw() || world.half() || others.contains(world)) {
				continue;
			}
			others.add(world);
		}
		cells.sort(Comparator.comparingDouble(c -> Math.hypot(c[0] + 0.5, c[1] + 0.5)));
		if (joined.contains(World.FELL)) {
			// not the very middle: that's where people woke, and it is the Overworld's
			int[] cell = cells.get(1 + (int) (hash(this.seed + 23L, 1, 1) * 3.0));
			dealt.put(key(cell[0], cell[1]), World.FELL);
		}
		dealt.putIfAbsent(key(cells.getFirst()[0], cells.getFirst()[1]), World.OVERWORLD);
		cells.removeIf(c -> dealt.containsKey(key(c[0], c[1])));
		this.pair(joined.stream().filter(World::maw).distinct().sorted().toList(), false, cells, dealt);
		this.pair(joined.stream().filter(World::half).distinct().sorted().toList(), true, cells, dealt);
		cells.sort(Comparator.comparingDouble(c -> hash(this.seed + 24L, c[0], c[1])));
		Map<World, Double> owed = new java.util.EnumMap<>(World.class);
		double shares = 0.0;
		for (World world : others) {
			shares += world == World.NETHER || world == World.AETHER ? 2.0 : 1.0;
		}
		for (World world : others) {
			owed.put(world, (world == World.NETHER || world == World.AETHER ? 2.0 : 1.0) / shares * (1.0 - HOME) * cells.size());
		}
		owed.put(World.OVERWORLD, others.isEmpty() ? cells.size() : HOME * cells.size());
		for (int[] cell : cells) {
			World best = World.OVERWORLD;
			double most2 = -Double.MAX_VALUE;
			for (Map.Entry<World, Double> entry : owed.entrySet()) {
				double worth = entry.getValue() / 2.0 + hash(this.seed + 25L + entry.getKey().ordinal(), cell[0], cell[1]) * 0.5;
				for (int i = -1; i <= 1; i++) {
					for (int j = -1; j <= 1; j++) {
						if (dealt.get(key(cell[0] + i, cell[1] + j)) == entry.getKey()) {
							worth -= entry.getKey() == World.OVERWORLD ? 0.6 : i == 0 || j == 0 ? 3.0 : 1.0;
						}
					}
				}
				if (entry.getValue() < 0.5) {
					worth -= 6.0;
				}
				if (worth > most2) {
					most2 = worth;
					best = entry.getKey();
				}
			}
			dealt.put(key(cell[0], cell[1]), best);
			owed.merge(best, -1.0, Double::sum);
		}
		return Map.copyOf(dealt);
	}

	/** Two that belong together ({@code going}), side by side and well in from the sea, taken out of {@code cells} before the rest are dealt; {@code across}: the first to the east of the other. */
	private void pair(List<World> going, boolean across, List<int[]> cells, Map<Long, World> dealt) {
		if (going.isEmpty()) {
			return;
		}
		int[] first = null, second = null;
		double most = -Double.MAX_VALUE;
		for (int[] one : cells) {
			for (int[] two : cells) {
				if (Math.abs(one[0] - two[0]) + Math.abs(one[1] - two[1]) != 1 || across && one[0] - two[0] != 1) {
					continue;
				}
				double worth = Math.min(this.inland(one), this.inland(two)) + hash(this.seed + 27L, one[0] * 64 + two[0], one[1] * 64 + two[1]);
				if (worth > most) {
					most = worth;
					first = one;
					second = two;
				}
			}
		}
		if (first == null) {
			return;
		}
		dealt.put(key(first[0], first[1]), going.getFirst());
		if (going.size() > 1) {
			dealt.put(key(second[0], second[1]), going.get(1));
		}
		cells.removeIf(c -> dealt.containsKey(key(c[0], c[1])));
	}

	/** How far in from the sea a piece's middle is, as far as that matters to a city (0 to 1). */
	private double inland(int[] cell) {
		double[] at = this.heart(cell[0], cell[1]);
		return Math.clamp(this.shore((int) at[0], (int) at[1]) / (CELL * 0.9), 0.0, 1.0) * 4.0;
	}

	public static long key(int cellX, int cellZ) {
		return (long) cellX << 32 | cellZ & 0xFFFFFFFFL;
	}

	private static int floor(double v) {
		return (int) Math.floor(v);
	}

	/** 0 to 1, the same every time for the same three. */
	static double hash(long seed, int x, int z) {
		long h = seed ^ x * 341873128712L ^ z * 132897987541L;
		h = (h ^ h >>> 30) * -4658895280553007687L;
		h = (h ^ h >>> 27) * -7723592293110705685L;
		return ((h ^ h >>> 31) >>> 11) * 1.1102230246251565E-16;
	}

	/** {@link #hash} run smoothly from corner to corner. */
	static double smooth(long seed, double x, double z) {
		int ix = floor(x), iz = floor(z);
		double fx = x - ix, fz = z - iz;
		fx = fx * fx * (3.0 - 2.0 * fx);
		fz = fz * fz * (3.0 - 2.0 * fz);
		double a = hash(seed, ix, iz), b = hash(seed, ix + 1, iz), c = hash(seed, ix, iz + 1), d = hash(seed, ix + 1, iz + 1);
		return (a + (b - a) * fx) * (1.0 - fz) + (c + (d - c) * fx) * fz;
	}

	/** Three rolls of {@link #smooth}, each half as wide as the last. */
	static double broad(long seed, double x, double z) {
		return smooth(seed, x, z) * 0.55 + smooth(seed + 100L, x * 2.1, z * 2.1) * 0.3 + smooth(seed + 200L, x * 4.3, z * 4.3) * 0.15;
	}
}
