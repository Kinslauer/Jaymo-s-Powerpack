package com.jaymoskingdoms.sailing;

import com.jaymoskingdoms.disasters.Storms;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * (0.7.18) The wind in a ship's sails: the world's own wind ({@link Storms}, the one that drives its storm cells), harder
 * in rain and hardest under a thunderstorm, and how much of it the sails catch on the ship's heading. With the wind
 * behind her she runs well; across it (a reach) she sails best; she can point up to about 45 degrees off it
 * (close-hauled), and head to wind she lies in irons, her sails flogging, and has to row or come about. (AlekiShips, MIT,
 * gave us the idea of points of sail; the numbers are our own.)
 */
public final class Winds {
	/** The wind's push on the sails, at the wind's least and at its most; the more in rain and under thunder. */
	static final float LEAST = 0.45F, MOST = 1.0F, RAIN = 0.15F, THUNDER = 0.35F;
	/**
	 * How much of the wind the sails catch, by the angle (degrees) between the way she heads and the way the wind blows:
	 * 0 is running before it, 180 straight into it. Between the points it's eased.
	 */
	static final float[] ANGLES = {0.0F, 30.0F, 60.0F, 90.0F, 110.0F, 125.0F, 135.0F, 140.0F};
	static final float[] CATCH = {0.85F, 1.0F, 1.0F, 0.8F, 0.55F, 0.3F, 0.05F, 0.0F};

	/** Her point of sail, for her captain. */
	public enum Point {
		RUNNING, BROAD_REACH, BEAM_REACH, CLOSE_HAULED, IN_IRONS;

		public Component label() {
			return Component.translatable("ship.jaymoskingdoms.point." + this.name().toLowerCase(java.util.Locale.ROOT));
		}
	}

	private Winds() {
	}

	/** What another world falling on this one adds to the wind on its last day, at its hardest ({@link Storms#pull}). */
	static final float PULLED = 0.8F;

	/** How hard the wind blows at (x, z) for a ship's sails (about 0.45 to 1.5; more under a falling world). */
	public static float strength(Level level, double x, double z) {
		return steady(level, x, z) + PULLED * Storms.pull(level);
	}

	/** The weather's own share of it: what a falling world's pull adds left out. */
	public static float steady(Level level, double x, double z) {
		float rain = Math.max(level.getRainLevel(1.0F), Storms.cover(level, x, z));
		// the sea's own weather: dead calm in the doldrums, harder in a squall
		return (LEAST + (MOST - LEAST) * Mth.clamp(Storms.windStrength(), 0.0F, 1.0F) + RAIN * rain + THUNDER * Storms.thunder(level, x, z))
			* SeaEvents.wind(level, x, z) * gust(level, x, z, Storms.windAngle());
	}

	/** The way the wind blows (flat, a unit long): what nobody steers drifts along it. */
	public static Vec3 way() {
		float a = Storms.windAngle();
		return new Vec3(Math.cos(a), 0.0, Math.sin(a));
	}

	/** The wind that takes a hat: this hard where it's stood in (strength times shelter: a storm's gusts), and all the way up at this much more. */
	static final float HAT_WIND = 1.35F, HAT_WIND_SPAN = 0.6F;

	/**
	 * (Powers' {@code Hats}, by reflection, server side) The wind hard enough at {@code who} to take a hat off a head or send one along
	 * the ground: which way, and how hard, a little to just under 1; 1 from a tornado in reach, which has it in from all round. Null when
	 * it isn't, or for anyone indoors.
	 */
	public static @org.jspecify.annotations.Nullable Vec3 hatWind(net.minecraft.world.entity.Entity who) {
		Level level = who.level();
		if (level.isClientSide()) {
			return null;
		}
		for (com.jaymoskingdoms.disasters.Tornado t : com.jaymoskingdoms.disasters.Tornadoes.active()) {
			double dx = t.x - who.getX(), dz = t.z - who.getZ(), d = Math.sqrt(dx * dx + dz * dz);
			if (d < t.pull() && d > 1.0E-3 && level.dimension() == Level.OVERWORLD && level.canSeeSky(who.blockPosition().above())) {
				return new Vec3(dx / d, 0.0, dz / d);
			}
		}
		float hard = strength(level, who.getX(), who.getZ());
		if (hard * CREST < HAT_WIND) {
			return null;
		}
		hard *= shelter(level, who.getX(), who.getY(), who.getZ());
		return hard < HAT_WIND ? null : way().scale(Mth.clamp(0.4F + 0.55F * (hard - HAT_WIND) / HAT_WIND_SPAN, 0.4F, 0.95F));
	}

	/** Powers' {@code HotAirBalloon.wind(Level, x, y, z)}: the wind by height with its gusts (null before it's looked up, or without Powers). */
	private static java.lang.invoke.@org.jspecify.annotations.Nullable MethodHandle layered;
	private static boolean lookedForLayers;

	/**
	 * The wind a balloon feels at a place: a different way at each height, harder in gusts. It is Jaymo's Powers' own balloon
	 * wind ({@code rough.HotAirBalloon}), read by reflection so airships, ferries and balloons share one sky; without Powers it
	 * is the sea's wind ({@link #way}).
	 */
	public static Vec3 aloft(Level level, double x, double y, double z) {
		if (!lookedForLayers) {
			lookedForLayers = true;
			try {
				layered = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.rough.HotAirBalloon"), "wind",
					java.lang.invoke.MethodType.methodType(Vec3.class, Level.class, double.class, double.class, double.class));
			} catch (ReflectiveOperationException e) {
				layered = null;
			}
		}
		if (layered != null) {
			try {
				return (Vec3) layered.invoke(level, x, y, z);
			} catch (Throwable e) {
				layered = null;
			}
		}
		return way();
	}

	/** The angle (degrees, 0 to 180) between a ship heading {@code yaw} and the way the wind blows. */
	public static float offWind(float yaw) {
		double fx = -Mth.sin(yaw * Mth.DEG_TO_RAD), fz = Mth.cos(yaw * Mth.DEG_TO_RAD);
		float a = Storms.windAngle();
		double dot = fx * Math.cos(a) + fz * Math.sin(a);
		return (float)Math.toDegrees(Math.acos(Mth.clamp(dot, -1.0, 1.0)));
	}

	/** How much of the wind her sails catch heading {@code yaw} (0 in irons to 1). */
	public static float catches(float yaw) {
		return catchesOff(offWind(yaw));
	}

	/** How much of the wind sails catch {@code angle} degrees off it. */
	private static float catchesOff(float angle) {
		for (int i = 1; i < ANGLES.length; i++) {
			if (angle <= ANGLES[i]) {
				float t = (angle - ANGLES[i - 1]) / (ANGLES[i] - ANGLES[i - 1]);
				return Mth.lerp(t, CATCH[i - 1], CATCH[i]);
			}
		}
		return 0.0F;
	}

	// ---- the client's own reading of it (gb-sails: how her sails are drawn) ------------------------------------------

	/** Client: the angle (degrees, 0 to 180) between a ship heading {@code yaw} and the wind as the client has it. */
	public static float clientOffWind(float yaw) {
		double fx = -Mth.sin(yaw * Mth.DEG_TO_RAD), fz = Mth.cos(yaw * Mth.DEG_TO_RAD);
		float a = Storms.clientWindAngle;
		double dot = fx * Math.cos(a) + fz * Math.sin(a);
		return (float)Math.toDegrees(Math.acos(Mth.clamp(dot, -1.0, 1.0)));
	}

	/** Client: how much of the wind her sails catch heading {@code yaw}. */
	public static float clientCatches(float yaw) {
		return catchesOff(clientOffWind(yaw));
	}

	/** Client: how hard the wind blows at (x, z) for her sails, as {@link #strength}. */
	public static float clientStrength(Level level, double x, double z) {
		float rain = Math.max(level.getRainLevel(1.0F), Storms.cover(level, x, z));
		return (LEAST + (MOST - LEAST) * Storms.clientWindStrength() + RAIN * rain + THUNDER * Storms.thunder(level, x, z)) * SeaEvents.wind(level, x, z)
			* gust(level, x, z, Storms.clientWindAngle) + PULLED * Storms.pull(level);
	}

	// ---- gusts and shelter (after Hoarfrost by Pocky, MIT: its living wind; our own code) -----------------------------

	/** Gusts and lulls: how much harder than steady a gust blows and how much a lull drops (shares), and their sizes. */
	static final float GUST = 0.35F, LULL = 0.3F;
	/** How far (blocks) a gust front reaches along the wind, how long (ticks) a gust takes to pass, and the slow swell under it. */
	static final double GUST_LENGTH = 48.0, GUST_TICKS = 140.0, SWELL_TICKS = 1900.0;

	/**
	 * The wind's living share at (x, z) now: a little over 1 in a gust, under it in a lull. Gusts roll downwind across the
	 * land (a front at one place reaches the next a little later), over a slow swell of busier and quieter spells. Both sides
	 * work it out from the game time, so the client's flags and sounds feel the same gust as the server's sails.
	 */
	public static float gust(Level level, double x, double z, float angle) {
		double t = level.getGameTime();
		double along = x * Math.cos(angle) + z * Math.sin(angle);
		double front = Math.sin((t / GUST_TICKS - along / GUST_LENGTH) * Math.PI * 2.0)
			+ 0.5 * Math.sin((t / (GUST_TICKS * 0.37) - along / (GUST_LENGTH * 0.45)) * Math.PI * 2.0 + 1.3);
		double swell = 0.5 + 0.5 * Math.sin(t / SWELL_TICKS * Math.PI * 2.0 + 0.7);
		double g = front / 1.5 * (0.4 + 0.6 * swell);
		return (float)(g >= 0.0 ? 1.0 + GUST * g : 1.0 + LULL * g);
	}

	/** Shelter: the share of the wind under a roof, how far behind a rise its lee reaches (times its height), and the samples upwind. */
	static final float ROOF = 0.15F, CREST = 1.25F;
	static final double LEE_REACH = 5.0;
	static final int[] UPWIND_SAMPLES = {3, 6, 10, 15, 22, 30};
	/** Standing this many blocks over the ground upwind is a crest, out in the full wind. */
	static final double CREST_RISE = 5.0;

	/**
	 * How much of the open wind reaches (x, y, z), 0.15 to 1.25: next to nothing under a roof; little in the lee of a hill,
	 * wall or wood upwind (the higher it rises over you, the farther behind it the calm reaches); the full wind in the open;
	 * a bit more on a crest above the land upwind. It reads the land's height map (trees count), never loads a chunk: one not
	 * made and loaded yet counts as open land ({@link com.jaymoskingdoms.Loaded#made}: hasChunk is also true of a chunk only
	 * scheduled, and reading that one held the server thread while it was made).
	 */
	public static float shelter(Level level, double x, double y, double z) {
		BlockPos at = BlockPos.containing(x, y, z);
		if (!com.jaymoskingdoms.Loaded.made(level, at)) {
			return 1.0F;
		}
		if (!level.canSeeSky(at.above())) {
			return ROOF;
		}
		Vec3 way = level.isClientSide() ? new Vec3(Math.cos(Storms.clientWindAngle), 0.0, Math.sin(Storms.clientWindAngle)) : way();
		double share = 1.0, ground = 0.0;
		int counted = 0;
		for (int d : UPWIND_SAMPLES) {
			int sx = Mth.floor(x - way.x * d), sz = Mth.floor(z - way.z * d);
			if (!com.jaymoskingdoms.Loaded.made(level, sx, sz)) {
				continue;
			}
			int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, sx, sz);
			ground += top;
			counted++;
			double rise = top - y;
			if (rise > 0.5) {
				share = Math.min(share, Mth.clamp(d / (LEE_REACH * rise), 0.0, 1.0));
			}
		}
		if (share >= 1.0 && counted > 0 && y - ground / counted >= CREST_RISE) {
			return CREST;
		}
		return (float)Math.max(share, ROOF);
	}

	public static Point point(float yaw) {
		float angle = offWind(yaw);
		if (angle < 35.0F) {
			return Point.RUNNING;
		}
		if (angle < 80.0F) {
			return Point.BROAD_REACH;
		}
		if (angle < 105.0F) {
			return Point.BEAM_REACH;
		}
		return angle < 137.0F ? Point.CLOSE_HAULED : Point.IN_IRONS;
	}

	/** Where the wind blows from, as a compass word. */
	public static Component from() {
		float a = Storms.windAngle();
		return Storms.direction(0.0, 0.0, -Math.cos(a), -Math.sin(a));
	}

	/** How hard it blows, as a word: calm, light, fresh, strong, a gale. */
	public static Component word(float strength) {
		String w = strength < 0.15F ? "calm" : strength < 0.62F ? "light" : strength < 0.85F ? "fresh" : strength < 1.15F ? "strong" : "gale";
		return Component.translatable("ship.jaymoskingdoms.wind." + w);
	}
}
