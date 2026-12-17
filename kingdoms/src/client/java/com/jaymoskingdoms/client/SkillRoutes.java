package com.jaymoskingdoms.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/** Route once in cell coordinates. Zoom, pan and scrolling only transform the resulting corners. */
final class SkillRoutes {
	static final int STEP = 8;
	record Point(int x, int y) {
		int distance(Point other) {
			return Math.abs(x - other.x) + Math.abs(y - other.y);
		}
	}
	private record Edge(Point from, Point to) {}
	private record Visit(Point at, int cost, int estimate, Visit previous) {}
	private static final int[] DX = {1, 0, -1, 0}, DY = {0, 1, 0, -1};
	private final Map<Edge, List<Point>> routes = new HashMap<>();
	private final Set<Point> blocked = new HashSet<>(), used = new HashSet<>();
	private final Set<Edge> tracks = new HashSet<>();
	private final int radius;

	SkillRoutes(int radius) {
		this.radius = radius;
	}

	void block(Point centre) {
		for (int x = -this.radius; x <= this.radius; x++) {
			for (int y = -this.radius; y <= this.radius; y++) {
				this.blocked.add(new Point(centre.x + x, centre.y + y));
			}
		}
	}

	List<Point> between(Point start, Point end) {
		return this.routes.computeIfAbsent(new Edge(start, end), this::find);
	}

	/** Manhattan search. A crossing costs less than sharing a track, and bends cost more than straight runs. */
	private List<Point> find(Edge edge) {
		Point start = edge.from, end = edge.to;
		var queue = new PriorityQueue<Visit>(java.util.Comparator.comparingInt(Visit::estimate)
			.thenComparingInt(v -> -v.cost));
		Map<Point, Integer> best = new HashMap<>();
		queue.add(new Visit(start, 0, start.distance(end), null));
		best.put(start, 0);
		while (!queue.isEmpty()) {
			Visit v = queue.remove();
			Point p = v.at;
			if (p.equals(end)) {
				return corners(v);
			}
			if (v.cost > best.get(p)) {
				continue;
			}
			for (int i = 0; i < 4; i++) {
				Point next = new Point(p.x + DX[i], p.y + DY[i]);
				boolean port = next.distance(start) <= this.radius || next.distance(end) <= this.radius;
				if (!port && this.blocked.contains(next)) {
					continue;
				}
				int cost = v.cost + 1;
				if (v.previous != null && (v.previous.at.x != next.x && v.previous.at.y != next.y)) {
					cost += 4;
				}
				if (!port && this.used.contains(next)) {
					cost += this.tracks.contains(new Edge(p, next)) ? 12 : 3;
				}
				if (cost < best.getOrDefault(next, Integer.MAX_VALUE)) {
					best.put(next, cost);
					queue.add(new Visit(next, cost, cost + next.distance(end), v));
				}
			}
		}
		throw new IllegalStateException("Disconnected skill grid");
	}

	private List<Point> corners(Visit v) {
		List<Point> result = new ArrayList<>();
		Point last = v.at;
		result.add(last);
		while (v.previous != null) {
			Point p = v.at, next = v.previous.at;
			this.used.add(p);
			this.tracks.add(new Edge(p, next));
			this.tracks.add(new Edge(next, p));
			if (last.x != next.x && last.y != next.y) {
				result.add(p);
				last = p;
			}
			v = v.previous;
		}
		result.add(v.at);
		Collections.reverse(result);
		return result;
	}
}
