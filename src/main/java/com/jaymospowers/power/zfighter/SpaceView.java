package com.jaymospowers.power.zfighter;

import com.jaymospowers.compat.Stacked;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * What keeps the sky in one piece across a crossing between a world and deep space ({@link SpaceFlight}). On a world up is up;
 * out in deep space that world is a ball, and its up is whichever way you are out from its middle. Here is the way from one to
 * the other, for the server (which way you face and move as you cross) and the client (where the sun and the worlds are drawn as
 * you climb), so both always agree.
 * <ul>
 * <li><b>Your view turns with you</b> ({@link #out}, {@link #in}): what you were flying at is still ahead of you on the far side.</li>
 * <li><b>The high sky settles</b> ({@link #settled}): home's sky turns with its day and deep space's stands still, so over the climb
 * everything in it slides to where it will be once you're out ({@link #seen}).</li>
 * <li><b>Never behind home</b> ({@link #facing}): what would come out hidden behind home is drawn just over its edge, and whoever is
 * flying at it comes out that much further round.</li>
 * </ul>
 */
public final class SpaceView {
	// ---- tuning ----
	/** Between these heights over the high sky's bottom (blocks) its sun and worlds slide to where deep space has them. */
	public static final double SETTLE_FROM = 150.0, SETTLED = 340.0;
	/** Something seen from just off home has its lower edge at least this high (degrees), but its middle needn't be higher than this. */
	private static final double LEAST_EDGE = -6.0, MOST_NEEDED = 30.0;
	/** You're flying at something when you look this near its edge (degrees). */
	private static final double AIMED = 20.0;
	/** How much the last stretch to a world is drawn shortened (its radii): {@link #seenTo}. */
	private static final double APPROACH = 4.0;
	/** The most of the view a world may fill (degrees, half its width). */
	private static final double MOST_HALF = 80.0;
	private static final int HALVINGS = 16;
	/** Nearer straight up or down than this (its share that's level), a look has no way of its own round. */
	private static final double UPRIGHT = 0.002;

	private SpaceView() {
	}

	// ---------------------------------------------------------------- a world's own way up, and deep space's

	/** The ways a world's own east, up and south point in deep space over the part of it that faces {@code up} (unit). */
	public static Vec3[] axes(Vec3 up) {
		Vec3 along = Math.abs(up.x) > 0.95 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
		Vec3 x = along.subtract(up.scale(along.dot(up))).normalize();
		return new Vec3[] {x, up, x.cross(up)};
	}

	/** {@code way} on the world, as it points in deep space. */
	public static Vec3 out(Vec3 way, Vec3[] axes) {
		return axes[0].scale(way.x).add(axes[1].scale(way.y)).add(axes[2].scale(way.z));
	}

	/** {@code way} in deep space, as it points on the world. */
	public static Vec3 in(Vec3 way, Vec3[] axes) {
		return new Vec3(way.dot(axes[0]), way.dot(axes[1]), way.dot(axes[2]));
	}

	/** Which way somebody facing ({@code yaw}, {@code pitch}) on the world faces once they're out in deep space: {yaw, pitch}. */
	public static float[] lookOut(float yaw, float pitch, Vec3[] axes) {
		return look(out(Vec3.directionFromRotation(pitch, yaw), axes), out(Vec3.directionFromRotation(pitch - 90.0F, yaw), axes), yaw);
	}

	/** And the other way, coming in. */
	public static float[] lookIn(float yaw, float pitch, Vec3[] axes) {
		return look(in(Vec3.directionFromRotation(pitch, yaw), axes), in(Vec3.directionFromRotation(pitch - 90.0F, yaw), axes), yaw);
	}

	/**
	 * The {yaw, pitch} that looks along {@code ahead}: just that way, though a view can't lean over, so its top may not be at
	 * {@code top}. Only looking straight up or down does {@code top} say which way it's turned.
	 */
	private static float[] look(Vec3 ahead, Vec3 top, float yaw) {
		double pitch = pitch(ahead), c = Math.cos(pitch), s = Math.sin(pitch);
		double x = c > UPRIGHT ? ahead.x : top.x * s, z = c > UPRIGHT ? ahead.z : top.z * s;
		return new float[] {x * x + z * z < 1.0E-8 ? yaw : (float) Math.toDegrees(Math.atan2(-x, z)), (float) Math.toDegrees(pitch)};
	}

	/** The {yaw, pitch} that looks along {@code way}. */
	public static float[] at(Vec3 way) {
		return new float[] {(float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) Math.toDegrees(pitch(way))};
	}

	/** How far down {@code way} points (radians); as exact straight up and down as anywhere. */
	private static double pitch(Vec3 way) {
		return Math.atan2(-way.y, Math.sqrt(way.x * way.x + way.z * way.z));
	}

	// ---------------------------------------------------------------- how things look from out there

	/**
	 * The way from {@code from} to a world of {@code radius} at {@code centre}, as far as it looks: the worlds are small beside the
	 * gulfs between them, so the last stretch to one is drawn shortened and it swells to fill the view as you reach its air. Far
	 * off it looks about as far as it is, and it touches you where it really does.
	 */
	public static Vec3 seenTo(Vec3 centre, double radius, Vec3 from) {
		Vec3 to = centre.subtract(from);
		double distance = to.length(), off = distance - radius;
		if (off <= 0.0 || distance < 1.0E-3) {
			return to;
		}
		// off its face: off*off / (off + APPROACH radii), so near it every block flown counts for more and far off about one
		return to.scale((radius + off * off / (off + APPROACH * radius)) / distance);
	}

	/** How wide that looks: half its width (radians). */
	public static double halfWidth(Vec3 centre, double radius, Vec3 from) {
		return Math.min(Math.asin(Math.min(0.999, radius / Math.max(radius, seenTo(centre, radius, from).length()))), Math.toRadians(MOST_HALF));
	}

	// ---------------------------------------------------------------- the high sky over home

	/** How far home's sky has settled (0 to 1) {@code up} blocks over the high sky's bottom. */
	public static double settled(double up) {
		double t = Mth.clamp((up - SETTLE_FROM) / (SETTLED - SETTLE_FROM), 0.0, 1.0);
		return t * t * (3.0 - 2.0 * t);
	}

	/** The same at the height {@code y} of {@code level}; 0 anywhere but home's high sky. */
	public static double settled(ServerLevel level, double y) {
		return level.dimension() == net.minecraft.world.level.Level.OVERWORLD && Stacked.realm(level, y) == ZFighterHighSky.HIGH_SKY
			? settled(y - Stacked.minY(level.getServer(), ZFighterHighSky.HIGH_SKY)) : 0.0;
	}

	/** Just off home's face, out the way {@code facing}. */
	public static Vec3 off(Vec3 facing) {
		return SpaceFlight.homeCentre().add(facing.scale(SpaceFlight.homeRadius() + SpaceFlight.EXIT_OFF));
	}

	/**
	 * Which way out of home's middle somebody over ({@code x}, {@code z}) comes out to see what's at {@code centre} ({@code radius}):
	 * straight over where they were, or, when home would be in the way, as much further round as brings it into view.
	 */
	public static Vec3 facing(double x, double z, Vec3 centre, double radius) {
		Vec3 facing = SpaceFlight.homeFacing(x, z), to = centre.subtract(SpaceFlight.homeCentre()).normalize();
		if (clear(facing, centre, radius)) {
			return facing;
		}
		Vec3 round = to.subtract(facing.scale(to.dot(facing)));
		if (round.lengthSqr() < 1.0E-8) {
			round = axes(facing)[0];
		}
		round = round.normalize();
		double hidden = 0.0, seen = Math.acos(Mth.clamp(to.dot(facing), -1.0, 1.0));
		for (int i = 0; i < HALVINGS; i++) {
			double middle = (hidden + seen) / 2.0;
			if (clear(turned(facing, round, middle), centre, radius)) {
				seen = middle;
			} else {
				hidden = middle;
			}
		}
		return turned(facing, round, seen);
	}

	private static Vec3 turned(Vec3 facing, Vec3 round, double angle) {
		return facing.scale(Math.cos(angle)).add(round.scale(Math.sin(angle))).normalize();
	}

	private static boolean clear(Vec3 facing, Vec3 centre, double radius) {
		Vec3 from = off(facing);
		double needed = Math.min(Math.toRadians(LEAST_EDGE) + halfWidth(centre, radius, from), Math.toRadians(MOST_NEEDED));
		return centre.subtract(from).normalize().dot(facing) >= Math.sin(needed);
	}

	/** The way to what's at {@code centre} in deep space, as somebody over ({@code x}, {@code z}) of home has it on their own sky once it has settled. */
	public static Vec3 seen(double x, double z, Vec3 centre, double radius) {
		Vec3 facing = facing(x, z, centre, radius);
		return in(centre.subtract(off(facing)).normalize(), axes(facing));
	}

	/** From one way to another (unit), {@code t} (0 to 1) of the way round. */
	public static Vec3 between(Vec3 from, Vec3 to, double t) {
		if (t <= 0.0 || t >= 1.0) {
			return t <= 0.0 ? from : to;
		}
		double angle = Math.acos(Mth.clamp(from.dot(to), -1.0, 1.0));
		if (angle < 1.0E-4) {
			return to;
		}
		Vec3 round = to.subtract(from.scale(from.dot(to)));
		if (round.lengthSqr() < 1.0E-8) {
			// (right opposite: any way round will do)
			round = axes(from)[0];
		}
		return turned(from, round.normalize(), angle * t);
	}

	/** Whether {@code look} is at something {@code half} (radians) wide out the way {@code to}: how far off its edge (radians), or more than anything when it isn't. */
	static double aim(Vec3 look, Vec3 to, double half) {
		double off = Math.acos(Mth.clamp(look.dot(to), -1.0, 1.0)) - half;
		return off <= Math.toRadians(AIMED) ? off : Double.MAX_VALUE;
	}
}
