package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.SpaceView;
import com.jaymospowers.power.zfighter.farwatch.FarwatchJoining;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What a falling world takes from outside (Andy, 2026-12-25: "you should be able to destroy the planet approaching planet.
 * either with all the energy attacks like meteors and sprit bombs, any destructive attack on that tier"; and "you choose: push
 * it away, or break it").
 * <ul>
 * <li><b>Pushing</b>: a beam held on it. The easier way for a tired team ({@link #EASIER}), and the people on it live. Every push also throws it back a little.</li>
 * <li><b>Breaking</b>: any blast on its face, whoever's and whatever's, by the square of its size, so what counts is the big
 * ones: a Spirit Bomb, a full Meteor.</li>
 * <li><b>From the ground</b> of the world it's falling on, once it's closing in, a wave or a Spirit Bomb thrown at it in the sky
 * reaches it, for less.</li>
 * </ul>
 * The more of you there are the more it takes. What each player did is kept ({@link Falls.Fall#deeds}), for the sharing out after
 * ({@link Endings}).
 */
public final class Blows {
	// ---- tuning ----
	/** The blasts it takes to break it (the sum of their sizes squared), and the ticks of a plain fighter's beam to push it away. */
	static final float BREAK = 4000.0F, PUSH = 3000.0F;
	/** For each player on the server past the first, it takes this much more. */
	static final float EACH_MORE = 0.6F;
	/** Pushing is the easier way out (Andy's pick): a player's beam is worth this much more than a plain fighter's was, so one of them alone needs under a minute and a half of it. */
	static final float EASIER = 2.0F;
	/** From the ground, a blow is worth this share. */
	static final float FROM_GROUND = 0.35F;
	/** A full Meteor's blow (its blast is only the middle of it). */
	static final float METEOR = 420.0F;
	/** A blast this near its face is on it (blocks). */
	private static final double NEAR = 8.0;
	/** One blast never counts for more than this size, and one tick of a beam for no more than this ki. */
	private static final float MOST_BLAST = 16.0F, MOST_PUSH = 4.0F;
	/** Pushed all the way out, it was thrown back this much of its whole way along with it. */
	private static final double THROWN = 0.35;

	/** While a beam's own burst goes off on it: that pushes, and doesn't break. */
	private static boolean gently;

	private Blows() {
	}

	// ---------------------------------------------------------------- where it's met

	/** Where something going from {@code from} to {@code to} in {@code level}, {@code reach} ahead of its middle, meets a falling world's face, the nearest if there are two in the way; or null. */
	public static @Nullable Vec3 meets(ServerLevel level, Vec3 from, Vec3 to, double reach) {
		if (level.dimension() != SpaceFlight.DEEP_SPACE) {
			return null;
		}
		Vec3 found = null;
		for (Falls.Fall fall : Falls.all(level.getServer())) {
			Vec3 centre = Incursion.centre(fall.state()), at = centre == null ? null : meets(centre, fall.state().radius() + reach, from, to);
			if (at != null && (found == null || at.distanceToSqr(from) < found.distanceToSqr(from))) {
				found = at;
			}
		}
		return found;
	}

	/** Where the way from {@code from} to {@code to} first comes within {@code radius} of {@code centre}, or null. */
	static @Nullable Vec3 meets(Vec3 centre, double radius, Vec3 from, Vec3 to) {
		Vec3 off = from.subtract(centre), way = to.subtract(from);
		double c = off.lengthSqr() - radius * radius, a = way.lengthSqr(), b = off.dot(way);
		if (c <= 0.0) {
			return from;
		}
		double root = b * b - a * c;
		if (a < 1.0E-9 || b >= 0.0 || root < 0.0) {
			return null;
		}
		double t = (-b - Math.sqrt(root)) / a;
		return t <= 1.0 ? from.add(way.scale(t)) : null;
	}

	/** Whether something going {@code way} from {@code at} is on its way to the falling world in the sky of the world it's falling on. */
	public static boolean aimedAt(ServerLevel level, Vec3 at, Vec3 way) {
		Incursion.State state = Incursion.on(level);
		if (!state.closing() || way.lengthSqr() < 1.0E-9) {
			return false;
		}
		double settled = SpaceView.settled(level, at.y);
		return way.normalize().dot(Incursion.sky(state, settled, at)) >= Math.cos(Incursion.halfWidth(state, settled, at));
	}

	// ---------------------------------------------------------------- what it takes

	/** (From every blast) one on its face cracks it. */
	public static void explosion(ServerExplosion explosion) {
		ServerLevel level = explosion.level();
		if (gently || level.dimension() != SpaceFlight.DEEP_SPACE) {
			return;
		}
		int world = at(level, explosion.center());
		if (world != Incursion.NONE) {
			float size = Math.min(MOST_BLAST, explosion.radius());
			Entity by = explosion.getIndirectSourceEntity();
			crack(level.getServer(), world, by instanceof ServerPlayer player ? player : null, size * size);
		}
	}

	/** (From a Meteor's landing, over what its blast does) on its face, a blow by the square of its {@code charge} (0-1). */
	public static void meteor(ServerLevel level, @Nullable ServerPlayer by, Vec3 at, float charge) {
		int world = level.dimension() == SpaceFlight.DEEP_SPACE ? at(level, at) : Incursion.NONE;
		if (world != Incursion.NONE) {
			crack(level.getServer(), world, by, METEOR * charge * charge);
		}
	}

	/** Whose face {@code at} out in deep space is on (the world that one is falling on), or {@link Incursion#NONE}. */
	private static int at(ServerLevel space, Vec3 at) {
		for (Falls.Fall fall : Falls.all(space.getServer())) {
			Vec3 centre = Incursion.centre(fall.state());
			if (centre != null && at.distanceTo(centre) <= fall.state().radius() + NEAR) {
				return fall.state().target();
			}
		}
		return Incursion.NONE;
	}

	/** Runs {@code burst} without its blasts cracking the falling world. */
	public static void gently(Runnable burst) {
		boolean was = gently;
		gently = true;
		try {
			burst.run();
		} finally {
			gently = was;
		}
	}

	/** A blast thrown from the ground at the one falling on {@code level} gets there, worth {@code weight} before the distance takes its share. */
	public static void fromGround(ServerLevel level, ServerPlayer by, float weight) {
		crack(level.getServer(), Incursion.on(level).target(), by, weight * FROM_GROUND);
	}

	/** A tick of {@code by}'s beam in deep space, on whose face {@code at} is, {@code power} behind it (1 a plain fighter's). */
	public static void push(ServerLevel space, Vec3 at, ServerPlayer by, float power) {
		push(space.getServer(), at(space, at), by, Math.min(MOST_PUSH, power) * EASIER);
	}

	/** The same from the ground, at the one falling on {@code level}. */
	public static void pushFromGround(ServerLevel level, ServerPlayer by, float power) {
		push(level.getServer(), Incursion.on(level).target(), by, Math.min(MOST_PUSH, power) * EASIER * FROM_GROUND);
	}

	/** {@code by} at one of Halfday's lights ({@code town.ShoreThrowers}), throwing at the one falling on {@code level}: the light loses nothing on the way. */
	public static void pushThrown(ServerLevel level, ServerPlayer by, float power) {
		push(level.getServer(), Incursion.on(level).target(), by, Math.min(MOST_PUSH, power));
	}

	/** How much more it takes with this many on the server. */
	static float among(MinecraftServer server) {
		return 1.0F + EACH_MORE * Math.max(0, server.getPlayerList().getPlayerCount() - 1);
	}

	/** {@code weight} of pushing at the one falling on {@code world}. */
	static void push(MinecraftServer server, int world, @Nullable ServerPlayer by, float weight) {
		Incursion.State state = Incursion.state(server, world);
		if (!state.on() || weight <= 0.0F) {
			return;
		}
		// (its own champions may be pushing with them)
		float share = weight * Parley.help(server, world) / (PUSH * among(server) * LastIncursion.toughness(server, world));
		remember(server, world, by, share);
		if (by != null) {
			FarwatchJoining.struck(by, world, share, true);
		}
		Incursion.State now = state.at(Math.min(Incursion.FAR, state.gap() + share * THROWN * Incursion.FAR)).fought(Math.min(1.0F, state.pushed() + share), state.cracked());
		if (now.pushed() >= 1.0F) {
			Endings.pushedAway(server, now);
		} else {
			Incursion.fought(server, now);
		}
	}

	/** Somebody who's nobody's player hits the one falling on {@code world} (farwatch.FarwatchMeetings): a push. */
	public static void lend(MinecraftServer server, int world, float weight) {
		push(server, world, null, weight);
	}

	/**
	 * (Jaymo's Kingdoms, by name) The realms' people help against the world falling on the Overworld, pushing it off or
	 * cracking it ({@code breakIt}; on a living world, capped short of breaking it so none breaks silently without warning).
	 */
	public static boolean rulerHelp(MinecraftServer server, boolean breakIt, float weight) {
		Incursion.State state = Incursion.state(server, SpaceFlight.HOME);
		if (!state.on() || weight <= 0.0F) {
			return false;
		}
		if (!breakIt) {
			push(server, SpaceFlight.HOME, null, weight);
			return true;
		}
		if (state.what() == Incursion.Kind.LIVING) {
			float share = weight / (BREAK * among(server) * LastIncursion.toughness(server, SpaceFlight.HOME));
			float next = Math.min(0.85F, state.cracked() + share);
			if (next > state.cracked()) {
				Incursion.fought(server, state.fought(state.pushed(), next));
			}
			return true;
		}
		crack(server, SpaceFlight.HOME, null, weight);
		return true;
	}

	/** {@code weight} of breaking at the one falling on {@code world}. */
	static void crack(MinecraftServer server, int world, @Nullable ServerPlayer by, float weight) {
		Incursion.State state = Incursion.state(server, world);
		if (!state.on() || weight <= 0.0F) {
			return;
		}
		float share = weight / (BREAK * among(server) * LastIncursion.toughness(server, world));
		remember(server, world, by, share);
		if (by != null) {
			Parley.cracked(server, world, weight);
			Aftermath.breaks(server, world, by.getUUID(), share);
			FarwatchJoining.struck(by, world, share, false);
		}
		Incursion.State now = state.fought(state.pushed(), Math.min(1.0F, state.cracked() + share));
		if (now.cracked() >= 1.0F) {
			Endings.broken(server, now);
		} else {
			Incursion.fought(server, now);
		}
	}

	/** {@code by} has done {@code share} of the whole toward stopping the one falling on {@code world}. */
	static void remember(MinecraftServer server, int world, @Nullable ServerPlayer by, float share) {
		if (by != null) {
			Falls.change(server, world, f -> f.deed(by.getUUID(), share));
		}
	}
}
