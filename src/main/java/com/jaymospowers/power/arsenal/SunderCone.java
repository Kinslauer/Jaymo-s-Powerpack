package com.jaymospowers.power.arsenal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The cone Skysunder cuts ({@link HeavensArmoury}): one axis for what is drawn, what is hurt and what ground is torn out,
 * narrow at the blade and {@code width} across at the far end, with a front that runs out over {@link #TRAVEL} ticks.
 * {@link Plan} walks the blocks in it a few at a time, the front first and each slice from the axis outward, so a slow
 * server digs a narrower trench and never a late one.
 *
 * <p>Ported from God Wand 1.11.2 (its {@code EaGeometry} and {@code EaTerrainPlan}), Java source under the MIT License,
 * Copyright (c) 2026 HyIsNoob (God Wand contributors); the notice is in {@code licenses/god-wand/LICENSE}. None of its art,
 * shaders or sounds are used.
 */
public record SunderCone(Vec3 origin, Vec3 direction, double length, double width, long seed) {
	/** Ticks the front takes to reach the far end; what is hurt, dug and drawn all follow it. */
	static final int TRAVEL = 22;
	/** Digging stops this many ticks after the blow is loosed. */
	static final int DIG_TICKS = 70;
	public SunderCone {
		if (!Double.isFinite(origin.lengthSqr()) || !Double.isFinite(direction.lengthSqr())
				|| direction.lengthSqr() < 1e-8 || !(length > 0 && length <= 400)
				|| !(width >= 6 && width <= 160)) {
			throw new IllegalArgumentException("not a cone Skysunder can cut");
		}
		direction = direction.normalize();
	}

	public double radius(double s) {
		return 3 + (width * .5 - 3) * Math.min(1, Math.max(0, s / length));
	}

	public double front(int releaseAge) { return front((float)releaseAge); }

	public double front(float releaseAge) {
		return length * Math.max(0, Math.min(TRAVEL, releaseAge - 3)) / TRAVEL;
	}

	public Vec3 point(double s) { return origin.add(direction.scale(s)); }

	public Vec3 right() {
		Vec3 reference = Math.abs(direction.y) > .999 ? new Vec3(0,0,1) : new Vec3(0,1,0);
		return direction.cross(reference).normalize();
	}

	public Vec3 up() { return right().cross(direction); }

	/**
	 * Clamp points on the infinite axis to the box. The resulting polyline contains the
	 * nearest box point at every attainable axial distance (orthogonal projection with
	 * one linear constraint). Its six breakpoints are the crossings of the box planes.
	 * This also catches broad faces spanning the cone with every corner outside it.
	 */
	boolean intersects(AABB box, double reach) {
		double[] cuts = new double[6];
		int n = addCuts(cuts, 0, box.minX, box.maxX, origin.x, direction.x);
		n = addCuts(cuts, n, box.minY, box.maxY, origin.y, direction.y);
		n = addCuts(cuts, n, box.minZ, box.maxZ, origin.z, direction.z);
		Arrays.sort(cuts, 0, n);
		Vec3 a = nearest(box, cuts[0]);
		for (int i = 1; i < n; i++) {
			Vec3 b = nearest(box, cuts[i]);
			if (crosses(a, b, Math.min(length, reach))) return true;
			a = b;
		}
		return false;
	}

	private static int addCuts(double[] cuts, int i, double min, double max, double origin, double d) {
		if (Math.abs(d) > 1e-12) {
			cuts[i++] = (min - origin) / d;
			cuts[i++] = (max - origin) / d;
		}
		return i;
	}

	private Vec3 nearest(AABB box, double t) {
		return new Vec3(Math.max(box.minX - origin.x, Math.min(box.maxX - origin.x, direction.x * t)),
				Math.max(box.minY - origin.y, Math.min(box.maxY - origin.y, direction.y * t)),
				Math.max(box.minZ - origin.z, Math.min(box.maxZ - origin.z, direction.z * t)));
	}

	// Clip the segment to both end planes, then minimize squared radial clearance.
	private boolean crosses(Vec3 a, Vec3 b, double reach) {
		double s = a.dot(direction), end = b.dot(direction);
		if (end < -1e-9 || s > reach + 1e-9) return false;
		Vec3 delta = b.subtract(a);
		double ds = end - s;
		double low = ds > 0 ? Math.max(0, -s / ds) : 0;
		double high = ds > 0 ? Math.min(1, (reach - s) / ds) : 1;
		if (low > high + 1e-9) return false;
		double slope = (width * .5 - 3) / length;
		double r = 3 + slope * s, dr = slope * ds;
		double c = a.lengthSqr() - s*s - r*r;
		double linear = a.dot(delta) - s*ds - r*dr;
		double quadratic = delta.lengthSqr() - ds*ds - dr*dr;
		if (c + low * (2*linear + low * quadratic) <= 1e-8 ||
				c + high * (2*linear + high * quadratic) <= 1e-8) return true;
		if (quadratic <= 0) return false;
		double t = -linear / quadratic;
		return t > low && t < high && c + linear*t <= 1e-8;
	}

	static final class Plan {
		@FunctionalInterface interface Visitor {
			boolean carve(int x, int y, int z);
		}

		private final SunderCone geo;
		private final List<Slice> slices = new ArrayList<>(SunderCone.TRAVEL);
		private int opened;
		private boolean stopped;
		private long probes, written;

		Plan(SunderCone geo) { this.geo = geo; }

		private double radius(double s) { return geo.radius(s); }
		long probes() { return probes; }
		long written() { return written; }
		int pending() { return slices.size(); }

		void tick(int age, boolean enabled, int checks, int writes, long deadline, Visitor visitor) {
			if (stopped) return;
			if (!enabled || age >= DIG_TICKS) {
				stopped = true;
				slices.clear();
				return;
			}
			while (opened < Math.min(age - 3, SunderCone.TRAVEL)) slices.add(new Slice(geo, ++opened));
			while (!slices.isEmpty() && checks > 0 && writes > 0 && System.nanoTime() < deadline) {
				// The least excavated slice goes first, the newest of equals: the front always breaks ground.
				var slice = slices.get(slices.size()-1);
				for (int i = slices.size()-2; i >= 0; i--) if (slices.get(i).progress() < slice.progress()) slice = slices.get(i);
				int count = Math.min(checks, 256);
				while (count-- > 0 && writes > 0 && !slice.finished) {
					// Yield before advancing k. Never skip the rest of a column because
					// its first protection callback exhausted the tick budget.
					if (System.nanoTime() >= deadline) break;
					checks--;
					probes++;
					if (slice.advance(visitor)) {
						writes--;
						written++;
					}
				}
				if (slice.finished) slices.remove(slice);
			}
		}

		/**
		 * Project a slice onto the two coordinates perpendicular to the dominant grid axis.
		 * Expand in shells of equal distance to the beam. On each grid line the axial interval determines a short
		 * range of integer cells, even at a steep angle. Only the first slice owns s=0.
		 */
		private final class Slice {
			final SunderCone geo;
			final int major, centreI, centreJ, extent;
			final double low, high, oi, oj, ok, di, dj, dk;
			// Squared distance to the beam of the column (u,v): a*u*u + 2*b*u*v + c*v*v.
			final double a, b, c, weight;
			int u, v, k, lastK = -1;
			int shell, outer, inner;
			boolean finished;

			Slice(SunderCone geo, int index) {
				this.geo = geo;
				Vec3 d = geo.direction();
				major = Math.abs(d.x) >= Math.max(Math.abs(d.y),Math.abs(d.z)) ? 0
						: Math.abs(d.y) >= Math.abs(d.z) ? 1 : 2;
				var o = geo.origin();
				oi = coord(o, major+1);
				oj = coord(o, major+2);
				ok = coord(o, major);
				di = coord(d, major+1);
				dj = coord(d, major+2);
				dk = coord(d, major);
				low = geo.front(index+2);
				high = geo.front(index+3);
				double mid = (low + high) * .5;
				centreI = (int)Math.floor(oi + mid * di);
				centreJ = (int)Math.floor(oj + mid * dj);
				double cross = di*di + dj*dj;
				extent = (int)Math.ceil(radius(high) + (high-low)*.5*Math.sqrt(cross)/Math.abs(dk) + 1.8);
				a = 1 + di*di/(dk*dk);
				b = di*dj/(dk*dk);
				c = 1 + dj*dj/(dk*dk);
				// The part beside the caster is small and seen up close. Finish it ahead of the far end.
				weight = Math.min(1,.45 + 1.1*mid/geo.length());
				column();
			}

			static double coord(Vec3 a, int axis) { return axis%3 == 0 ? a.x : axis%3 == 1 ? a.y : a.z; }

			void column() {
				double partial = (centreI + u + .5 - oi)*di + (centreJ + v + .5 - oj)*dj;
				double a = ok - .5 + (low - partial)/dk;
				double b = ok - .5 + (high - partial)/dk;
				k = (int)Math.ceil(Math.min(a,b)-1e-8);
				lastK = (int)Math.floor(Math.max(a,b)+1e-8);
			}

			double progress() { return weight * shell / extent; }

			/** Last column of row v within r of the beam. {@code side} is -1 or 1. */
			private int edge(double r, int side) {
				double root = b*b*v*v - a*(c*v*v - r*r);
				// An empty row spans nothing on either side.
				if (root < 0) return side > 0 ? Integer.MIN_VALUE/2 : Integer.MAX_VALUE/2;
				double u = (-b*v + side*Math.sqrt(root))/a;
				return (int)(side > 0 ? Math.floor(u) : Math.ceil(u));
			}

			// Each shell owns exactly the columns the previous one left out.
			private boolean nextColumn() {
				u++;
				while (true) {
					if (u == inner) u = edge(shell-1,1) + 1;
					if (u <= outer) return true;
					if (++v > shell) {
						if (++shell > extent) {
							finished = true;
							return false;
						}
						v = -shell;
					}
					outer = edge(shell,1);
					inner = edge(shell-1,-1);
					u = edge(shell,-1);
				}
			}

			boolean advance(Visitor visitor) {
				if (k > lastK) {
					if (!nextColumn()) return false;
					column();
					if (k > lastK) return false;
				}
				int i = centreI + u, j = centreJ + v, h = k++;
				double a = i+.5-oi, b = j+.5-oj, c = h+.5-ok;
				double s = a*di + b*dj + c*dk;
				if (s > high || (low == 0 ? s < 0 : s <= low)) return false;
				double radius = radius(s);
				double distSq = a*a + b*b + c*c - s*s;
				if (distSq > radius*radius) return false;
				int x = major == 0 ? h : major == 1 ? j : i;
				int y = major == 0 ? i : major == 1 ? h : j;
				int z = major == 0 ? j : major == 1 ? i : h;
				if (distSq > .86*.86*radius*radius) {
					// Chip away the rim in coherent patches without expanding the hit volume.
					long hash = geo.seed() ^ (x >> 2)*73428767L ^ (y >> 2)*912931L ^ (z >> 2)*19349663L;
					hash = (hash ^ (hash >>> 33)) * 0xff51afd7ed558ccdL;
					radius *= .86 + .14 * (hash >>> 56) / 255d;
					if (distSq > radius*radius) return false;
				}
				return visitor.carve(x,y,z);
			}
		}
	}
}
