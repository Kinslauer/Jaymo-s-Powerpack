package com.jaymospowers.test.flesh;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Test-only: loose quads turned into boxes. A flat picture given thickness (a vanilla sword) becomes one box for each row of
 * its pixels; anything else one box for each piece whose quads share corners, turned as the piece's first quad is.
 */
final class Quads {
	/** A box: its bounds along its own axes, and those axes in the quads' space. */
	record Piece(float[] bounds, Matrix4f axes) {
	}

	private Quads() {
	}

	static List<Piece> pieces(final List<float[]> quads) {
		if (quads.isEmpty()) {
			return List.of();
		}
		final List<Piece> rows = rows(quads);
		if (rows != null) {
			return rows;
		}
		final int[] root = new int[quads.size()];
		final Map<String, Integer> owner = new HashMap<>();
		for (int i = 0; i < root.length; i++) {
			root[i] = i;
			for (int c = 0; c < 4; c++) {
				final float[] q = quads.get(i);
				final Integer other = owner.putIfAbsent(Math.round(q[c * 3] * 5000) + "," + Math.round(q[c * 3 + 1] * 5000) + "," + Math.round(q[c * 3 + 2] * 5000), i);
				if (other != null) {
					root[find(root, i)] = find(root, other);
				}
			}
		}
		final Map<Integer, List<float[]>> groups = new LinkedHashMap<>();
		for (int i = 0; i < root.length; i++) {
			groups.computeIfAbsent(find(root, i), k -> new ArrayList<>()).add(quads.get(i));
		}
		final List<Piece> out = new ArrayList<>();
		for (List<float[]> group : groups.values()) {
			out.add(turned(group));
		}
		return out;
	}

	/** All of them as one box. */
	static Piece whole(final List<float[]> quads) {
		return turned(quads);
	}

	private static int find(final int[] root, final int i) {
		int at = i;
		while (root[at] != at) {
			root[at] = root[root[at]];
			at = root[at];
		}
		return at;
	}

	private static Piece turned(final List<float[]> group) {
		Matrix4f axes = axes(group.getFirst());
		float[] box = null;
		if (axes != null) {
			box = bounds(group, axes);
		} else {
			// (triangles, drawn as quads with two corners in one place: of all their planes the one the whole is thinnest in)
			float least = Float.MAX_VALUE;
			for (int i = 1; i < Math.min(group.size(), 64); i++) {
				final Matrix4f one = axes(group.get(i));
				if (one != null) {
					final float[] is = bounds(group, one);
					if (is[5] - is[2] < least - 1.0E-4F) {
						least = is[5] - is[2];
						axes = one;
						box = is;
					}
				}
			}
			if (axes == null) {
				axes = new Matrix4f();
				box = bounds(group, axes);
			}
		}
		// its origin in its middle: far off, every turn of it would count as a long way moved
		final float[] mid = {(box[0] + box[3]) * 0.5F, (box[1] + box[4]) * 0.5F, (box[2] + box[5]) * 0.5F};
		for (int i = 0; i < 6; i++) {
			box[i] -= mid[i % 3];
		}
		return new Piece(box, axes.translate(mid[0], mid[1], mid[2]));
	}

	/** Axes along a quad: its first edge, its plane and straight out of it; null if it has no plane. */
	private static Matrix4f axes(final float[] q) {
		for (int i = 0; i < 4; i++) {
			final Vector3f a = edge(q, i, i + 1), b = edge(q, i, i + 3);
			if (a.length() < 1.0E-5F || b.length() < 1.0E-5F) {
				continue;
			}
			a.normalize();
			b.sub(new Vector3f(a).mul(a.dot(b)));
			if (b.length() > 1.0E-5F) {
				b.normalize();
				final Vector3f c = new Vector3f(a).cross(b);
				return new Matrix4f().set(a.x, a.y, a.z, 0, b.x, b.y, b.z, 0, c.x, c.y, c.z, 0, 0, 0, 0, 1);
			}
		}
		return null;
	}

	private static Vector3f edge(final float[] q, final int from, final int to) {
		final int i = from % 4 * 3, j = to % 4 * 3;
		return new Vector3f(q[j] - q[i], q[j + 1] - q[i + 1], q[j + 2] - q[i + 2]);
	}

	private static float[] bounds(final List<float[]> group, final Matrix4f axes) {
		final Matrix4f back = new Matrix4f(axes).transpose();
		final float[] box = {1e9F, 1e9F, 1e9F, -1e9F, -1e9F, -1e9F};
		final Vector3f at = new Vector3f();
		for (float[] each : group) {
			for (int c = 0; c < 4; c++) {
				back.transformPosition(each[c * 3], each[c * 3 + 1], each[c * 3 + 2], at);
				Recorder.grow(box, at.x, at.y, at.z);
			}
		}
		return box;
	}

	/** One box for each row of a flat picture's pixels, or null if this isn't one. */
	private static List<Piece> rows(final List<float[]> quads) {
		if (quads.size() < 12) {
			return null;
		}
		final float[] all = {1e9F, 1e9F, 1e9F, -1e9F, -1e9F, -1e9F};
		for (float[] q : quads) {
			for (int c = 0; c < 4; c++) {
				Recorder.grow(all, q[c * 3], q[c * 3 + 1], q[c * 3 + 2]);
			}
		}
		int thin = 0;
		for (int i = 1; i < 3; i++) {
			if (all[i + 3] - all[i] < all[thin + 3] - all[thin]) {
				thin = i;
			}
		}
		final int u = (thin + 1) % 3, v = (thin + 2) % 3;
		if (all[thin + 3] - all[thin] > 0.07F || all[u + 3] - all[u] < 0.2F || all[v + 3] - all[v] < 0.2F) {
			return null;
		}
		// the edges standing across u: each covers a stretch of v
		final List<float[]> edges = new ArrayList<>();
		final TreeSet<Integer> cuts = new TreeSet<>();
		for (float[] q : quads) {
			float u0 = 1e9F, u1 = -1e9F, v0 = 1e9F, v1 = -1e9F;
			for (int c = 0; c < 4; c++) {
				u0 = Math.min(u0, q[c * 3 + u]);
				u1 = Math.max(u1, q[c * 3 + u]);
				v0 = Math.min(v0, q[c * 3 + v]);
				v1 = Math.max(v1, q[c * 3 + v]);
			}
			if (u1 - u0 < 1.0E-4F && v1 - v0 > 1.0E-4F) {
				edges.add(new float[] {u0, v0, v1});
				cuts.add(Math.round(v0 * 10000));
				cuts.add(Math.round(v1 * 10000));
			}
		}
		if (edges.size() < 4) {
			return null;
		}
		final List<Piece> out = new ArrayList<>();
		Integer from = null;
		for (Integer to : cuts) {
			if (from != null) {
				final float mid = (from + to) / 20000.0F;
				float lo = 1e9F, hi = -1e9F;
				for (float[] edge : edges) {
					if (edge[1] < mid && edge[2] > mid) {
						lo = Math.min(lo, edge[0]);
						hi = Math.max(hi, edge[0]);
					}
				}
				if (hi > lo) {
					final float[] b = new float[6];
					b[thin] = all[thin];
					b[thin + 3] = all[thin + 3];
					b[u] = lo;
					b[u + 3] = hi;
					b[v] = from / 10000.0F;
					b[v + 3] = to / 10000.0F;
					out.add(new Piece(b, new Matrix4f()));
				}
			}
			from = to;
		}
		return out;
	}
}
