package com.jaymospowers.power.web;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * The corners a swing web is bent round (Andy, 2026-12-30: webs wrap round a building and shorten the swing, instead of
 * going through it). A line swept into a block catches on the edge it met first and you swing from there, on what's left
 * of the line, so the swing tightens; swing back past the edge and it comes off again. Only a line that was in the open a
 * moment ago can catch: one shot through a gap or stuck out of sight goes straight, as it always did.
 */
public final class WebBends {
	/** The most corners one line holds. */
	public static final int MAX = 8;
	/** How far (blocks) off the edge the line lies. */
	static final double SKIN = 0.06;
	/** An edge nearer than this to where you hold the line, or to its last corner, isn't one to swing from. */
	static final double NEAR_BODY = 0.4, NEAR_HOLD = 0.2;
	/** The line starts this far out from where it's stuck, clear of the block it's on. */
	private static final double OFF_ANCHOR = 0.15;
	/** Further than this in one go (blocks) is a teleport, not a swing. */
	private static final double LEAP = 8.0;
	/** Halvings of the sweep in finding the moment the line met the edge. */
	private static final int HALVINGS = 12;
	/** Ticks between looks at whether the corners are still there. */
	private static final int CHECK = 5;

	private record Bend(Vec3 at, Vec3 out) {
	}

	private final List<Bend> bends = new ArrayList<>();
	/** The corners' places, anchor end first: a new list whenever they change. */
	private List<Vec3> points = List.of();
	/** The line spent between the anchor and the last corner. */
	private double used;
	/** Where the line was last held with nothing in its way, or null. */
	private Vec3 open;
	private int ticks;

	public void clear() {
		bends.clear();
		points = List.of();
		used = 0.0;
		open = null;
		ticks = 0;
	}

	/** The corners it's bent round, anchor end first. */
	public List<Vec3> points() {
		return points;
	}

	/** What you swing from: the last corner, or {@code anchor} while the line is straight. */
	public Vec3 hold(Vec3 anchor) {
		return bends.isEmpty() ? anchor : bends.getLast().at();
	}

	/** Blocks of line lying between the anchor and {@link #hold}. */
	public double used() {
		return used;
	}

	/** Bends and unbends the line from {@code anchor} to {@code body}, once a tick. True when its corners changed. */
	public boolean tick(Level level, Vec3 anchor, Vec3 body) {
		List<Vec3> before = points;
		if (++ticks % CHECK == 0 && bends.removeIf(bend -> !WebAnchors.nearSolid(level, bend.at()))) {
			// a corner was broken away: the line falls straight past where it was
			changed(anchor);
		}
		if (open != null && open.distanceToSqr(body) > LEAP * LEAP) {
			open = null;
		}
		while (!bends.isEmpty() && comesOff(level, anchor, body)) {
			bends.removeLast();
			changed(anchor);
		}
		Vec3 clear = open;
		for (int i = 0; i <= MAX; i++) {
			if (hit(level, anchor, body) == null) {
				open = body;
				break;
			}
			if (clear == null || bends.size() >= MAX) {
				break;
			}
			clear = bend(level, anchor, clear, body);
		}
		return points != before;
	}

	/** The straight line from the corner before passes the last one on its open side, with nothing in the way. */
	private boolean comesOff(Level level, Vec3 anchor, Vec3 body) {
		Bend last = bends.getLast();
		boolean first = bends.size() == 1;
		Vec3 from = first ? anchor : bends.get(bends.size() - 2).at();
		return nearest(from, body, last.at()).subtract(last.at()).dot(last.out()) >= 0.0 && clip(level, from, body, first) == null;
	}

	/**
	 * Finds the edge the line met on its way from {@code clear} to {@code body} and bends it there. Returns where the line
	 * was held at that moment, or null if there's no edge to bend round.
	 */
	private Vec3 bend(Level level, Vec3 anchor, Vec3 clear, Vec3 body) {
		if (hit(level, anchor, clear) != null) {
			return null;
		}
		Vec3 in = body;
		for (int i = 0; i < HALVINGS; i++) {
			Vec3 half = clear.lerp(in, 0.5);
			if (hit(level, anchor, half) == null) {
				clear = half;
			} else {
				in = half;
			}
		}
		Vec3 met = hit(level, anchor, in);
		if (met == null) {
			return null;
		}
		Vec3 from = hold(anchor);
		Vec3 out = nearest(from, clear, met).subtract(met);
		if (out.lengthSqr() < 1.0E-12) {
			return null;
		}
		out = out.normalize();
		Vec3 at = met.add(out.scale(SKIN));
		if (at.distanceToSqr(body) < NEAR_BODY * NEAR_BODY) {
			return null;
		}
		if (at.distanceToSqr(from) < NEAR_HOLD * NEAR_HOLD) {
			Vec3 both = bends.isEmpty() ? Vec3.ZERO : bends.getLast().out().add(out);
			if (both.lengthSqr() < 1.0E-4) {
				return null;
			}
			// the same corner, met from its next face as the line winds on: it lies clear of both
			both = both.normalize();
			bends.set(bends.size() - 1, new Bend(met.add(both.scale(SKIN * 1.5)), both));
			changed(anchor);
			return clear;
		}
		bends.add(new Bend(at, out));
		changed(anchor);
		return clear;
	}

	private void changed(Vec3 anchor) {
		List<Vec3> now = new ArrayList<>(bends.size());
		used = 0.0;
		Vec3 from = anchor;
		for (Bend bend : bends) {
			used += from.distanceTo(bend.at());
			from = bend.at();
			now.add(from);
		}
		points = List.copyOf(now);
	}

	/** Where the last stretch of line, held at {@code to}, runs into a block, or null. */
	private Vec3 hit(Level level, Vec3 anchor, Vec3 to) {
		return clip(level, hold(anchor), to, bends.isEmpty());
	}

	private static Vec3 clip(Level level, Vec3 from, Vec3 to, boolean stuck) {
		Vec3 along = to.subtract(from);
		double length = along.length();
		if (length < OFF_ANCHOR * 2.0) {
			return null;
		}
		Vec3 start = stuck ? from.add(along.scale(OFF_ANCHOR / length)) : from;
		BlockHitResult hit = level.clip(new ClipContext(start, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
		return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : null;
	}

	/** The point of the stretch {@code a}-{@code b} nearest {@code p}. */
	private static Vec3 nearest(Vec3 a, Vec3 b, Vec3 p) {
		Vec3 d = b.subtract(a);
		double length = d.lengthSqr();
		double t = length < 1.0E-12 ? 0.0 : Math.clamp(p.subtract(a).dot(d) / length, 0.0, 1.0);
		return a.add(d.scale(t));
	}

	/** {@code points} as a client may send them for a line stuck at {@code anchor}: few, real numbers, and within the line's reach. */
	public static boolean sane(List<Vec3> points, Vec3 anchor, double reach) {
		if (points.size() > MAX) {
			return false;
		}
		for (Vec3 point : points) {
			if (!Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z) || point.distanceToSqr(anchor) > reach * reach) {
				return false;
			}
		}
		return true;
	}
}
