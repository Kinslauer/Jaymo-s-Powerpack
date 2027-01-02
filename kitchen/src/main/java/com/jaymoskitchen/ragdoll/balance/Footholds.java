package com.jaymoskitchen.ragdoll.balance;

/** Finds where a foot can stand, and the walls round a body, from the solid boxes fetched once a tick. */
final class Footholds {
	static final double NONE = Double.NEGATIVE_INFINITY;

	private final Ground.Solids solids = new Ground.Solids();
	/** The same with every stack of blocks as one box: that's all {@link #top} has to know of them. */
	private final Ground.Solids tops = new Ground.Solids();
	private double highest = NONE;
	/** Whose boxes these are, and which reading of them. */
	private Ground from;
	private long reading;
	/** Half the side of a sole, blocks. */
	private final double half;
	private final double size;
	/** The spot {@link #search} settled on. */
	double x, y, z;
	/** How many of the five places under the last sole tested bore it (see {@link #stand}). */
	private int bearing;

	Footholds(Build build) {
		half = 2.0 * build.pixel();
		size = build.size();
	}

	/** For a foot {@code half} half across, on a body that steps as far as a person {@code size} times a player's does. */
	Footholds(double half, double size) {
		this.half = half;
		this.size = size;
	}

	void fetch(Ground ground, double cx, double cy, double cz) {
		double r = 1.9 * size, down = 2.4 * size, up = 2.2 * size;
		if (ground == from && ground.keeps(reading, cx - r, cy - down, cz - r, cx + r, cy + up, cz + r)) {
			return;
		}
		solids.clear();
		ground.solids(cx - r, cy - down, cz - r, cx + r, cy + up, cz + r, solids);
		from = ground;
		reading = ground.reading();
		stacks();
	}

	/**
	 * Joins each box to the one of the same width right on top of it. What {@link #top} finds stays the same: the topmost
	 * of a stack is the one stood on, and a stack that goes up past there fills the space whichever of its boxes does.
	 */
	private void stacks() {
		tops.clear();
		highest = NONE;
		double[] d = solids.at;
		for (int i = 0, o = 0; i < solids.count; i++, o += 6) {
			double[] t = tops.at;
			int last = (tops.count - 1) * 6;
			if (last >= 0 && t[last] == d[o] && t[last + 2] == d[o + 2] && t[last + 3] == d[o + 3] && t[last + 5] == d[o + 5] && t[last + 4] == d[o + 1]) {
				t[last + 4] = d[o + 4];
			} else {
				tops.add(d[o], d[o + 1], d[o + 2], d[o + 3], d[o + 4], d[o + 5]);
			}
			highest = Math.max(highest, d[o + 4]);
		}
		// (and then level ground, as even as it's wide: side by side along z, and those rows along x)
		rows(2);
		rows(0);
	}

	/** Joins boxes of one height, as wide as each other, that lie against each other along {@code way} (0 is x, 2 is z). */
	private void rows(int way) {
		double[] t = tops.at;
		int across = 2 - way, kept = 0;
		next:
		for (int i = 0; i < tops.count; i++) {
			int o = i * 6;
			for (int k = kept - 1; k >= 0; k--) {
				int e = k * 6;
				if (t[e + way + 3] == t[o + way] && t[e + across] == t[o + across] && t[e + across + 3] == t[o + across + 3] && t[e + 1] == t[o + 1] && t[e + 4] == t[o + 4]) {
					t[e + way + 3] = t[o + way + 3];
					continue next;
				}
			}
			if (kept < i) {
				System.arraycopy(t, o, t, kept * 6, 6);
			}
			kept++;
		}
		tops.count = kept;
	}

	/** The top of the highest box there is: below it there may be a wall, above it none. */
	double highest() {
		return highest;
	}

	/** The highest top at or below {@code most} under a point; NaN if something solid fills the space just above {@code most}. */
	private double top(double px, double pz, double most) {
		double best = NONE;
		double[] d = tops.at;
		for (int i = 0, o = 0; i < tops.count; i++, o += 6) {
			if (px <= d[o] || px >= d[o + 3] || pz <= d[o + 2] || pz >= d[o + 5]) {
				continue;
			}
			double t = d[o + 4];
			if (t <= most) {
				if (t > best) {
					best = t;
				}
			} else if (d[o + 1] < most + 0.6 * size) {
				return Double.NaN;
			}
		}
		return best;
	}

	/**
	 * The height a sole centred here rests at, its top no higher than {@code most}: the highest thing under its middle or
	 * corners. {@link #NONE} if there is a wall in the way or its middle would hang over an edge.
	 */
	double stand(double px, double pz, double most) {
		double e = half * 1.15;
		double c = top(px, pz, most), a = top(px - e, pz - e, most), b = top(px + e, pz - e, most), f = top(px - e, pz + e, most),
			g = top(px + e, pz + e, most);
		// (a NaN from any of them makes the sum one)
		if (Double.isNaN(c + a + b + f + g) && (Double.isNaN(c) || Double.isNaN(a) || Double.isNaN(b) || Double.isNaN(f) || Double.isNaN(g))) {
			return NONE;
		}
		double h = Math.max(c, Math.max(Math.max(a, b), Math.max(f, g)));
		if (h == NONE || c < h - 0.03) {
			return NONE;
		}
		bearing = 1 + (a > h - 0.03 ? 1 : 0) + (b > h - 0.03 ? 1 : 0) + (f > h - 0.03 ? 1 : 0) + (g > h - 0.03 ? 1 : 0);
		return bearing >= 3 ? h : NONE;
	}

	/** Whether a whole sole rests at {@code h} here, with nothing higher so near that the leg over it would be in it. */
	boolean roomy(double px, double pz, double h) {
		double s = stand(px, pz, h + 0.05);
		return s != NONE && Math.abs(s - h) < 0.03 && !tight(px, pz, h);
	}

	/** Whether something that stands higher than {@code h} is within a shin's tip of a sole here. */
	boolean tight(double px, double pz, double h) {
		double e = half * 1.75;
		for (int i = 0; i < 8; i++) {
			double t = top(px + AROUND[i] * e, pz + AROUND[(i + 2) % 8] * e, h + 0.62 * size);
			if (t > h + 0.03 || Double.isNaN(t)) {
				return true;
			}
		}
		return false;
	}

	private static final double[] AROUND = {1.0, 1.0, 0.0, -1.0, -1.0, -1.0, 0.0, 1.0};

	/** The highest thing under any part of a sole, edges and all: what a swinging foot has to clear. */
	double clear(double px, double pz, double most) {
		double e = half * 1.3, h = NONE;
		for (int i = 0; i < 5; i++) {
			double t = top(px + (i == 4 ? 0 : (i & 1) == 0 ? -e : e), pz + (i == 4 ? 0 : (i & 2) == 0 ? -e : e), most);
			if (t > h) {
				h = t;
			}
		}
		return h;
	}

	/** The plain ground under a point, no higher than {@code most}. */
	double under(double px, double pz, double most) {
		double t = top(px, pz, most);
		return Double.isNaN(t) ? NONE : t;
	}

	/** The ring of spots tried round the one wanted, as shares of a stride: along the way being stepped, then across it. */
	private static final double[] ALONG = {0.0, 0.18, -0.18, -0.36, 0.0, 0.0, -0.18, -0.18, 0.36, -0.55, -0.36, -0.36, -0.75, 0.0, 0.0, -0.95, 0.0, 0.0, 0.36, 0.36, -0.5, -0.5};
	private static final double[] ACROSS = {0.0, 0.0, 0.0, 0.0, 0.2, -0.2, 0.2, -0.2, 0.0, 0.0, 0.3, -0.3, 0.0, 0.4, -0.4, 0.0, 0.65, -0.65, 0.35, -0.35, 0.55, -0.55};

	/**
	 * Looks for the best spot near ({@code wx}, {@code wz}) for a foot: near it, level with {@code from}, with the whole
	 * sole borne, and within {@code reach} of the hip it hangs from. {@code nx}, {@code nz} is the way being stepped, and
	 * {@code sideX}, {@code sideZ} the way this foot's own side is: it isn't set down across the other.
	 */
	boolean search(double wx, double wz, double nx, double nz, double from, double up, double hipX, double hipZ, double reach,
		double otherX, double otherZ, double sideX, double sideZ) {
		double best = Double.MAX_VALUE, stride = 0.5 * size;
		for (int i = 0; i < ALONG.length; i++) {
			double a = ALONG[i] * stride, c = ACROSS[i] * stride;
			double px = wx + nx * a - nz * c, pz = wz + nz * a + nx * c;
			double h = stand(px, pz, from + up);
			if (h == NONE || h < from - 0.62 * size) {
				continue;
			}
			double off = Math.sqrt(a * a + c * c) / size;
			double away = Math.sqrt((px - hipX) * (px - hipX) + (pz - hipZ) * (pz - hipZ));
			double near = Math.sqrt((px - otherX) * (px - otherX) + (pz - otherZ) * (pz - otherZ));
			double cost = off + (h < from ? 1.2 : 0.9) * Math.abs(h - from) / size + 0.03 * (5 - bearing) + (tight(px, pz, h) ? 0.3 : 0.0) + Math.max(0.0, away - reach) * 4.0
				+ Math.max(0.0, 2.0 * half - near) * 6.0
				+ Math.max(0.0, 1.9 * half - (px - otherX) * sideX - (pz - otherZ) * sideZ) * 12.0;
			if (cost < best) {
				best = cost;
				x = px;
				y = h;
				z = pz;
			}
			if (i == 0 && cost < 0.02) {
				break;
			}
		}
		return best < Double.MAX_VALUE;
	}

	/**
	 * How far it is to a wall from a point along a level way, up to {@code most}: a box that stands from below
	 * {@code low} to above {@code high}. {@code most} if there is none.
	 */
	double wall(double px, double pz, double nx, double nz, double low, double high, double most) {
		double best = most;
		if (highest < high) {
			return best;
		}
		double[] d = solids.at;
		for (int i = 0, o = 0; i < solids.count; i++, o += 6) {
			if (d[o + 1] > low || d[o + 4] < high) {
				continue;
			}
			double in = 0.0, out = best;
			if (Math.abs(nx) < 1.0E-9) {
				if (px <= d[o] || px >= d[o + 3]) {
					continue;
				}
			} else {
				double a = (d[o] - px) / nx, b = (d[o + 3] - px) / nx;
				in = Math.max(in, Math.min(a, b));
				out = Math.min(out, Math.max(a, b));
			}
			if (Math.abs(nz) < 1.0E-9) {
				if (pz <= d[o + 2] || pz >= d[o + 5]) {
					continue;
				}
			} else {
				double a = (d[o + 2] - pz) / nz, b = (d[o + 5] - pz) / nz;
				in = Math.max(in, Math.min(a, b));
				out = Math.min(out, Math.max(a, b));
			}
			if (in < out) {
				best = in;
			}
		}
		return best;
	}

	int count() {
		return solids.count;
	}

	double get(int i, int k) {
		return solids.at[i * 6 + k];
	}
}
