package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;

/**
 * Where one of a cutscene's cast is, and which way they face, at any moment of it ({@link Staging}): a start, the ways they
 * walk ({@link SceneRoute}) and the turns they make, each with when it begins and how long it takes. {@link #at} is only a
 * matter of the clock. The server stands its people by it and a player's own game walks their body by the same track, so
 * both always agree, whatever either missed on the way; skipping to the end is asking where they are then.
 */
public final class SceneTrack {
	/** Something that moves or turns them, from {@code start} (ticks into the scene's piece). */
	public sealed interface Event {
		int start();
	}

	/** Walking from {@code start} for {@code ticks}. */
	public record Leg(int start, int ticks, SceneRoute way) implements Event {
	}

	/** Turned to {@code yaw} and {@code pitch} from {@code start}, over {@code ticks}. */
	public record Turn(int start, int ticks, float yaw, float pitch) implements Event {
	}

	/** Stood somewhere else at once (behind a dark moment, or a cut). */
	public record Put(int start, double x, double y, double z, float yaw) implements Event {
	}

	/** Where someone is and which way they face; {@code walking} while a leg is under way. */
	public record Place(double x, double y, double z, float yaw, float pitch, boolean walking) {
	}

	/** How much of a walk is spent getting going, and as much again stopping, at most (its share); in ticks, at most. */
	static final double EASE_SHARE = 0.25, EASE_TICKS = 5.0;
	/** How long a body takes to come round to the way it walks (ticks). */
	static final double COME_ROUND = 5.0;

	public final double x, y, z;
	public final float yaw, pitch;
	/** In the order they begin. */
	private final List<Event> events = new ArrayList<>();

	public SceneTrack(double x, double y, double z, float yaw, float pitch) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.yaw = yaw;
		this.pitch = pitch;
	}

	/** {@code event} put in among the rest, after any that begin with it. */
	public void add(Event event) {
		int i = this.events.size();
		while (i > 0 && this.events.get(i - 1).start() > event.start()) {
			i--;
		}
		this.events.add(i, event);
	}

	public List<Event> events() {
		return this.events;
	}

	public Place at(double t) {
		double px = this.x, py = this.y, pz = this.z;
		float facing = this.yaw, tilt = this.pitch;
		boolean walking = false;
		for (Event event : this.events) {
			if (t < event.start()) {
				break;
			}
			double in = t - event.start();
			switch (event) {
				case Leg walk -> {
					double far = walk.way().length() * gone(in, walk.ticks());
					double[] p = walk.way().at(far);
					px = p[0];
					py = p[1];
					pz = p[2];
					walking = in < walk.ticks();
					double round = Math.min(1.0, in / COME_ROUND);
					facing = turned(facing, walk.way().yaw(far, facing), round);
					tilt = (float)(tilt * (1.0 - round));
				}
				case Turn turn -> {
					double k = turn.ticks() <= 0 ? 1.0 : Math.min(1.0, in / turn.ticks());
					k = k * k * (3.0 - 2.0 * k);
					facing = turned(facing, turn.yaw(), k);
					tilt = (float)(tilt + (turn.pitch() - tilt) * k);
				}
				case Put put -> {
					px = put.x();
					py = put.y();
					pz = put.z();
					facing = put.yaw();
					tilt = 0.0F;
					walking = false;
				}
			}
		}
		return new Place(px, py, pz, facing, tilt, walking);
	}

	/** How much of a walk of {@code ticks} is behind one {@code in} ticks into it (0 to 1): easing off, an even pace, easing in. */
	static double gone(double in, int ticks) {
		if (ticks <= 0 || in >= ticks) {
			return 1.0;
		}
		if (in <= 0.0) {
			return 0.0;
		}
		double ease = Math.min(ticks * EASE_SHARE, EASE_TICKS), pace = 1.0 / (ticks - ease);
		if (in < ease) {
			return pace * in * in / (2.0 * ease);
		}
		if (in > ticks - ease) {
			double left = ticks - in;
			return 1.0 - pace * left * left / (2.0 * ease);
		}
		return pace * (in - ease * 0.5);
	}

	/** {@code from} turned toward {@code to} the short way round, {@code k} of the way. */
	static float turned(float from, float to, double k) {
		double d = (to - from) % 360.0;
		d = d >= 180.0 ? d - 360.0 : d < -180.0 ? d + 360.0 : d;
		return (float)(from + d * k);
	}
}
