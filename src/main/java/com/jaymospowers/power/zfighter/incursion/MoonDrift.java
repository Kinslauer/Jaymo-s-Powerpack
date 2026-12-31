package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterHighSky;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The moon wanders out of its place while a world is falling (Andy's Pangaea picks, 2026-12-31: "the moons lose their places"): drawn off its way toward the
 * other world, a little at first and by as much as {@link #MOST} at the end. Seen from the world it falls on, from that one's high sky, and from the
 * falling world itself. Only where it's seen, and what looks for it there (a telescope, whoever reaches up for it): the sun and the stars keep their
 * places, and the month, the tides and the moon's own nights go on as they always do. When it's over it wanders back.
 */
public final class MoonDrift {
	/** The farthest it's drawn off its way (radians). */
	static final double MOST = Math.toRadians(40.0);
	/** On a client: how much of that it comes or goes a tick, so it's never suddenly elsewhere. */
	private static final float A_TICK = 1.0F / 600.0F;

	/** The client's: the level it was last reckoned for, the way to the falling world there, and how much of the drawing-off there is now (0-1). */
	private static @Nullable Level where;
	private static volatile Vec3 toward = Vec3.ZERO;
	private static volatile float share;

	private MoonDrift() {
	}

	/** The moon that ought to be at {@code moon} (unit), drawn {@code share} of the way it can be toward {@code toward}. */
	static Vec3 drawn(Vec3 moon, Vec3 toward, double share) {
		Vec3 axis = moon.cross(toward);
		double sin = axis.length();
		if (share <= 0.0 || sin < 1.0E-4) {
			return moon;
		}
		// (most when they're square to each other: never past the other world, nor over the sky at a bound from the far side of it)
		double turn = MOST * share * sin, c = Math.cos(turn), s = Math.sin(turn);
		Vec3 line = axis.scale(1.0 / sin);
		return moon.scale(c).add(line.cross(moon).scale(s)).normalize();
	}

	/** How much of the drawing-off there is with it this near: from the first day on, and more and more. */
	static float share(Incursion.State state) {
		return state.on() ? (float) Math.pow(state.near(), 1.4) : 0.0F;
	}

	/** The moon that ought to be at {@code moon} (unit) in {@code level}'s sky, where it's really seen. */
	public static Vec3 seen(Level level, Vec3 moon) {
		if (level instanceof ServerLevel server) {
			Incursion.State state = Incursion.on(server);
			return state.on() ? drawn(moon, Incursion.sky(state), share(state)) : moon;
		}
		return share <= 0.0F || level != where ? moon : drawn(moon, toward, share);
	}

	/** The way to the moon from {@code at} in {@code level} (unit; east is +x, up is +y), as it's seen. */
	public static Vec3 moon(Level level, Vec3 at) {
		return seen(level, at(level.environmentAttributes().getValue(EnvironmentAttributes.MOON_ANGLE, at) * Mth.DEG_TO_RAD));
	}

	/** Where the sky has a body at {@code angle} (radians). */
	static Vec3 at(double angle) {
		return new Vec3(-Math.sin(angle), Math.cos(angle), 0.0);
	}

	/** (Client, every tick the game runs) A little nearer to where it should be. */
	public static void tick(Level level) {
		Incursion.State state = Incursion.seen(level);
		if (!state.on()) {
			for (Incursion.State one : Incursion.seen()) {
				boolean its = level.dimension() == Landing.WORLD || level.dimension() == ZFighterHighSky.HIGH_SKY && one.target() == SpaceFlight.HOME;
				if (its && (!state.on() || one.gap() < state.gap())) {
					state = one;
				}
			}
		}
		float to = share(state);
		if (state.on()) {
			toward = Incursion.sky(state);
		}
		share = level != where ? to : share + Mth.clamp(to - share, -A_TICK, A_TICK);
		where = level;
	}

	/**
	 * (Client) What turns the moon's own place in the sky's drawing (up its own way, {@code angle} along it, radians) to where it's seen: the unit way
	 * there {x, y, z} in that drawing; null while it's in its place.
	 */
	public static double @Nullable [] drawn(@Nullable Level level, double angle) {
		if (level == null || level != where || share <= 0.0F) {
			return null;
		}
		return inDrawing(drawn(at(angle), toward, share), angle);
	}

	/** {@code way} in the drawing's own terms: the sky's been turned a quarter to face east, and then {@code angle} up it. */
	static double[] inDrawing(Vec3 way, double angle) {
		double x = way.z, z = -way.x, c = Math.cos(angle), s = Math.sin(angle);
		return new double[] {x, way.y * c + z * s, z * c - way.y * s};
	}
}
