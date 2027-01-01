package com.jaymospowers.power.web.reef;

import java.util.ArrayList;
import java.util.List;

/**
 * The shape of the Black Reef's land (Andy's picks, 2026-12-29), worked out from the seed and a place alone, in plain numbers: what
 * is at each block of a column ({@link #column}), without a chunk or a world. {@link ReefLand} makes chunks of it.
 * <ul>
 * <li><b>The hide</b>: rolling black ground with ridges standing up to 150 out of it and canyons cut in it, veins run over it.</li>
 * <li><b>The Throats</b>: round shafts going down into the dark, lined with rows of teeth, with a room at the bottom of each where a
 * splinter of the star glows.</li>
 * <li><b>The bones</b>: whole skeletons of things it ate, ribs 70 blocks high, with rooms in their skulls.</li>
 * <li><b>The living black</b>: pools of it in the low ground.</li>
 * <li><b>The belly</b>: under the middle of the world ({@link #BELLY_Y}), a great round hollow where the star it swallowed still burns
 * ({@link #STAR_Y}), held up in the black by thick strands. The ground over it is split and red light comes up through the cracks. Five
 * great Throats wind down to it, and go on round its wall as ledges to its floor, where the King's seat is ({@link #SEAT_Z}).</li>
 * </ul>
 */
public final class ReefShape {
	/** The land's lowest block and how high it goes. */
	public static final int BOTTOM = -192, HEIGHT = 512;
	/** What a block of it is. */
	public static final byte AIR = 0, HIDE = 1, LIVING = 2, DEEP = 3, BONE = 4, VEIN = 5, LIT = 6, POOL = 7, STAR = 8, BEDROCK = 9, SPINE = 10, MARROW = 11, PALE = 12, SINEW = 13;

	// ---- tuning ----
	/** The belly: its middle's height, how far out and up it goes, and its floor. */
	public static final int BELLY_Y = -100, BELLY_FLOOR = -150;
	public static final double BELLY_WIDE = 96.0, BELLY_HIGH = 78.0;
	/** The star in it. */
	public static final int STAR_Y = -112;
	public static final double STAR_RADIUS = 22.0;
	/** The King's seat, on the belly's floor, faces the star. */
	public static final int SEAT_Z = -52;
	/** The ground over the belly, and how far out it's split. */
	private static final double BROW = 86.0;
	private static final double SPLIT = 330.0;
	/** The five great Throats: how many, how far out they open, how far they turn on the way to the belly, how wide they are. */
	private static final int GREAT = 5;
	private static final double OPENS = 172.0, TURN = 2.4, GREAT_WIDE = 8.0;
	/** Where they come out in the belly's wall, and how far round their ledges go from there to its floor. */
	private static final double COMES_OUT = -62.0, LEDGE_TURN = 2.7, LEDGE_WIDE = 7.0;
	/** The other Throats: one to a square this wide, at most. */
	private static final int THROATS = 176;
	private static final double THROAT_SHARE = 0.72, NO_THROATS = 300.0;
	/** The skeletons: one to a square this wide, at most; the gap between ribs, how thick they are, how far out and how high they go. */
	private static final int BEASTS = 370, RIB_GAP = 15, RIB_THICK = 3;
	private static final double BEAST_SHARE = 0.85, NO_BEASTS = 380.0, RIB_OUT = 48.0, RIB_HALF_HIGH = 36.0, RIB_CURL = Math.PI * 0.86;
	/** A skull: half its length, width and height. */
	private static final double SKULL_LONG = 24.0, SKULL_WIDE = 15.0, SKULL_HIGH = 14.0;

	private final long seed;

	public ReefShape(long seed) {
		this.seed = seed ^ 0x5EEDB1ACCEEFL;
	}

	long seed() {
		return this.seed;
	}

	// ---------------------------------------------------------------- noise

	private static double unit(long h) {
		h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
		h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
		return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
	}

	/** 0 to 1, the same always at a place, for each {@code salt}. */
	double at(int salt, int x, int z) {
		return unit(this.seed + salt * 0x632BE59BD9B4E019L + x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL);
	}

	private static double smooth(double t) {
		return t * t * (3.0 - 2.0 * t);
	}

	private static double ease(double t) {
		return smooth(Math.clamp(t, 0.0, 1.0));
	}

	/** Smooth noise, 0 to 1, one bump to a block of {@code x} and {@code z}. */
	private double soft(int salt, double x, double z) {
		int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
		double u = smooth(x - x0), v = smooth(z - z0);
		double a = this.at(salt, x0, z0), b = this.at(salt, x0 + 1, z0), c = this.at(salt, x0, z0 + 1), d = this.at(salt, x0 + 1, z0 + 1);
		return a + (b - a) * u + (c - a + (a - b - c + d) * u) * v;
	}

	private double broad(int salt, double x, double z) {
		return this.soft(salt, x, z) * 0.58 + this.soft(salt + 1, x * 2.13 + 31.7, z * 2.13 - 11.3) * 0.28 + this.soft(salt + 2, x * 4.4 - 5.1, z * 4.4 + 17.9) * 0.14;
	}

	/** How near the middle of a winding line that is: 0 on it, 1 well off it. */
	private double line(int salt, double x, double z, double wide) {
		return Math.min(1.0, Math.abs(this.soft(salt, x, z) * 0.7 + this.soft(salt + 1, x * 2.0, z * 2.0) * 0.3 - 0.5) / wide);
	}

	// ---------------------------------------------------------------- the ground

	/** The top block of the ground at a place, before any Throat goes down in it. */
	public int ground(int x, int z) {
		return (int) Math.round(this.high(x, z) - this.split(x, z));
	}

	private double high(int x, int z) {
		double off = Math.hypot(x, z);
		double h = 62.0 + (this.broad(1, x / 170.0, z / 170.0) - 0.5) * 48.0 + (this.broad(4, x / 38.0, z / 38.0) - 0.5) * 7.0;
		// ridges, where there are any: a sharp back, and steep sides
		double back = 1.0 - Math.abs(2.0 * this.broad(7, x / 240.0, z / 240.0) - 1.0) * 1.7;
		double some = ease((this.broad(10, x / 430.0, z / 430.0) - 0.42) / 0.16) * ease((off - 250.0) / 160.0);
		if (back > 0.0) {
			h += some * back * back * back * 92.0 * (0.86 + 0.28 * this.soft(13, x / 14.0, z / 14.0));
		}
		// canyons
		double cut = 1.0 - ease(this.line(14, x / 250.0, z / 250.0, 0.055));
		h -= cut * 46.0 * ease((off - 340.0) / 80.0);
		// the brow over the belly
		h += (BROW + (this.broad(4, x / 38.0, z / 38.0) - 0.5) * 10.0 - h) * ease((230.0 - off) / 120.0);
		return Math.max(h, 14.0);
	}

	/** How deep the ground is split there, over the star: 0 where it isn't. */
	private double split(int x, int z) {
		double off = Math.hypot(x, z);
		if (off > SPLIT) {
			return 0.0;
		}
		double crack = 1.0 - ease(this.line(17, x / 74.0, z / 74.0, 0.045));
		return crack <= 0.0 ? 0.0 : crack * (6.0 + 30.0 * ease((SPLIT - off) / 220.0)) * ease((SPLIT - off) / 40.0);
	}

	/** Whether a pool of the living black lies there. */
	boolean pool(int x, int z) {
		return Math.hypot(x, z) > 120.0 && this.broad(20, x / 27.0, z / 27.0) > 0.712 && this.split(x, z) < 1.0;
	}

	// ---------------------------------------------------------------- the Throats

	/** A Throat: its middle, how wide it is, how deep it goes, and how it winds. */
	private record Throat(double x, double z, double wide, int bottom, double turn) {
		double x(int y) {
			return this.x + 6.0 * Math.sin(y / 23.0 + this.turn);
		}

		double z(int y) {
			return this.z + 6.0 * Math.cos(y / 29.0 + this.turn * 2.0);
		}
	}

	/** The Throat of the square that's in, or null. */
	private Throat throat(int x, int z) {
		int cx = Math.floorDiv(x, THROATS), cz = Math.floorDiv(z, THROATS);
		if (this.at(21, cx, cz) > THROAT_SHARE) {
			return null;
		}
		double px = (cx + 0.3 + 0.4 * this.at(22, cx, cz)) * THROATS, pz = (cz + 0.3 + 0.4 * this.at(23, cx, cz)) * THROATS;
		if (Math.hypot(px, pz) < NO_THROATS) {
			return null;
		}
		return new Throat(px, pz, 6.5 + 4.5 * this.at(24, cx, cz), (int) (-62.0 - 80.0 * this.at(25, cx, cz)), this.at(26, cx, cz) * 6.28);
	}

	private static final int TEETH = 9, ROW = 12;

	private void throat(Throat t, int x, int z, int top, byte[] out) {
		if (Math.hypot(x - t.x, z - t.z) > 34.0) {
			return;
		}
		int mouth = this.ground((int) t.x, (int) t.z);
		for (int y = Math.max(top, mouth) + 1; y >= t.bottom; y--) {
			double dx = x - t.x(y), dz = z - t.z(y), off = Math.hypot(dx, dz);
			double wide = t.wide * (1.0 + 0.7 * ease((y - mouth + 16.0) / 18.0));
			if (off < wide) {
				byte what = AIR;
				int row = Math.floorMod(y, ROW);
				if (row < 4 && off > wide - 5.5 + row * 1.3) {
					double turn = (Math.atan2(dz, dx) / (Math.PI * 2.0) + 1.0 + (Math.floorDiv(y, ROW) & 1) * 0.5 / TEETH) * TEETH;
					double aside = Math.abs(turn - Math.floor(turn) - 0.5) / TEETH * Math.PI * 2.0 * off;
					what = aside < 1.25 ? BONE : AIR;
				}
				put(out, y, what);
			} else if (off < wide + 2.0 && y <= top) {
				put(out, y, Math.sin(Math.atan2(dz, dx) * 4.0 + y / 11.0 + t.turn) > 0.95 ? VEIN : LIVING);
			}
		}
		// the room at the bottom, with a splinter of the star in it
		double dx = x - t.x(t.bottom), dz = z - t.z(t.bottom), off = Math.hypot(dx, dz);
		for (int y = t.bottom - 9; y <= t.bottom + 11; y++) {
			double dy = y - t.bottom, in = off * off / 400.0 + dy * dy / 121.0;
			if (in > 1.3) {
				continue;
			}
			boolean floor = dy < -5.0 + this.soft(28, x / 6.0, z / 6.0) * 2.0;
			if (in > 1.0) {
				put(out, y, LIVING);
			} else if (off * off + (dy + 4.0) * (dy + 4.0) < 7.0) {
				put(out, y, STAR);
			} else {
				put(out, y, floor ? off > 9.0 && this.soft(29, x / 5.0, z / 5.0) > 0.66 ? POOL : LIVING : AIR);
			}
		}
	}

	// ---------------------------------------------------------------- the belly

	/** How far out the belly's wall is at {@code y}, that way round (0: there's none). */
	private double wall(double y, double turn) {
		double up = (y - BELLY_Y) / BELLY_HIGH;
		if (up * up >= 1.0) {
			return 0.0;
		}
		// (round once, so the noise meets itself)
		double rough = this.soft(31, 40.0 + 5.0 * Math.cos(turn), y / 17.0 + 5.0 * Math.sin(turn)) - 0.5;
		return Math.max(0.0, BELLY_WIDE * Math.sqrt(1.0 - up * up) + rough * 9.0);
	}

	private double floor(int x, int z) {
		double rough = this.broad(33, x / 24.0, z / 24.0) * 5.0 - 2.0;
		double seat = ease((20.0 - Math.hypot(x, z - SEAT_Z)) / 8.0);
		return BELLY_FLOOR + rough * (1.0 - seat);
	}

	/** The strands that hold the star: which way each goes from it (x, y, z), and how thick it is there. */
	private static final double[][] STRANDS = {{0.12, 1.0, 0.08, 4.5}, {1.0, 0.45, 0.2, 2.6}, {-0.9, 0.5, 0.5, 2.6}, {0.3, 0.3, 1.0, 2.4}, {-0.4, 0.55, -1.0, 2.6}, {0.75, 0.12, -0.8, 2.2},
		{-1.0, 0.05, -0.25, 2.2}, {0.6, -0.12, 0.7, 2.0}, {-0.55, -0.1, 0.9, 2.0}};

	private void belly(int x, int z, double off, double turn, byte[] out) {
		double floor = this.floor(x, z);
		for (int y = BELLY_FLOOR - 4; y < BELLY_Y + BELLY_HIGH + 4; y++) {
			double wall = this.wall(y, turn);
			if (wall <= 0.0 || off > wall + 4.0) {
				continue;
			}
			boolean veined = Math.abs(Math.sin(turn * 5.0 + 2.2 * Math.sin(y / 19.0))) < 0.05;
			if (off > wall) {
				put(out, y, veined ? LIT : LIVING);
				continue;
			}
			if (y <= floor) {
				put(out, y, y > floor - 1.0 && off > 34.0 && Math.hypot(x, z - SEAT_Z) > 24.0 && this.soft(35, x / 9.0, z / 9.0) > 0.74 ? POOL : veined && off > 20.0 ? LIT : LIVING);
				continue;
			}
			byte what = AIR;
			double dy = y - STAR_Y, far = Math.sqrt(off * off + dy * dy);
			if (far <= STAR_RADIUS) {
				what = STAR;
			} else {
				for (double[] s : STRANDS) {
					double long_ = Math.sqrt(s[0] * s[0] + s[1] * s[1] + s[2] * s[2]);
					double along = (x * s[0] + dy * s[1] + z * s[2]) / long_;
					if (along <= 0.0) {
						continue;
					}
					double aside = Math.sqrt(Math.max(0.0, far * far - along * along));
					if (aside < s[3] * (0.8 + 0.9 * Math.pow(Math.abs(along - 48.0) / 40.0, 2.0))) {
						what = LIVING;
						break;
					}
				}
			}
			put(out, y, what);
		}
	}

	/** The great Throats, winding down to the belly, and their ledges on round its wall to the floor. */
	private void great(int x, int z, double off, double turn, int top, byte[] out) {
		for (int i = 0; i < GREAT; i++) {
			double from = i * Math.PI * 2.0 / GREAT + this.at(37, 0, 0) * 6.28;
			double round = (turn - from) % (Math.PI * 2.0);
			round = round < 0.0 ? round + Math.PI * 2.0 : round;
			// (a little before its mouth, so it's round there too)
			double t = round > Math.PI * 2.0 - 0.12 ? (round - Math.PI * 2.0) / TURN : round / TURN;
			if (t < 1.12) {
				double in = OPENS + (BELLY_WIDE - 14.0 - OPENS) * t, y0 = BROW + 6.0 + (COMES_OUT + 4.0 - BROW - 6.0) * Math.max(0.0, t);
				double aside = off - in;
				if (Math.abs(aside) < GREAT_WIDE * 1.5 + 2.5) {
					// ribs of bone round it, every so often
					double ring = round * in / 13.0;
					boolean rib = ring - Math.floor(ring) < 0.16;
					double open = GREAT_WIDE * (1.0 + 0.5 * ease((0.16 - t) / 0.16)), wide = rib ? open - 1.2 : open;
					for (int y = (int) (y0 - GREAT_WIDE * 1.5 - 3.0); y <= y0 + GREAT_WIDE * 1.5 + 3.0; y++) {
						double dy = y - y0, d = Math.hypot(aside, dy);
						if (t > 1.0 && off < this.wall(y, turn)) {
							continue;
						}
						if (y > top && t < 0.16) {
							// (its first ribs stand out of the ground over its mouth)
							if (rib && d >= wide && d < open + 1.6) {
								put(out, y, MARROW);
							}
							continue;
						}
						if (d < wide && dy > -4.5) {
							put(out, y, AIR);
						} else if (d < open + 2.2 && get(out, y) != AIR) {
							put(out, y, rib && dy > -4.5 ? MARROW : dy <= -4.5 && dy > -6.0 && Math.abs(aside) < 1.0 ? VEIN : LIVING);
						}
					}
				}
			}
			// the ledge
			for (double more = 0.0; more <= Math.PI * 2.0; more += Math.PI * 2.0) {
				double l = (round + more - TURN) / LEDGE_TURN;
				if (l < -0.03 || l > 1.0) {
					continue;
				}
				double y1 = COMES_OUT - 1.0 + (BELLY_FLOOR + 1.0 - COMES_OUT) * Math.max(0.0, l);
				double wall = this.wall(y1, turn);
				if (off <= wall + 1.0 && off > wall - LEDGE_WIDE) {
					for (int y = (int) Math.round(y1) - 2; y <= (int) Math.round(y1); y++) {
						put(out, y, off < wall - LEDGE_WIDE + 1.3 ? MARROW : LIVING);
					}
					for (int y = (int) Math.round(y1) + 1; y <= (int) Math.round(y1) + 5; y++) {
						put(out, y, AIR);
					}
				}
			}
		}
	}

	// ---------------------------------------------------------------- the bones

	/** A dead thing lying on its back: its middle, the way it lies, half its length, how big it is, and how high the ground is under each of its ribs. */
	final class Beast {
		final double x, z, dx, dz, half, size;
		final int cx, cz;
		private final int[] under;
		final int skullY;

		Beast(int cx, int cz, double x, double z) {
			this.cx = cx;
			this.cz = cz;
			this.x = x;
			this.z = z;
			double turn = ReefShape.this.at(43, cx, cz) * Math.PI * 2.0;
			this.dx = Math.cos(turn);
			this.dz = Math.sin(turn);
			this.size = 0.8 + 0.25 * ReefShape.this.at(44, cx, cz);
			this.half = 82.0 + 46.0 * ReefShape.this.at(45, cx, cz);
			this.under = new int[(int) (this.half * 2.0 / RIB_GAP) + 3];
			for (int i = 0; i < this.under.length; i++) {
				double u = i * RIB_GAP - this.half;
				this.under[i] = ReefShape.this.ground((int) (x + this.dx * u), (int) (z + this.dz * u));
			}
			this.skullY = ReefShape.this.ground((int) (x + this.dx * this.skull()), (int) (z + this.dz * this.skull()));
		}

		double skull() {
			return this.half + 10.0 + SKULL_LONG;
		}

		/** Where what's worth having lies in its skull: a block at the back of it, on the floor. */
		int[] hoard() {
			double u = this.skull() - 15.0;
			return new int[] {(int) Math.round(this.x + this.dx * u), this.skullY + 2, (int) Math.round(this.z + this.dz * u)};
		}

		private double under(double u) {
			double at = Math.clamp((u + this.half) / RIB_GAP, 0.0, this.under.length - 1.001);
			int i = (int) at;
			return this.under[i] + (this.under[i + 1] - this.under[i]) * smooth(at - i);
		}

		void lay(int x, int z, byte[] out) {
			double px = x - this.x, pz = z - this.z, u = px * this.dx + pz * this.dz, v = pz * this.dx - px * this.dz;
			if (Math.abs(v) > RIB_OUT * this.size + 4.0 || u < -this.half - 60.0 || u > this.half + 14.0 + SKULL_LONG * 2.0) {
				return;
			}
			// the spine, and a tail running out thin behind it
			double thick = u < -this.half ? 3.6 * (1.0 + (u + this.half) / 60.0) : 4.0;
			double knuckle = Math.floorMod((int) Math.floor(u), 7) < 4 ? 1.0 : 0.72;
			if (Math.abs(v) < thick && u < this.half + 14.0) {
				double mid = (u < -this.half ? ReefShape.this.ground(x, z) : this.under(u)) + 2.0;
				for (int y = (int) (mid - thick); y <= mid + thick; y++) {
					if (Math.hypot(v, y - mid) < thick * knuckle) {
						put(out, y, SPINE);
					}
				}
			}
			this.ribs(u, v, out);
			this.skull(u - this.skull(), v, out);
		}

		private void ribs(double u, double v, byte[] out) {
			if (Math.abs(u) > this.half) {
				return;
			}
			int i = (int) Math.round((u + this.half) / RIB_GAP);
			if (Math.abs(u + this.half - i * RIB_GAP) > RIB_THICK * 0.5) {
				return;
			}
			double along = (i * RIB_GAP - this.half) / this.half, big = this.size * (1.0 - 0.55 * along * along);
			double wide = RIB_OUT * big, high = RIB_HALF_HIGH * big, foot = this.under[Math.min(i, this.under.length - 1)] - 1.0;
			// (some are broken off)
			double snapped = ReefShape.this.at(46 + (v < 0.0 ? 1 : 0), this.cx * 97 + i, this.cz);
			double curl = snapped < 0.2 ? RIB_CURL * (0.3 + snapped * 1.6) : RIB_CURL;
			for (int y = (int) foot; y <= foot + high * 2.0 + 2.0; y++) {
				double a = v / wide, b = (y - foot - high) / high, d = Math.hypot(a, b);
				// 0 at the spine, PI over the middle of it
				double way = Math.atan2(Math.abs(a), -b), thin = 1.0 - 0.55 * way / RIB_CURL;
				if (way < curl && Math.abs(d - 1.0) * Math.min(wide, high) < 2.3 * thin) {
					put(out, y, BONE);
				}
			}
		}

		private void skull(double u, double v, byte[] out) {
			double flat = u * u / (SKULL_LONG * SKULL_LONG) + v * v / (SKULL_WIDE * SKULL_WIDE);
			if (flat > 1.0) {
				return;
			}
			int floor = this.skullY + 1, mid = this.skullY + 10;
			for (int y = mid - (int) SKULL_HIGH; y <= mid + SKULL_HIGH; y++) {
				double w = (y - mid) / SKULL_HIGH;
				if (flat + w * w > 1.0) {
					continue;
				}
				double in = u * u / Math.pow(SKULL_LONG - 2.6, 2.0) + v * v / Math.pow(SKULL_WIDE - 2.4, 2.0) + (y - mid) * (y - mid) / Math.pow(SKULL_HIGH - 2.4, 2.0);
				int up = y - floor;
				byte what;
				if (up <= 0) {
					what = BONE;
				} else if (Math.sqrt((u - 9.0) * (u - 9.0) + (Math.abs(v) - 12.0) * (Math.abs(v) - 12.0) + (y - mid - 3.0) * (y - mid - 3.0)) < 5.2) {
					// its eyes
					what = AIR;
				} else if (u > 13.0 && up <= 7 && Math.abs(v) < 9.0) {
					// its mouth, with the front teeth still in it
					what = in > 1.0 && Math.floorMod((int) Math.floor(v), 4) == 0 && (up <= 2 || up >= 6) ? BONE : AIR;
				} else if (in > 1.0) {
					what = BONE;
				} else if (Math.abs(u + 4.0) < 0.75) {
					// the wall between its two rooms, and the way through
					what = Math.abs(v) < 1.6 && up <= 3 ? AIR : BONE;
				} else {
					what = u < -17.0 && up <= 1 ? LIT : AIR;
				}
				put(out, y, what);
			}
		}
	}

	/** The skeletons that could reach the chunk at {@code x0}, {@code z0}. */
	List<Beast> beasts(int x0, int z0) {
		List<Beast> near = new ArrayList<>(2);
		int cx = Math.floorDiv(x0 + 8, BEASTS), cz = Math.floorDiv(z0 + 8, BEASTS);
		for (int i = cx - 1; i <= cx + 1; i++) {
			for (int j = cz - 1; j <= cz + 1; j++) {
				if (this.at(40, i, j) > BEAST_SHARE) {
					continue;
				}
				double px = (i + 0.3 + 0.4 * this.at(41, i, j)) * BEASTS, pz = (j + 0.3 + 0.4 * this.at(42, i, j)) * BEASTS;
				if (Math.hypot(px, pz) >= NO_BEASTS && Math.hypot(px - x0 - 8, pz - z0 - 8) < 215.0) {
					near.add(new Beast(i, j, px, pz));
				}
			}
		}
		return near;
	}

	// ---------------------------------------------------------------- a column

	private static void put(byte[] out, int y, byte what) {
		int i = y - BOTTOM;
		if (i > 0 && i < HEIGHT) {
			out[i] = what;
		}
	}

	private static byte get(byte[] out, int y) {
		int i = y - BOTTOM;
		return i >= 0 && i < HEIGHT ? out[i] : AIR;
	}

	/** Everything from the bottom to the top at a place, into {@code out} ({@link #HEIGHT} long, lowest first), with the {@link #beasts} near it. */
	void column(int x, int z, List<Beast> beasts, byte[] out) {
		java.util.Arrays.fill(out, AIR);
		double split = this.split(x, z);
		int top = (int) Math.round(this.high(x, z) - split);
		double off = Math.hypot(x, z), turn = Math.atan2(z, x);
		boolean pool = this.pool(x, z);
		boolean vein = this.line(18, x / 64.0, z / 64.0, 0.022) < 0.55;
		byte skin = this.broad(24, x / 31.0, z / 31.0) > 0.56 ? LIVING : HIDE;
		for (int y = BOTTOM; y <= top; y++) {
			out[y - BOTTOM] = y < BOTTOM + 3 ? BEDROCK : y > top - 5 ? skin : DEEP;
		}
		// what's at the bottom of a split shines, and its sides are living
		if (split > 3.0) {
			for (int y = top - 2; y <= top; y++) {
				put(out, y, LIT);
			}
		} else if (pool) {
			put(out, top, POOL);
			put(out, top - 1, POOL);
		} else if (vein) {
			put(out, top, VEIN);
		}
		if (off < BELLY_WIDE + 12.0) {
			this.belly(x, z, off, turn, out);
		}
		if (off < OPENS + 14.0) {
			this.great(x, z, off, turn, top, out);
		}
		Throat throat = this.throat(x, z);
		if (throat != null) {
			this.throat(throat, x, z, top, out);
		}
		for (Beast beast : beasts) {
			beast.lay(x, z, out);
		}
		int[] hips = this.unburied();
		UnburiedShape giant = UnburiedShape.get();
		if (Math.max(Math.abs(x - hips[0]), Math.abs(z - hips[2])) <= giant.reach()) {
			giant.lay(x - hips[0], z - hips[2], hips[3], hips[1], BOTTOM, out);
		}
	}

	// ---------------------------------------------------------------- the headless giant

	/** Where the Unburied hangs: its hips, and which way round it lies (quarter turns). */
	public int[] unburied() {
		double turn = this.at(70, 0, 0) * Math.PI * 2.0;
		return new int[] {(int) Math.round(Math.cos(turn) * UnburiedShape.FAR), UnburiedShape.HIGH, (int) Math.round(Math.sin(turn) * UnburiedShape.FAR), (int) (this.at(71, 0, 0) * 4.0)};
	}

	/** Where the foot of its {@code i}th sleeper's cocoon goes. */
	public int[] sleeper(int i) {
		return this.off(UnburiedShape.get().seat(i, this.unburied()[3]));
	}

	/** The block its neck ends at, where the thread runs down from. */
	public int[] neck() {
		return this.off(UnburiedShape.get().neck(this.unburied()[3]));
	}

	private int[] off(int[] from) {
		int[] hips = this.unburied();
		return new int[] {from[0] + hips[0], from[1] + hips[1], from[2] + hips[2]};
	}

	// ---------------------------------------------------------------- somewhere to stand

	/** A place to come down near {@code x}, {@code z}, looked for outward: level, open, dry ground clear of any Throat or split. The block to stand in, or null. */
	public int[] landing(int x, int z) {
		for (int ring = 0; ring < 60; ring++) {
			int tries = ring == 0 ? 1 : Math.min(24, 6 + ring * 2);
			for (int i = 0; i < tries; i++) {
				double turn = Math.PI * 2.0 * (i + this.at(60, x + ring, z)) / tries;
				int px = x + (int) Math.round(Math.cos(turn) * ring * 9.0), pz = z + (int) Math.round(Math.sin(turn) * ring * 9.0);
				if (this.open(px, pz)) {
					return new int[] {px, this.ground(px, pz) + 1, pz};
				}
			}
		}
		return null;
	}

	private boolean open(int x, int z) {
		int here = this.ground(x, z);
		for (int[] by : new int[][] {{0, 0}, {4, 0}, {-4, 0}, {0, 4}, {0, -4}}) {
			if (Math.abs(this.ground(x + by[0], z + by[1]) - here) > 2 || this.pool(x + by[0], z + by[1]) || this.split(x + by[0], z + by[1]) > 0.5) {
				return false;
			}
		}
		Throat throat = this.throat(x, z);
		if (Math.hypot(x, z) < OPENS + 40.0 || throat != null && Math.hypot(x - throat.x, z - throat.z) < throat.wide * 1.7 + 14.0) {
			return false;
		}
		byte[] out = new byte[HEIGHT];
		this.column(x, z, this.beasts(x - 8, z - 8), out);
		for (int y = here + 1; y < here + 90; y++) {
			if (get(out, y) != AIR) {
				return false;
			}
		}
		return true;
	}
}
