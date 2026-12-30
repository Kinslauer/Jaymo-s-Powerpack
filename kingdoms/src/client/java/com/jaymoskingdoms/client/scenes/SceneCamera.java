package com.jaymoskingdoms.client.scenes;

import com.jaymoskingdoms.Staging;
import com.jaymoskingdoms.client.MotionPrefs;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where a cutscene's camera goes for each of its shots ({@link Staging.Shot}), framed on whoever the shot names wherever
 * they are by then:
 * <ul>
 * <li>{@code two}: both of them, from the side. {@code over}: past one's shoulder at the other. {@code close}: a face.</li>
 * <li>{@code wide}: the place with them in it. {@code low}: up at them. {@code high}: down on them.</li>
 * <li>{@code track}: beside them as they walk. {@code back}: behind them, looking where they look.</li>
 * <li>{@code sky}: low behind them, up the way they look, for something overhead.</li>
 * <li>{@code still}: from a mark of the scene's, turning to follow them.</li>
 * <li>{@code eyes}: out of their own eyes, at the other if there is one, else where they look; they aren't drawn themselves.</li>
 * <li>{@code path}: travelling through the scene's marks, setting off and arriving gently, turned to them all the way.</li>
 * </ul>
 * Andy's rules for our films (2026-11-11): "you should also consider the 180 degree rule and the rule of thirds". Every shot
 * is taken from one side of the line between the two in it (the side picked once a scene, wherever there's most room), and
 * whoever a shot is on stands off the middle, looking into the frame. If walls leave no room for a shot it's taken from
 * higher, then from nearer, and which is settled as the shot begins, so it never jumps about in the middle of one.
 */
final class SceneCamera {
	/** How far off the middle of the frame someone stands (a share of how far the camera is). */
	static final double THIRD = 0.2;
	/** How much of the room a shot wants it must have, else another way is tried. */
	static final double ROOM = 0.7;
	/** Kept this far off a wall; how fast a wide shot drifts (degrees a tick). */
	static final double WALL = 0.3, DRIFT = 0.12;
	/** Seen out of someone's eyes, the view rises and falls with their breath: how far (blocks), how fast (radians a second). */
	static final double BREATH = 0.005, BREATHING = 2.2;

	/** Which side of the line everything's shot from (1 or -1); 0 until the first shot picks. */
	private int side;
	private Staging.@Nullable Shot shot;
	/** How this shot is taken: raised by, and at how much of its distance. */
	private double raise, near = 1.0;

	void reset() {
		this.side = 0;
		this.shot = null;
	}

	/** Where the camera wants to be for {@code next}, {@code age} ticks into it, and what it looks at; null if nobody it's on is here. */
	Vec3 @Nullable [] frame(LocalPlayer self, Staging.Shot next, int age, float partialTicks) {
		ClientLevel level = (ClientLevel)self.level();
		Entity on = level.getEntity(next.on());
		if (on == null) {
			return null;
		}
		Entity with = next.with() >= 0 && next.with() != next.on() ? level.getEntity(next.with()) : on != self ? self : null;
		if (this.side == 0) {
			this.side = room(self, wanted(on, with, next, age, 1, 0.0, 1.0, partialTicks)) >= room(self, wanted(on, with, next, age, -1, 0.0, 1.0, partialTicks)) ? 1 : -1;
		}
		if (this.shot != next) {
			this.shot = next;
			settle(self, on, with, next, age, partialTicks);
		}
		Vec3[] want = wanted(on, with, next, age, this.side, this.raise, this.near, partialTicks);
		return new Vec3[] {clipped(self, want[2], want[0]), want[1]};
	}

	/** Picks how {@code next} is taken: as it's meant, or higher, or nearer, whichever has the room. */
	private void settle(LocalPlayer self, Entity on, @Nullable Entity with, Staging.Shot next, int age, float partialTicks) {
		double[][] ways = {{0.0, 1.0}, {1.2, 1.0}, {0.0, 0.6}, {1.0, 0.6}, {2.4, 0.8}, {0.4, 0.4}};
		double best = -1.0;
		for (double[] way : ways) {
			double room = room(self, wanted(on, with, next, age, this.side, way[0], way[1], partialTicks));
			if (room > best + 0.05) {
				best = room;
				this.raise = way[0];
				this.near = way[1];
			}
			if (room >= ROOM) {
				return;
			}
		}
	}

	/** How much of the way out to where it wants to be the camera can go (0 to 1). */
	private static double room(LocalPlayer self, Vec3[] want) {
		double far = want[0].distanceTo(want[2]);
		return far < 1.0E-3 ? 1.0 : clipped(self, want[2], want[0]).distanceTo(want[2]) / far;
	}

	private static Vec3 eyes(Entity e, float partialTicks) {
		return e.getEyePosition(partialTicks);
	}

	/** {where the camera would be, what it looks at, who it must see (nothing may stand between)}. */
	private static Vec3[] wanted(Entity on, @Nullable Entity with, Staging.Shot shot, int age, int side, double raise, double near, float partialTicks) {
		Vec3 them = eyes(on, partialTicks), other = with == null ? null : eyes(with, partialTicks);
		Vec3 facing = Vec3.directionFromRotation(0.0F, on.getYRot());
		Vec3 toward = other == null ? facing.scale(-1.0) : flat(them.subtract(other), facing.scale(-1.0));
		// (the line between two is always run the same way round, so swapping who a shot is on doesn't cross it)
		boolean turned = other != null && on.getId() < with.getId();
		Vec3 line = turned ? toward.scale(-1.0) : toward;
		Vec3 out = new Vec3(-line.z, 0.0, line.x).scale(side);
		Vec3 up = new Vec3(0.0, 1.0, 0.0);
		Vec3 mid = other == null ? them : them.lerp(other, 0.5);
		double apart = other == null ? 1.0 : Math.min(9.0, them.distanceTo(other)), k = shot.out() * near;
		Vec3 at, look, see = them;
		boolean still = MotionPrefs.reduced();
		switch (shot.kind()) {
			case "over" -> {
				Vec3 from = other == null ? them.add(facing.scale(2.0)) : other;
				at = from.subtract(toward.scale(1.15 * k)).add(out.scale(0.7)).add(up.scale(0.22));
				look = offMiddle(at, them, out, -1.0);
				see = them;
			}
			case "close" -> {
				at = them.subtract(toward.scale(1.45 * k)).add(out.scale(0.75 * k)).add(up.scale(0.04));
				look = offMiddle(at, them.subtract(up.scale(0.08)), out, 1.0);
			}
			case "wide" -> {
				double turn = still ? 0.0 : Math.toRadians(age * DRIFT * side);
				Vec3 round = turn(out, turn);
				at = mid.add(round.scale((5.5 + apart * 0.5) * k)).subtract(toward.scale(2.0)).add(up.scale(2.6 * k));
				look = mid;
				see = mid;
			}
			case "low" -> {
				at = them.subtract(toward.scale(1.9 * k)).add(out.scale(0.7 * k)).subtract(up.scale(1.05));
				look = offMiddle(at, them, out, 1.0);
			}
			case "high" -> {
				at = mid.add(out.scale(2.4 * k)).add(up.scale(5.0 * k));
				look = mid;
				see = mid;
			}
			case "track" -> {
				Vec3 beside = new Vec3(-facing.z, 0.0, facing.x).scale(side);
				at = them.add(beside.scale(3.0 * k)).add(facing.scale(1.2)).add(up.scale(0.1));
				look = offMiddle(at, them.subtract(up.scale(0.25)), facing, -1.0);
			}
			case "back" -> {
				at = them.subtract(facing.scale(2.8 * k)).add(out.scale(0.6)).add(up.scale(0.45));
				look = them.add(facing.scale(4.0));
			}
			case "sky" -> {
				Vec3 gaze = Vec3.directionFromRotation(Math.min(-24.0F, on.getXRot()), on.getYRot());
				at = them.subtract(facing.scale(2.3 * k)).add(out.scale(0.85 * k)).subtract(up.scale(0.55));
				look = them.add(gaze.scale(14.0));
			}
			case "eyes" -> {
				at = still ? them : them.add(0.0, BREATH * Math.sin(age / 20.0 * BREATHING), 0.0);
				look = other != null && shot.with() >= 0 ? other : them.add(on.getViewVector(partialTicks).scale(4.0));
				// (never raised by a shot that had no room: these are the eyes)
				raise = 0.0;
			}
			case "path" -> {
				at = along(shot.way(), MotionPrefs.filmCut(Math.clamp((float)age / shot.time(), 0.0F, 1.0F)), them);
				look = them.subtract(up.scale(0.3));
			}
			case "still" -> {
				at = shot.from();
				look = them.subtract(up.scale(0.3));
			}
			default -> {
				at = mid.add(out.scale(Math.max(2.5, apart * 0.95 + 1.3) * k)).add(up.scale(0.1));
				look = mid.subtract(up.scale(0.25));
				see = mid;
			}
		}
		return new Vec3[] {at.add(up.scale(raise)), look, see};
	}

	/** {@code t} (0 to 1) of the way through {@code way}, on one smooth curve through every point of it, slow at both ends. */
	static Vec3 along(java.util.List<Vec3> way, double t, Vec3 or) {
		if (way.isEmpty()) {
			return or;
		}
		int last = way.size() - 1;
		if (last == 0) {
			return way.get(0);
		}
		double eased = t * t * t * (t * (t * 6.0 - 15.0) + 10.0) * last;
		int i = Math.min(last - 1, (int)eased);
		double k = eased - i;
		Vec3 a = way.get(Math.max(0, i - 1)), b = way.get(i), c = way.get(i + 1), d = way.get(Math.min(last, i + 2));
		// Catmull-Rom
		return b.scale(2.0).add(c.subtract(a).scale(k)).add(a.scale(2.0).subtract(b.scale(5.0)).add(c.scale(4.0)).subtract(d).scale(k * k))
			.add(b.scale(3.0).subtract(a).subtract(c.scale(3.0)).add(d).scale(k * k * k)).scale(0.5);
	}

	/** What to look at so that {@code who} stands off the middle of the frame, with the room on the side of {@code toward}. */
	private static Vec3 offMiddle(Vec3 at, Vec3 who, Vec3 toward, double way) {
		Vec3 view = flat(who.subtract(at), new Vec3(0.0, 0.0, 1.0));
		Vec3 right = new Vec3(-view.z, 0.0, view.x);
		double hand = right.dot(toward) >= 0.0 ? 1.0 : -1.0;
		return who.add(right.scale(hand * way * at.distanceTo(who) * THIRD));
	}

	private static Vec3 flat(Vec3 v, Vec3 or) {
		Vec3 h = v.horizontal();
		return h.lengthSqr() < 1.0E-4 ? or : h.normalize();
	}

	private static Vec3 turn(Vec3 v, double angle) {
		double c = Math.cos(angle), s = Math.sin(angle);
		return new Vec3(v.x * c - v.z * s, v.y, v.x * s + v.z * c);
	}

	/** {@code want}, or short of it where a wall stands between it and {@code from}. */
	private static Vec3 clipped(LocalPlayer self, Vec3 from, Vec3 want) {
		HitResult hit = self.level().clip(new ClipContext(from, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, self));
		if (hit.getType() == HitResult.Type.MISS) {
			return want;
		}
		Vec3 back = hit.getLocation().subtract(from);
		double far = back.length();
		return far > WALL ? from.add(back.scale((far - WALL) / far)) : from;
	}
}
