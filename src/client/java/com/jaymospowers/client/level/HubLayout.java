package com.jaymospowers.client.level;

/**
 * Where everything sits on a small hub map ({@link PowerPage}): the root in the middle, a hub for each key round it, and
 * each hub's moves fanned out on its far side. Plain numbers only (no game classes), worked out once for a size and a set
 * of counts. Hubs start on an oval; hubs and moves then push each other apart until nothing overlaps, inside the edges.
 */
public final class HubLayout {
	/** Half the width and height each thing keeps clear: a move's tile, a hub's tile with its name under it, the root. */
	public static final int MOVE = 9, HUB = 11, ROOT = 14;
	/** A hub's name: half the width it may take, and how far it hangs under the tile. */
	public static final int NAME = 27, NAME_H = 10;
	/** The least map this lays out well; a smaller canvas is dragged about instead. */
	public static final int LEAST_W = 300, LEAST_H = 168;
	private static final int GAP = 3, ROUNDS = 500;
	/** How far a move likes to sit from its hub. */
	private static final double REACH = 30.0;

	/** The hubs' middles, and each hub's moves' middles, from the map's top left. */
	public final int[][] hubs;
	public final int[][][] moves;
	public final int rootX, rootY, width, height;

	public HubLayout(int width, int height, int[] counts) {
		this.width = width = Math.max(LEAST_W, width);
		this.height = height = Math.max(LEAST_H, height);
		this.rootX = width / 2;
		this.rootY = height / 2;
		int hubCount = counts.length, all = hubCount;
		for (int c : counts) {
			all += c;
		}
		// [x, y, half width, up, down, home x, home y, how hard it holds its place]
		double[][] at = new double[all][];
		int[] of = new int[all];
		// a hub with more moves gets more of the oval
		double sum = 0.0;
		double[] share = new double[hubCount];
		for (int i = 0; i < hubCount; i++) {
			sum += share[i] = 1.6 + Math.min(6, counts[i]);
		}
		double angle = -Math.PI * 0.75 - (hubCount > 0 ? share[0] / sum * Math.PI : 0.0);
		int n = hubCount;
		for (int i = 0; i < hubCount; i++) {
			angle += share[i] / sum * Math.PI;
			double cos = Math.cos(angle), sin = Math.sin(angle);
			double hx = this.rootX + cos * width * 0.29, hy = this.rootY + sin * height * 0.27;
			at[i] = new double[] {hx, hy, NAME, HUB, HUB + NAME_H, hx, hy, 0.10};
			of[i] = -1;
			double fan = Math.min(Math.PI * 1.1, 0.62 * (counts[i] - 1));
			for (int k = 0; k < counts[i]; k++, n++) {
				double a = angle + (counts[i] == 1 ? 0.0 : -fan / 2 + fan * k / (counts[i] - 1));
				double mx = hx + Math.cos(a) * REACH * 1.35, my = hy + Math.sin(a) * REACH;
				at[n] = new double[] {mx, my, MOVE, MOVE, MOVE, mx, my, 0.03};
				of[n] = i;
			}
			angle += share[i] / sum * Math.PI;
		}
		for (int round = 0; round < ROUNDS; round++) {
			// the pull home fades, so the last rounds only part what still overlaps
			double pull = Math.max(0.0, 1.0 - round / (ROUNDS * 0.6));
			for (double[] p : at) {
				p[0] += (p[5] - p[0]) * p[7] * pull;
				p[1] += (p[6] - p[1]) * p[7] * pull;
			}
			double[] root = {this.rootX, this.rootY, ROOT, ROOT, ROOT};
			for (int i = 0; i < all; i++) {
				part(at[i], root, 1.0);
				for (int j = i + 1; j < all; j++) {
					part(at[i], at[j], i < hubCount && j >= hubCount ? 0.25 : 0.5);
				}
			}
			for (double[] p : at) {
				p[0] = Math.max(p[2] + 2, Math.min(width - p[2] - 2, p[0]));
				p[1] = Math.max(p[3] + 2, Math.min(height - p[4] - 2, p[1]));
			}
		}
		this.hubs = new int[hubCount][];
		this.moves = new int[hubCount][][];
		n = hubCount;
		for (int i = 0; i < hubCount; i++) {
			this.hubs[i] = new int[] {(int)Math.round(at[i][0]), (int)Math.round(at[i][1])};
			this.moves[i] = new int[counts[i]][];
			for (int k = 0; k < counts[i]; k++, n++) {
				this.moves[i][k] = new int[] {(int)Math.round(at[n][0]), (int)Math.round(at[n][1])};
			}
		}
	}

	/** Moves {@code a} and {@code b} off each other the short way; {@code share} of it is {@code a}'s to move (1: all). */
	private static void part(double[] a, double[] b, double share) {
		double left = a[0] + a[2] + GAP - (b[0] - b[2]), right = b[0] + b[2] + GAP - (a[0] - a[2]);
		double up = a[1] + a[4] + GAP - (b[1] - b[3]), down = b[1] + b[4] + GAP - (a[1] - a[3]);
		if (left <= 0 || right <= 0 || up <= 0 || down <= 0) {
			return;
		}
		double x = Math.min(left, right), y = Math.min(up, down);
		if (x < y) {
			double by = left < right ? -x : x;
			a[0] += by * share;
			b[0] -= by * (1.0 - share);
		} else {
			double by = up < down ? -y : y;
			a[1] += by * share;
			b[1] -= by * (1.0 - share);
		}
	}
}
