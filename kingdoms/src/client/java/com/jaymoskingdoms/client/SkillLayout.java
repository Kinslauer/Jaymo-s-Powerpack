package com.jaymoskingdoms.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The skill web laid out as a star map (Andy's skill tree hub picks, 2026-12-21): each page is a big hub ringed round its
 * pillar, and its skills branch off it outward as short straight links. A skill sits one step out from the deepest skill it
 * needs on its page; skills that need nothing hang off the hub in small groups (each group off a joint of its own); a set of
 * pick-one pairs (the weapon skills' upgrades) hangs off a spine as little forks.
 *
 * <p>Plain numbers in, plain points out, with no game classes, so the layout can be worked out (and checked) apart from the
 * screen. Points are in web units: the middle of the web is (0, 0), y down.
 */
final class SkillLayout {
	/** One level further out from the hub (web units), the least room between two skills side by side, and between hubs' stars. */
	static final double STEP = 58.0, SLOT = 50.0, CLEAR = 46.0;
	/** How wide round its hub a page's skills spread (radians), facing away from the middle. */
	static final double FAN = Math.toRadians(200.0);
	/** Where the first hubs are tried (web units out from the middle), and how far out a hub moves when its stars hit another's. */
	/** How many levels apart the forks' spine points sit. */
	static final double FORK_STEP = 1.5;
	static final double HUB_R = 430.0, PUSH = 30.0, HUB_CLEAR = 140.0;
	/** The least room between two pages' skills, wider than between a page's own so each page's star reads apart from the next. */
	static final double PAGE_CLEAR = 95.0;

	/** A point on the web. */
	record Point(double x, double y) {
		double dist2(Point o) {
			double dx = x - o.x, dy = y - o.y;
			return dx * dx + dy * dy;
		}
	}

	/** A skill on a page: its id, the ids of the skills it needs on the same page, its column (for grouping). */
	record Node(String id, List<String> parents, int column) {
	}

	/** A page: its key, its pillar's index, its skills, its groups of skills that need nothing, its pick-one pairs. */
	record Page(String key, int pillar, List<Node> nodes, List<List<String>> groups, List<String[]> forks) {
	}

	/** A link that isn't a skill's own need: hub to joint, joint to skill, spine to fork. It lights for any of {@code covers}. */
	record Line(Point a, Point b, List<String> covers) {
	}

	/** What the layout comes to. */
	static final class Result {
		final Map<String, Point> spots = new HashMap<>();
		final Map<String, Point> hubs = new LinkedHashMap<>();
		/** Small unnamed dots on the paths: group joints, the spine and the forks' stems. */
		final List<Point> joints = new ArrayList<>();
		/** Each joint's page key, in the same order. */
		final List<String> jointPages = new ArrayList<>();
		final List<Line> lines = new ArrayList<>();
		/** Each pillar's crest. */
		final Point[] crests;
		/** The furthest any skill sits from the middle. */
		double reach;

		Result(int pillars) {
			this.crests = new Point[pillars];
		}
	}

	/** A page's own layout, round its hub at (0, 0) facing +x: polar (level, angle) per skill, joint and line. */
	private static final class Local {
		final Map<String, double[]> at = new LinkedHashMap<>();
		final List<double[]> joints = new ArrayList<>();
		/** Lines as {from index, to index}, an index into a shared list of points: -1 is the hub. */
		final List<Object[]> lines = new ArrayList<>();
		double leaves;
		int levels;
	}

	private SkillLayout() {
	}

	/**
	 * Lays the pages out: pillar {@code i}'s wedge runs from {@code from[i]} to {@code to[i]} degrees (clockwise from the
	 * right, y down), its crest {@code crestR} out.
	 */
	static Result lay(List<Page> pages, double[] from, double[] to, double crestR) {
		Result out = new Result(from.length);
		for (int i = 0; i < from.length; i++) {
			double mid = Math.toRadians((from[i] + to[i]) / 2.0);
			out.crests[i] = new Point(crestR * Math.cos(mid), crestR * Math.sin(mid));
		}
		// each page's own star, then its hub's place: round its pillar's wedge, each page a share by how wide its star is
		List<Local> locals = new ArrayList<>();
		for (Page page : pages) {
			locals.add(local(page));
		}
		double[] angle = new double[pages.size()], radius = new double[pages.size()];
		for (int p = 0; p < from.length; p++) {
			double total = 0.0;
			for (int i = 0; i < pages.size(); i++) {
				if (pages.get(i).pillar == p) {
					total += size(locals.get(i));
				}
			}
			double at = from[p];
			for (int i = 0; i < pages.size(); i++) {
				if (pages.get(i).pillar != p) {
					continue;
				}
				double share = (to[p] - from[p]) * size(locals.get(i)) / total;
				angle[i] = Math.toRadians(at + share / 2.0);
				radius[i] = HUB_R + radiusOf(locals.get(i)) * 0.5;
				at += share;
			}
		}
		// push hubs out until no page's skills sit on another's
		List<List<Point>> placed = new ArrayList<>();
		for (int i = 0; i < pages.size(); i++) {
			placed.add(null);
		}
		for (int i = 0; i < pages.size(); i++) {
			for (int tries = 0; tries < 200; tries++) {
				List<Point> mine = points(locals.get(i), angle[i], radius[i]);
				if (!clashes(mine, placed, i)) {
					placed.set(i, mine);
					break;
				}
				radius[i] += PUSH;
			}
			if (placed.get(i) == null) {
				placed.set(i, points(locals.get(i), angle[i], radius[i]));
			}
		}
		for (int i = 0; i < pages.size(); i++) {
			Page page = pages.get(i);
			Local local = locals.get(i);
			Point hub = new Point(radius[i] * Math.cos(angle[i]), radius[i] * Math.sin(angle[i]));
			out.hubs.put(page.key, hub);
			Map<String, Point> world = new HashMap<>();
			for (Map.Entry<String, double[]> e : local.at.entrySet()) {
				Point pt = world(local, e.getValue(), hub, angle[i]);
				world.put(e.getKey(), pt);
				out.spots.put(e.getKey(), pt);
				out.reach = Math.max(out.reach, Math.sqrt(pt.x * pt.x + pt.y * pt.y));
			}
			List<Point> joints = new ArrayList<>();
			for (double[] j : local.joints) {
				Point pt = world(local, j, hub, angle[i]);
				joints.add(pt);
				out.joints.add(pt);
				out.jointPages.add(page.key);
			}
			for (Object[] line : local.lines) {
				Point a = end(line[0], hub, world, joints), b = end(line[1], hub, world, joints);
				@SuppressWarnings("unchecked") List<String> covers = (List<String>)line[2];
				out.lines.add(new Line(a, b, covers));
			}
		}
		return out;
	}

	/**
	 * A spot between {@code a} and {@code b} clear of every point in {@code taken}: the middle if it's free, else further along
	 * the line either way, else off to one side of it.
	 */
	static Point clearBetween(Point a, Point b, List<Point> taken) {
		double dx = b.x - a.x, dy = b.y - a.y, len = Math.max(1.0, Math.sqrt(dx * dx + dy * dy));
		double nx = -dy / len, ny = dx / len;
		for (int side = 0; side < 8; side++) {
			for (int k = 0; k < 9; k++) {
				double t = 0.5 + (k % 2 == 0 ? 1 : -1) * ((k + 1) / 2) * 0.05;
				double off = (side % 2 == 0 ? 1 : -1) * ((side + 1) / 2) * CLEAR;
				Point p = new Point(a.x + dx * t + nx * off, a.y + dy * t + ny * off);
				boolean free = true;
				for (Point q : taken) {
					if (p.dist2(q) < CLEAR * CLEAR) {
						free = false;
						break;
					}
				}
				if (free) {
					return p;
				}
			}
		}
		return new Point(a.x + dx * 0.5, a.y + dy * 0.5);
	}

	private static Point end(Object ref, Point hub, Map<String, Point> world, List<Point> joints) {
		if (ref instanceof String id) {
			return world.get(id);
		}
		int j = (Integer)ref;
		return j < 0 ? hub : joints.get(j);
	}

	/** How much of its pillar's wedge a page wants: its star's width. */
	private static double size(Local local) {
		return Math.max(2.0, radiusOf(local));
	}

	/** How far its skills reach from its hub. */
	private static double radiusOf(Local local) {
		return ring(local, local.levels);
	}

	/** How far out from the hub a level sits: wide enough at its first level for every leaf to have room. */
	private static double ring(Local local, double level) {
		double first = Math.max(STEP, local.leaves * SLOT / FAN);
		return level <= 0 ? 0.0 : first + (level - 1) * STEP;
	}

	/**
	 * A local point (level, slot) as a point on the web, round {@code hub} facing {@code facing} (radians). Slots keep the
	 * same room between them however far out they sit, so a chain runs out straight beside its neighbours, not fanning.
	 */
	private static Point world(Local local, double[] at, Point hub, double facing) {
		double r = ring(local, at[0]);
		double a = r <= 0.0 ? facing : facing + (at[1] - local.leaves / 2.0) * SLOT / r;
		return new Point(hub.x + r * Math.cos(a), hub.y + r * Math.sin(a));
	}

	private static List<Point> points(Local local, double facing, double radius) {
		Point hub = new Point(radius * Math.cos(facing), radius * Math.sin(facing));
		List<Point> out = new ArrayList<>();
		out.add(hub);
		for (double[] at : local.at.values()) {
			out.add(world(local, at, hub, facing));
		}
		for (double[] j : local.joints) {
			out.add(world(local, j, hub, facing));
		}
		return out;
	}

	private static boolean clashes(List<Point> mine, List<List<Point>> placed, int self) {
		// a hub (each list's first point) wants room for its badge and its name
		for (int k = 0; k < placed.size(); k++) {
			List<Point> other = placed.get(k);
			if (k == self || other == null) {
				continue;
			}
			for (int i = 0; i < mine.size(); i++) {
				for (int j = 0; j < other.size(); j++) {
					double clear = i == 0 || j == 0 ? HUB_CLEAR : PAGE_CLEAR;
					if (mine.get(i).dist2(other.get(j)) < clear * clear) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/**
	 * One page round its own hub. A skill's level is one past the deepest skill it needs; its slot (round the hub) the
	 * middle of the skills that grow from it, so each group of chains fans out on its own and lines don't cross.
	 */
	private static Local local(Page page) {
		Local out = new Local();
		Map<String, Node> byId = new LinkedHashMap<>();
		for (Node n : page.nodes) {
			byId.put(n.id, n);
		}
		java.util.Set<String> forked = new java.util.HashSet<>();
		for (String[] f : page.forks) {
			forked.add(f[0]);
			forked.add(f[1]);
		}
		// depth: the longest way in from a skill that needs nothing
		Map<String, Integer> depth = new HashMap<>();
		for (Node n : page.nodes) {
			depth(n, byId, depth, new java.util.HashSet<>());
		}
		// each skill's main need (its deepest), and the skills that grow from each
		Map<String, List<String>> kids = new LinkedHashMap<>();
		List<String> roots = new ArrayList<>();
		for (Node n : page.nodes) {
			if (forked.contains(n.id)) {
				continue;
			}
			String main = null;
			for (String p : n.parents) {
				if (byId.containsKey(p) && (main == null || depth.get(p) > depth.get(main))) {
					main = p;
				}
			}
			if (main == null) {
				roots.add(n.id);
			} else {
				kids.computeIfAbsent(main, k -> new ArrayList<>()).add(n.id);
			}
		}
		// the groups of skills that need nothing: Andy's themes first, the rest by column
		List<List<String>> groups = new ArrayList<>();
		java.util.Set<String> grouped = new java.util.HashSet<>();
		for (List<String> g : page.groups) {
			List<String> here = new ArrayList<>();
			for (String id : g) {
				if (roots.contains(id) && grouped.add(id)) {
					here.add(id);
				}
			}
			if (!here.isEmpty()) {
				groups.add(here);
			}
		}
		java.util.TreeMap<Integer, List<String>> byColumn = new java.util.TreeMap<>();
		for (String id : roots) {
			if (!grouped.contains(id)) {
				byColumn.computeIfAbsent(byId.get(id).column, k -> new ArrayList<>()).add(id);
			}
		}
		groups.addAll(byColumn.values());
		// a group with one skill hangs off the hub; a bigger one off a joint of its own, one level out
		double[] cursor = {0.0};
		Map<String, Double> level = new HashMap<>();
		int jointIndex = 0;
		for (int g = 0; g < groups.size(); g++) {
			List<String> group = groups.get(g);
			boolean joint = group.size() > 1;
			double start = cursor[0];
			for (String id : group) {
				place(id, joint ? 2.0 : 1.0, kids, level, out, cursor);
			}
			double centre = (start + cursor[0] - 1.0) / 2.0;
			if (joint) {
				out.joints.add(new double[] {1.0, centre + 0.5});
				for (String id : group) {
					out.lines.add(new Object[] {jointIndex, id, List.of(id)});
				}
				out.lines.add(new Object[] {-1, jointIndex, List.copyOf(group)});
				jointIndex++;
			} else {
				out.lines.add(new Object[] {-1, group.get(0), List.of(group.get(0))});
			}
			cursor[0] += 0.4;
		}
		// the pick-one pairs: a spine out from the hub, a fork off it on alternate sides
		if (!page.forks.isEmpty()) {
			int pairs = page.forks.size(), spine = (pairs + 1) / 2;
			double centre = cursor[0] + 1.8;
			int first = jointIndex;
			for (int k = 0; k < spine; k++) {
				out.joints.add(new double[] {1.0 + k * FORK_STEP, centre + 0.5});
				List<String> covers = new ArrayList<>();
				for (int i = 2 * k; i < pairs; i++) {
					covers.add(page.forks.get(i)[0]);
					covers.add(page.forks.get(i)[1]);
				}
				out.lines.add(new Object[] {k == 0 ? -1 : first + k - 1, first + k, covers});
				jointIndex++;
			}
			for (int i = 0; i < pairs; i++) {
				int k = i / 2;
				double side = i % 2 == 0 ? -1.0 : 1.0, lvl = 1.0 + k * FORK_STEP;
				out.joints.add(new double[] {lvl + 0.6, centre + 0.5 + side * 1.2});
				int stem = jointIndex++;
				String[] f = page.forks.get(i);
				out.lines.add(new Object[] {first + k, stem, List.of(f[0], f[1])});
				out.at.put(f[0], new double[] {lvl + 1.2, centre + 0.5 + side * 0.6});
				out.at.put(f[1], new double[] {lvl + 1.2, centre + 0.5 + side * 1.8});
				level.put(f[0], lvl + 1.2);
				level.put(f[1], lvl + 1.2);
				out.lines.add(new Object[] {stem, f[0], List.of(f[0])});
				out.lines.add(new Object[] {stem, f[1], List.of(f[1])});
			}
			cursor[0] = centre + 2.8;
		}
		out.leaves = Math.max(1.0, cursor[0] - 0.4);
		// a skill needing two or more sits between them, one level past the further one
		for (Node n : page.nodes) {
			List<String> ps = n.parents.stream().filter(out.at::containsKey).toList();
			if (ps.size() >= 2 && out.at.containsKey(n.id)) {
				double slot = 0.0, lv = 0.0;
				for (String p : ps) {
					slot += out.at.get(p)[1];
					lv = Math.max(lv, out.at.get(p)[0]);
				}
				shift(n.id, lv + 1.0 - out.at.get(n.id)[0], slot / ps.size() - out.at.get(n.id)[1], kids, out);
			}
		}
		// two skills that came to sit on top of each other: the later one steps aside, and so on until none do
		List<double[]> all = new ArrayList<>(out.at.values());
		for (int pass = 0; pass < 20; pass++) {
			boolean moved = false;
			for (int i = 0; i < all.size(); i++) {
				for (int j = i + 1; j < all.size(); j++) {
					double[] a = all.get(i), b = all.get(j);
					if (Math.abs(a[0] - b[0]) < 0.6 && Math.abs(a[1] - b[1]) < 0.85) {
						b[1] = a[1] + (b[1] >= a[1] ? 0.9 : -0.9);
						moved = true;
					}
				}
			}
			if (!moved) {
				break;
			}
		}
		double low = 0.0, high = out.leaves;
		for (double[] at : out.at.values()) {
			out.levels = Math.max(out.levels, (int)Math.ceil(at[0]));
			low = Math.min(low, at[1] - 0.5);
			high = Math.max(high, at[1] + 0.5);
		}
		// keep every slot inside the page's width, so its star is centred on its hub
		if (low < 0.0) {
			for (double[] at : out.at.values()) {
				at[1] -= low;
			}
			for (double[] j : out.joints) {
				j[1] -= low;
			}
		}
		out.leaves = high - low;
		return out;
	}

	/** Places {@code id} and the skills that grow from it: a leaf takes the next slot, a skill with more the middle of them. */
	private static void place(String id, double lvl, Map<String, List<String>> kids, Map<String, Double> level, Local out, double[] cursor) {
		level.put(id, lvl);
		List<String> grow = kids.getOrDefault(id, List.of());
		if (grow.isEmpty()) {
			out.at.put(id, new double[] {lvl, cursor[0] + 0.5});
			cursor[0] += 1.0;
			return;
		}
		double start = cursor[0];
		for (String k : grow) {
			place(k, lvl + 1.0, kids, level, out, cursor);
		}
		out.at.put(id, new double[] {lvl, (start + cursor[0]) / 2.0});
	}

	/** Moves {@code id} and every skill grown from it by the same amount. */
	private static void shift(String id, double dLevel, double dSlot, Map<String, List<String>> kids, Local out) {
		double[] at = out.at.get(id);
		if (at == null) {
			return;
		}
		at[0] += dLevel;
		at[1] += dSlot;
		for (String k : kids.getOrDefault(id, List.of())) {
			shift(k, dLevel, dSlot, kids, out);
		}
	}

	private static int depth(Node n, Map<String, Node> byId, Map<String, Integer> memo, java.util.Set<String> seen) {
		Integer known = memo.get(n.id);
		if (known != null) {
			return known;
		}
		int d = 0;
		if (seen.add(n.id)) {
			for (String p : n.parents) {
				Node parent = byId.get(p);
				if (parent != null) {
					d = Math.max(d, depth(parent, byId, memo, seen) + 1);
				}
			}
		}
		memo.put(n.id, d);
		return d;
	}
}
