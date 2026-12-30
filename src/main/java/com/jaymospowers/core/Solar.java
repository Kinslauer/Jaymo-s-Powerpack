package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.dimmet.Dimmet;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * The solar system as the game keeps time by it ({@code docs/Solar-Day-Plan.md}; Andy, 2026-12-06: "realistic day and night
 * depending on where the sun is", "the rotation can be scaled off that realistically"). Both sides; nothing is kept or sent.
 * <p>
 * <b>Each world's own day.</b> Home's day is the game's 24,000 ticks. A far world's day is stretched over its own length
 * ({@link #dayLength}) by its dimension's day timeline ({@code data/jaymospowers/timeline/<world>_day.json}), still on home's
 * clock, so the sun, the sky light, the mobs and the beds there all follow it. {@link #dayTime} is the same moment read as a
 * time of a 24,000-tick day, for code that asks "is it night?" anywhere.
 * <ul>
 * <li>The Pale Moon keeps one face to home, so its day is its month: the moon's eight phases, eight home days.</li>
 * <li>The Verdant World keeps one face to the blue giant: a day the length of its turn round the giant (Kepler, from the
 * Pale Moon's orbit and the giant's size at home's density): 46 minutes of day and 46 of night (Andy: "46+46").</li>
 * <li>The giant's ring goes round it just over its clouds: about 2.2 home days.</li>
 * <li>Rustfall and Glacia spin freely, as fast at their equators as home does: smaller, so quicker (radius 75 and 85
 * against home's 250 in deep space). Andy, of their 3-minute days: "keep them".</li>
 * <li>Solmere, out past the rest, turns slowly: a day half as long again as home's.</li>
 * </ul>
 * <p>
 * <b>The Pale Moon's pull</b> (Andy: "that moon's proximity should actually change tide for darktide's abilities and
 * otherwise, like the real world"). The moon is the Pale Moon. It goes round home's sky on the eight-day month that Jaymo's
 * Kingdoms draws it on ({@code SunMoon.elongation}: the same numbers, {@link #MONTH_TICKS} and {@link #PHASE_CENTRE}), and it
 * swings nearer and farther ({@link #moonDistance}) on a slightly shorter cycle ({@link #NEAR_FAR_TICKS}). The tide
 * ({@link #tideHeight}) is the real one: the moon's pull with the cube of its distance, the sun's at {@link #SUN_PULL} of it,
 * each raising two high waters a day (overhead and underfoot). New and full moon pull together (spring tides), the half
 * moons across each other (neaps), and a spring tide with the moon at its nearest is a king tide ({@link #kingTide}).
 * <p>
 * On the far worlds: the Verdant World's giant never moves in its sky, so its sea stands high and never turns; Rustfall and
 * Glacia have no moon, only the sun's small tide; the Pale Moon, deep space and the worlds with no day have none.
 */
public final class Solar {
	// ---- tuning ----
	/** Home's day (ticks). */
	public static final long HOME_DAY = 24000L;
	/**
	 * The far worlds' days (ticks), by dimension; any world not listed keeps home's. Their day timelines are written to match
	 * by {@code tools/gen_far_days.py}: keep the two in step. Each but the Pale Moon runs on a clock of its own
	 * ({@code world_clock/<world>.json}), so sleeping there wakes at that world's morning.
	 */
	static final long MOON_DAY = 192000L, VERDANT_DAY = 110400L, RING_DAY = 52800L, RUSTFALL_DAY = 7200L, GLACIA_DAY = 8160L, SOLMERE_DAY = 36000L;
	/**
	 * The Pale Moon runs on home's clock, in step with the moon's phases: its noon (the side facing home in full sun) falls on
	 * home's full-moon midnight (clock 18,000), so its day is moved this far back against home's clock.
	 */
	static final long MOON_SHIFT = 18000L - 6000L * MOON_DAY / HOME_DAY;

	/** The moon's month (ticks: its eight phases) and the clock time of a full moon's midnight, as Kingdoms' {@code SunMoon} has them. */
	public static final long MONTH_TICKS = 8L * HOME_DAY, PHASE_CENTRE = 18000L;
	/**
	 * The moon's near-far cycle (ticks): 7.4 home days against the 8-day month, the real ratio (27.55 to 29.53 days) set so a
	 * king tide comes round about twice in the 84-day Seasons year, as it does about twice in a real one.
	 */
	public static final long NEAR_FAR_TICKS = 177600L;
	/** The moon's middle distance from home (blocks, as in deep space) and how far it swings either way (the real orbit's 0.055). */
	public static final double MOON_DISTANCE = 580.0, MOON_SWING = 0.055;
	/** The sun's pull on the sea against the moon's (the real ratio). */
	public static final double SUN_PULL = 0.46;
	/** A spring tide's height at the moon's middle distance: moon and sun together. */
	public static final double SPRING = 1.0 + SUN_PULL;
	/**
	 * A king tide: high waters running at least this high ({@link #homeRange}), which takes a spring tide with the moon well
	 * inside its middle distance (an ordinary spring tide is {@link #SPRING}; the most a nearest moon at new or full gives is
	 * 1.65). That comes round about every 48 home days, as king tides on two months' full (or new) moons running.
	 */
	public static final double KING_RANGE = 1.62;
	/** Slack water: the sea is turning while it moves less than {@link #SLACK} over {@link #SLACK_TICKS} either side of now. */
	static final long SLACK_TICKS = 300L;
	static final double SLACK = 0.06;
	/**
	 * The most an ordinary spring tide moves over {@link #SLACK_TICKS} either side of now: its height times the turn of its
	 * two high waters a moon day (24,000 x 8/7 ticks) over that span.
	 */
	static final double SPRING_FLOW = SPRING * 2.0 * Math.PI * (2.0 * SLACK_TICKS) / (HOME_DAY * 8.0 / 7.0 / 2.0);
	/** The sun's small tide on a world with no moon: its pull at that world's distance from the sun, against home's (star map, cubed). */
	static final double RUSTFALL_SUN = SUN_PULL * 0.37, GLACIA_SUN = SUN_PULL * 0.19;
	/** The Verdant World's sea, held up under the giant that never moves in its sky (tide height, steady). */
	static final double VERDANT_STANDING = SPRING;

	public static final ResourceKey<Level> MOON = key("moon"), RUSTFALL = key("rustfall"), GLACIA = key("glacia"),
		VERDANT = key("verdant_world"), RING = key("giant_ring"), DEEP_SPACE = key("deep_space"), SOLMERE = key("solmere");

	private static final Map<ResourceKey<Level>, Long> DAYS = Map.of(MOON, MOON_DAY, VERDANT, VERDANT_DAY, RING, RING_DAY,
		RUSTFALL, RUSTFALL_DAY, GLACIA, GLACIA_DAY, SOLMERE, SOLMERE_DAY);

	private Solar() {
	}

	private static ResourceKey<Level> key(String path) {
		return ResourceKey.create(Registries.DIMENSION, JaymosPowers.id(path));
	}

	// ---------------------------------------------------------------- days

	/** How long a day is on {@code level} (ticks). */
	public static long dayLength(Level level) {
		return dayLength(level.dimension());
	}

	public static long dayLength(ResourceKey<Level> dimension) {
		return DAYS.getOrDefault(dimension, HOME_DAY);
	}

	/** Whether {@code dimension} has a day of its own under the sun: home and the far worlds with a day (not deep space). */
	public static boolean hasDay(ResourceKey<Level> dimension) {
		return dimension == Level.OVERWORLD || DAYS.containsKey(dimension);
	}

	/** Whether it is day on {@code level} (its sun up), by its own day: {@link #dayTime} before sunset. */
	public static boolean isDay(Level level) {
		return dayTime(level) < HOME_DAY / 2L;
	}

	/**
	 * How big the sun looks from {@code dimension} against home's (Andy: "true sizes"), by the star map's orbits: the Pale
	 * Moon goes round with home (1), Rustfall 0.72, Glacia 0.58, the Verdant World and the giant's ring 0.49. Everywhere
	 * else, home's 1.
	 */
	public static double sunSize(ResourceKey<Level> dimension) {
		if (dimension == RUSTFALL) {
			return HOME_ORBIT / RUSTFALL_ORBIT;
		}
		if (dimension == GLACIA) {
			return HOME_ORBIT / GLACIA_ORBIT;
		}
		return dimension == VERDANT || dimension == RING ? HOME_ORBIT / VERDANT_ORBIT : 1.0;
	}

	/**
	 * The time of day on {@code level}, read as a time of a 24,000-tick day (0 sunrise, 6000 noon, 12000 sunset, 18000
	 * midnight): on home the clock's own time of day, on a far world the same share of that world's day.
	 */
	public static long dayTime(Level level) {
		long length = dayLength(level);
		return dayTime(level.getDefaultClockTime() - (level.dimension() == MOON ? MOON_SHIFT : 0L), length);
	}

	public static long dayTime(long clock, long dayLength) {
		return Math.floorMod(clock, dayLength) * HOME_DAY / dayLength;
	}

	// ---------------------------------------------------------------- the system

	/**
	 * The one layout of the solar system (Andy's solar-day-6 picks, 2026-12-09) that home's night sky ({@code SkyPlanets},
	 * {@code PodScope}), deep space ({@code SpaceFlight.planet}) and the pod's star map ({@code ZFighterStarMapScreen}) all
	 * read, so a world's light, its place in deep space and its place on the map stand the same way from home.
	 * <p>
	 * Each far world's place on home's sky, by destination index ({@code ZFighterSpace.MOON} to {@code VERDANT}): right
	 * ascension (degrees east of the sun along its path, so a world at 180 is up at midnight) and declination (degrees off
	 * that path), at clock 0: the worlds go round the sun from there ({@link #mapPlace}, {@link #skyRa}), and deep space is the
	 * star map laid out round the sun ({@link #SCALE}). The Pale Moon's
	 * row is not used: it is the moon in home's sky, at {@link #elongation}. Cinder is the evening star (Andy: "30 degrees
	 * east of the sun"): an inner world (its orbit {@link #CINDER_ORBIT} inside home's) is never more than 34 degrees from the
	 * sun. It starts as the evening star, low in the west at dusk; going round inside home's orbit it passes between home and
	 * the sun and comes out as the morning star, low in the east before dawn, and back again (once every 6.2 home days).
	 */
	public static final float[][] SKY = {
		{128.0F, 38.0F}, {205.0F, 24.0F}, {245.0F, 46.0F}, {30.0F, 14.0F}, {190.0F, 62.0F}, {105.0F, 22.0F},
	};
	/** The Hollow's right ascension, out past the last of the orbits (deep space and the map). */
	public static final double HOLLOW_RA = 290.0;
	/** Solmere's, farthest out of all, in the sun's glare as home sees it. */
	public static final double SOLMERE_RA = 335.0;
	/**
	 * Orbits round the sun on the star map (map pixels): home, Cinder, Rustfall, Glacia, the Verdant World's (where its blue
	 * giant goes round, with the Verdant World round the giant), and where the still things stand off the sun (the Maw
	 * outside Glacia's orbit, the Hollow past the outer orbits). The Pale Moon's round home and the Verdant
	 * World's round the giant.
	 */
	public static final double HOME_ORBIT = 46.0, CINDER_ORBIT = 26.0, RUSTFALL_ORBIT = 64.0, GLACIA_ORBIT = 80.0, VERDANT_ORBIT = 94.0,
		MAW_ORBIT = 87.0, HOLLOW_ORBIT = 95.0, SOLMERE_ORBIT = 100.0, MOON_ORBIT = 11.0, GIANT_MOON_ORBIT = 15.0;
	/** Index for the Hollow in {@link #mapPlace} (it is no destination). */
	public static final int HOLLOW = -2;

	/** Blocks of deep space to a pixel of the star map: deep space is laid out round the sun as the map is (Andy: "Sun at the middle"). */
	public static final double SCALE = 30.0;
	/** How many times faster than real the worlds go round the sun (Andy: "Faster, to see it"). */
	public static final double ORBIT_SPEEDUP = 10.0;
	/** Home's year round the sun (ticks): the 84-day Seasons year, {@link #ORBIT_SPEEDUP} times faster (8.4 home days). */
	public static final double YEAR = 84.0 * HOME_DAY / ORBIT_SPEEDUP;

	/** How long one time round the sun takes at {@code orbit} (map pixels; ticks), by Kepler's third law from home's {@link #YEAR}. */
	public static double period(double orbit) {
		return YEAR * Math.pow(orbit / HOME_ORBIT, 1.5);
	}

	/** The orbit round the sun of {@code index} (map pixels), for the worlds that go round it: home, Cinder, Rustfall, Glacia and the blue giant; NaN for the rest. */
	public static double orbit(int index) {
		return switch (index) {
			case ZFighterSpace.HOME_INDEX -> HOME_ORBIT;
			case ZFighterSpace.CINDER -> CINDER_ORBIT;
			case ZFighterSpace.RUSTFALL -> RUSTFALL_ORBIT;
			case ZFighterSpace.GLACIA -> GLACIA_ORBIT;
			case ZFighterSpace.GIANT -> VERDANT_ORBIT;
			default -> Double.NaN;
		};
	}

	/**
	 * Where {@code index} (a destination index, {@code ZFighterSpace.GIANT}, {@code REEF}, {@code HOME_INDEX} or {@link
	 * #HOLLOW}) sits on the star map at home clock time {@code clock}: {x, z} in map pixels off the sun (x east, z south, as
	 * deep space is; {@link #SCALE} blocks a pixel there). Home, Cinder, Rustfall, Glacia and the blue giant go round the sun
	 * ({@link #period}, all the same way), each starting at clock 0 from the place home saw it at its right ascension in
	 * {@link #SKY}. The Pale Moon goes round home on its month ({@link #elongation}, from the sun as home sees it) and the
	 * Verdant World round its giant once a Verdant day (it keeps one face to it). The Maw, the Hollow and Solmere hold still
	 * against the sun (Andy: "Still against the sun"). The Black Reef is the middle of a map of its own. Null for an index with no place.
	 */
	public static double[] mapPlace(int index, long clock) {
		com.jaymospowers.power.zfighter.farshore.ShoreWorld shore = com.jaymospowers.power.zfighter.farshore.ShoreWorld.of(index);
		if (shore != null) {
			// (on a map of its own, round the red sun)
			net.minecraft.world.phys.Vec3 at = shore.centre(clock).subtract(com.jaymospowers.power.zfighter.farshore.FarShore.SUN);
			return new double[] {at.x / SCALE, at.z / SCALE};
		}
		com.jaymospowers.power.zfighter.others.OtherSun other = com.jaymospowers.power.zfighter.others.OtherSun.of(index);
		if (other != null) {
			// (and each of these on its own)
			return new double[] {(other.centre.x - other.sun.x) / SCALE, (other.centre.z - other.sun.z) / SCALE};
		}
		double orbit = orbit(index);
		if (!Double.isNaN(orbit)) {
			double a = start(index) + Math.PI * 2.0 * (clock / period(orbit) % 1.0);
			return new double[] {Math.sin(a) * orbit, Math.cos(a) * orbit};
		}
		if (index == ZFighterSpace.MOON) {
			double[] home = mapPlace(ZFighterSpace.HOME_INDEX, clock);
			double e = sunBearing(clock) + Math.toRadians(elongation(clock));
			return new double[] {home[0] + Math.sin(e) * MOON_ORBIT, home[1] + Math.cos(e) * MOON_ORBIT};
		}
		if (index == ZFighterSpace.VERDANT) {
			double[] giant = mapPlace(ZFighterSpace.GIANT, clock);
			double a = Math.PI * 2.0 * Math.floorMod(clock, VERDANT_DAY) / VERDANT_DAY;
			return new double[] {giant[0] + Math.sin(a) * GIANT_MOON_ORBIT, giant[1] + Math.cos(a) * GIANT_MOON_ORBIT};
		}
		return still(index);
	}

	/** Where a world that goes round the sun was at clock 0 (radians, the way {@code atan2(x, z)} goes): where home saw it then. */
	private static double start(int index) {
		if (index == ZFighterSpace.HOME_INDEX) {
			return Math.PI;
		}
		int sky = index == ZFighterSpace.GIANT ? ZFighterSpace.VERDANT : index;
		double[] p = seen(SKY[sky][0], orbit(index), index == ZFighterSpace.CINDER);
		return Math.atan2(p[0], p[1]);
	}

	/** The places that hold still: the Maw, Solmere and the Hollow against the sun, the Black Reef in the middle of its own dark; null for any other. */
	private static double[] still(int index) {
		return switch (index) {
			case ZFighterSpace.MAW -> seen(SKY[ZFighterSpace.MAW][0], MAW_ORBIT, false);
			case ZFighterSpace.REEF -> new double[] {0.0, 0.0};
			case ZFighterSpace.DIMMET -> new double[] {(Dimmet.CENTRE.x - Hollow.REEF.x) / SCALE, (Dimmet.CENTRE.z - Hollow.REEF.z) / SCALE};
			case ZFighterSpace.SOLMERE -> seen(SOLMERE_RA, SOLMERE_ORBIT, false);
			case HOLLOW -> seen(HOLLOW_RA, HOLLOW_ORBIT, false);
			default -> null;
		};
	}

	/** Which way the sun is from home at {@code clock} (radians, the way {@code atan2(x, z)} goes, on the map and in deep space). */
	public static double sunBearing(long clock) {
		double[] home = mapPlace(ZFighterSpace.HOME_INDEX, clock);
		return Math.atan2(-home[0], -home[1]);
	}

	/**
	 * Where {@code index}'s light is on home's sky at {@code clock}: its right ascension (degrees east of the sun, 0-360), from
	 * where it and home are on their orbits; its declination stays {@link #SKY}'s. The Pale Moon's is {@link #elongation}; the
	 * Verdant World's light is its blue giant's. At clock 0 it is {@link #SKY}'s right ascension.
	 */
	public static double skyRa(int index, long clock) {
		if (index == ZFighterSpace.MOON) {
			return elongation(clock);
		}
		double[] home = mapPlace(ZFighterSpace.HOME_INDEX, clock);
		double[] p = mapPlace(index == ZFighterSpace.VERDANT ? ZFighterSpace.GIANT : index, clock);
		if (p == null) {
			return 0.0;
		}
		double degrees = Math.toDegrees(Math.atan2(p[0] - home[0], p[1] - home[1]) - sunBearing(clock));
		return ((degrees % 360.0) + 360.0) % 360.0;
	}

	/**
	 * How far {@code index} is from home on average over the years (map pixels): for a world on an orbit, the root of the two
	 * orbits' squares (the mean of the near and far ways); for a still place, its distance from the sun likewise. The Pale
	 * Moon's is 0 (it goes with home) and the Verdant World's is its giant's.
	 */
	public static double meanFromHome(int index) {
		if (index == ZFighterSpace.MOON || index == ZFighterSpace.HOME_INDEX) {
			return 0.0;
		}
		int at = index == ZFighterSpace.VERDANT ? ZFighterSpace.GIANT : index;
		double orbit = orbit(at);
		if (Double.isNaN(orbit)) {
			double[] p = still(at);
			if (p == null) {
				return 0.0;
			}
			orbit = Math.hypot(p[0], p[1]);
		}
		return Math.hypot(orbit, HOME_ORBIT);
	}

	/**
	 * The point at {@code orbit} off the sun that home sees at right ascension {@code ra} (degrees): where the line out of
	 * home that way meets the orbit. An inner orbit is met twice; {@code near} takes the nearer meeting.
	 */
	static double[] seen(double ra, double orbit, boolean near) {
		double ux = Math.sin(Math.toRadians(ra)), uz = Math.cos(Math.toRadians(ra));
		double hz = -HOME_ORBIT;
		// |home + t u| = orbit: t^2 + 2 t (home . u) + |home|^2 - orbit^2 = 0
		double b = hz * uz, c = HOME_ORBIT * HOME_ORBIT - orbit * orbit;
		double root = Math.sqrt(Math.max(0.0, b * b - c));
		double t = near && -b - root > 0.0 ? -b - root : -b + root;
		return new double[] {t * ux, hz + t * uz};
	}

	/**
	 * How far far world {@code world}'s picture is slid (a share of its width, 0-1) when seen from {@code look} (the flat
	 * direction from the world's middle out to the one looking), at home clock time {@code clock}: in deep space (Andy: "at their real day lengths"). Rustfall and Glacia spin on their own days; the Pale Moon keeps
	 * one face to home and the Verdant World one face to its giant ({@code towards}, the flat direction from the world to
	 * what it faces); Cinder, the Maw and the Black Reef have no day and stand still. NaN for a world whose picture is not slid.
	 */
	public static double turned(int world, double lookX, double lookZ, double towardsX, double towardsZ, long clock, float partial) {
		double view = Math.atan2(lookX, lookZ);
		double ref = spin(world, towardsX, towardsZ, clock, partial);
		// the picture shows half the ball, so it comes round again every half turn
		return Double.isNaN(ref) ? Double.NaN : ((view - ref) / Math.PI % 1.0 + 1.0) % 1.0;
	}

	/**
	 * The clock far world {@code world} turns by, read from {@code level} (any level: the clocks are kept for the whole server
	 * and sent to every player): Rustfall, Glacia and Solmere have clocks of their own, which sleeping there moves on, so their
	 * turn in deep space keeps step with the day on their ground. Every other world goes by {@code homeClock}.
	 */
	public static long ownClock(Level level, int world, long homeClock) {
		ResourceKey<Level> dimension = switch (world) {
			case ZFighterSpace.RUSTFALL -> RUSTFALL;
			case ZFighterSpace.GLACIA -> GLACIA;
			case ZFighterSpace.SOLMERE -> SOLMERE;
			default -> null;
		};
		if (dimension == null) {
			return homeClock;
		}
		return level.registryAccess().get(ResourceKey.create(Registries.WORLD_CLOCK, dimension.identifier()))
			.map(clock -> level.clockManager().getInstance(clock).totalTicks()).orElse(homeClock);
	}

	/**
	 * How far far world {@code world} has turned round its north-south line (radians, the way {@code atan2(x, z)} goes) at home
	 * clock time {@code clock}, as {@link #turned} has it; NaN for a world that has no turn.
	 */
	public static double spin(int world, double towardsX, double towardsZ, long clock, float partial) {
		return switch (world) {
			case ZFighterSpace.RUSTFALL -> Math.PI * 2.0 * (Math.floorMod(clock, RUSTFALL_DAY) + partial) / RUSTFALL_DAY;
			case ZFighterSpace.GLACIA -> Math.PI * 2.0 * (Math.floorMod(clock, GLACIA_DAY) + partial) / GLACIA_DAY;
			case ZFighterSpace.SOLMERE -> Math.PI * 2.0 * (Math.floorMod(clock, SOLMERE_DAY) + partial) / SOLMERE_DAY;
			case ZFighterSpace.MOON, ZFighterSpace.VERDANT -> Math.atan2(towardsX, towardsZ);
			case ZFighterSpace.CINDER, ZFighterSpace.MAW,
				ZFighterSpace.REEF, ZFighterSpace.DIMMET -> 0.0;
			default -> Double.NaN;
		};
	}

	// ---------------------------------------------------------------- the moon

	/** How far the moon has gone round from the sun (degrees east of it, 0-360) at home clock time {@code clock}: 180 at full. */
	public static double elongation(long clock) {
		double degrees = 180.0 + 360.0 * (clock - PHASE_CENTRE) / MONTH_TICKS;
		return ((degrees % 360.0) + 360.0) % 360.0;
	}

	/** The moon's distance from home (blocks) at home clock time {@code clock}: nearest at 0 on its near-far cycle. */
	public static double moonDistance(long clock) {
		double turn = 2.0 * Math.PI * Math.floorMod(clock, NEAR_FAR_TICKS) / NEAR_FAR_TICKS;
		return MOON_DISTANCE * (1.0 - MOON_SWING * Math.cos(turn));
	}

	/** How near the moon is, from -1 (its farthest) to 1 (its nearest). */
	public static double moonNearness(long clock) {
		return (MOON_DISTANCE - moonDistance(clock)) / (MOON_DISTANCE * MOON_SWING);
	}

	/** The moon's pull against its pull at its middle distance (the cube of the distance: 0.85 to 1.19). */
	public static double moonPull(long clock) {
		double d = MOON_DISTANCE / moonDistance(clock);
		return d * d * d;
	}

	// ---------------------------------------------------------------- the tide

	/**
	 * The height of the sea at home clock time {@code clock}, at home: about -1.65 to +1.65 at a king tide, ±{@link #SPRING}
	 * at an ordinary spring tide, about ±0.54 at a neap. Two high waters a moon day, with the moon overhead and underfoot.
	 */
	public static double homeTide(long clock) {
		double sun = 2.0 * Math.PI * (clock - 6000L) / (double) HOME_DAY;
		double moon = sun - Math.toRadians(elongation(clock));
		return moonPull(clock) * Math.cos(2.0 * moon) + SUN_PULL * Math.cos(2.0 * sun);
	}

	/** How big the tides run today at home: the height a high water reaches now (moon and sun together or across). */
	public static double homeRange(long clock) {
		double phase = Math.toRadians(elongation(clock));
		double moon = moonPull(clock);
		// the two bulges add as two waves of the same beat, set apart by twice the moon's angle from the sun
		return Math.sqrt(moon * moon + SUN_PULL * SUN_PULL + 2.0 * moon * SUN_PULL * Math.cos(2.0 * phase));
	}

	/** The sea's height on {@code level} now (see {@link #homeTide}); 0 where there is no tide. */
	public static double tideHeight(Level level) {
		return tideHeight(level, level.getOverworldClockTime());
	}

	static double tideHeight(Level level, long clock) {
		ResourceKey<Level> where = level.dimension();
		if (where == VERDANT) {
			return VERDANT_STANDING;
		}
		if (where == RUSTFALL || where == GLACIA) {
			double sun = 2.0 * Math.PI * dayTime(level.getDefaultClockTime(), dayLength(where)) / HOME_DAY;
			return (where == RUSTFALL ? RUSTFALL_SUN : GLACIA_SUN) * Math.cos(2.0 * sun);
		}
		if (!tidal(level)) {
			return 0.0;
		}
		return homeTide(clock);
	}

	/** Whether {@code level}'s sea rises and falls at all: home's and those answering home's moon, and Rustfall's and Glacia's small sun tides. */
	public static boolean turns(Level level) {
		ResourceKey<Level> where = level.dimension();
		return where == RUSTFALL || where == GLACIA || tidal(level);
	}

	/** Whether {@code level}'s sea answers home's moon: home, and any other world with a day but no tide of its own. */
	public static boolean tidal(Level level) {
		ResourceKey<Level> where = level.dimension();
		return !level.dimensionType().hasFixedTime() && where != MOON && where != RING && where != DEEP_SPACE;
	}

	/** The tide on {@code level} as a share of an ordinary spring high water: 0 at mid-tide or below, 1 at spring high, up to about 1.13 at a king tide. */
	public static double tideStrength(Level level) {
		return Math.max(0.0, tideHeight(level)) / SPRING;
	}

	/** Whether the sea on {@code level} is rising (the flood); false on the ebb, at slack water and where it never turns. */
	public static boolean flooding(Level level) {
		return turning(level) > 0;
	}

	/** Whether the sea on {@code level} is falling (the ebb). */
	public static boolean ebbing(Level level) {
		return turning(level) < 0;
	}

	/** 1 rising, -1 falling, 0 at slack water (the turn) or where it doesn't move. */
	static int turning(Level level) {
		ResourceKey<Level> where = level.dimension();
		if (where == VERDANT) {
			return 0;
		}
		long clock = level.getOverworldClockTime();
		double change = tideHeight(level, clock + SLACK_TICKS) - tideHeight(level, clock - SLACK_TICKS);
		// (the far worlds' sun tide is small: any change at all is a turn of it)
		double still = (where == RUSTFALL || where == GLACIA) ? 0.0 : SLACK;
		return change > still ? 1 : change < -still ? -1 : 0;
	}

	/**
	 * How fast the sea on {@code level} is moving just now: 0 at slack water (and where it never turns), 1 at the middle of
	 * an ordinary spring tide's flood or ebb, a little more at a king tide's, about 0.4 at a neap's.
	 */
	public static double tideFlow(Level level) {
		if (level.dimension() == VERDANT) {
			return 0.0;
		}
		long clock = level.getOverworldClockTime();
		double change = Math.abs(tideHeight(level, clock + SLACK_TICKS) - tideHeight(level, clock - SLACK_TICKS));
		return change / SPRING_FLOW;
	}

	/** Drowned at night on a high tide come up this many times as often, and at a king tide this many (T4). */
	static final float DROWNED_HIGH = 1.5F, DROWNED_KING = 2.5F;
	/** A high tide, for the drowned: the sea at this share of a spring high water or more (as Darktide's high tide). */
	static final double HIGH_WATER = 0.6;

	/** How many times as often drowned rise out of the sea on {@code level} now: more on a high tide at night, most at a king tide. */
	public static float drownedTide(Level level) {
		long time = dayTime(level);
		if (time < 13000L || time >= 23000L || tideStrength(level) < HIGH_WATER) {
			return 1.0F;
		}
		return kingTide(level) ? DROWNED_KING : DROWNED_HIGH;
	}

	/** Tides run this high or more ({@link #homeRange}) for a day or so either side of new and full moon: the spring tides. */
	public static final double SPRING_RANGE = 1.3;

	/** Whether {@code level}'s sea is on its spring tides (new or full moon, the big tides; a king tide is one too). */
	public static boolean springTide(Level level) {
		return tidal(level) && homeRange(level.getOverworldClockTime()) >= SPRING_RANGE;
	}

	// ---------------------------------------------------------------- the tide table

	/** How far ahead (ticks) the tide table looks, and how finely: high water, and the next king tide. */
	static final long HIGH_WATER_AHEAD = 16000L, HIGH_WATER_STEP = 50L, KING_AHEAD = 120L * HOME_DAY, KING_STEP = 500L;

	/** Home clock time of the next high water at home after {@code clock} (within {@link #HIGH_WATER_AHEAD}), or -1. */
	public static long nextHighWater(long clock) {
		double before = homeTide(clock), now = homeTide(clock + HIGH_WATER_STEP);
		for (long t = clock + HIGH_WATER_STEP; t <= clock + HIGH_WATER_AHEAD; t += HIGH_WATER_STEP) {
			double after = homeTide(t + HIGH_WATER_STEP);
			if (now > before && now >= after) {
				return t;
			}
			before = now;
			now = after;
		}
		return -1L;
	}

	/** Whether home's tides run on their springs at home clock time {@code clock} (see {@link #springTide(Level)}). */
	public static boolean springTide(long clock) {
		return homeRange(clock) >= SPRING_RANGE;
	}

	/**
	 * Home clock times of every high water at home from {@code from} up to {@code until} (at most {@link #HIGH_WATERS_MOST}),
	 * for printed tide tables (the almanac, the Tideborn elders' books).
	 */
	public static long[] highWaters(long from, long until) {
		long[] found = new long[HIGH_WATERS_MOST];
		int n = 0;
		long t = from;
		while (n < found.length && t < until) {
			long next = nextHighWater(t);
			if (next < 0 || next >= until) {
				break;
			}
			found[n++] = next;
			t = next + HIGH_WATER_STEP;
		}
		return java.util.Arrays.copyOf(found, n);
	}

	/** The most high waters {@link #highWaters} gives: two a home day and a bit, for a month and more. */
	static final int HIGH_WATERS_MOST = 40;

	/** Home clock time the next king tide begins after {@code clock} (the clock itself while one runs), within {@link #KING_AHEAD}; -1 if none. */
	public static long nextKingTide(long clock) {
		for (long t = clock; t <= clock + KING_AHEAD; t += KING_STEP) {
			if (kingTide(t)) {
				return t;
			}
		}
		return -1L;
	}

	/** Whether it's a king tide at home: a spring tide with the moon near its nearest. */
	public static boolean kingTide(Level level) {
		return tidal(level) && kingTide(level.getOverworldClockTime());
	}

	public static boolean kingTide(long clock) {
		return homeRange(clock) >= KING_RANGE;
	}
}
