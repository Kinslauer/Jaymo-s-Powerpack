package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The trader ships of the ten peoples (Andy's picks, 2026-12-29: "couriers and freighters on real routes, each people its own look of
 * ship, come alongside and trade in a window"): one freighter and one courier each, going round between their own world and others for as
 * long as the world lasts. Where each is follows from the time alone ({@link Timetable}), so it costs nothing with nobody by, and both
 * players see the same ships in the same places. A ship that waits for somebody ({@link OuterCrews}) is only late by that much, which is
 * all that is ever sent ({@link Late}).
 * <p>
 * What they look like is {@code tools/gen_outer_ships.py}'s.
 */
public final class OuterShips {
	// ---- tuning ----
	/** How far off a world's face they lie while they load, and how long they do (ticks). */
	private static final double OFF = 85.0;
	private static final int LOADS = 1500;
	/** A way longer than this is leapt: they fly this much of it at either end (blocks), over so long (ticks), and are gone so long between. */
	private static final double LEAPS = 14000.0, RUN_UP = 1300.0;
	private static final int RUN = 1000, GONE = 200;
	/** How high over the straight way they swing, a share of it, tried in this order till it's clear of everything by this many blocks. */
	private static final double[] LIFTS = {0.10, -0.10, 0.18, -0.18, 0.28, -0.28, 0.40, -0.40};
	private static final double CLEAR = 130.0;
	/**
	 * The high roads of our own galaxy, whose worlds go round: straight up off the one, along over the sun and everything that goes round it,
	 * and straight down to the other. Tried in this order, as the {@link #LIFTS} are; and how round the corners are (blocks).
	 */
	private static final double[] ROADS = {1000.0, 1200.0, 1450.0, 1700.0, 2000.0};
	private static final double CORNER = 180.0;

	/** What a ship is: how fast on its way (blocks a tick), and how far out of its side its trader stands (blocks, {@code gen_outer_ships.BOARD}). */
	public enum Kind {
		FREIGHTER(1.7, 8.0), COURIER(3.4, 5.0);

		final double pace;
		public final double board;

		Kind(double pace, double board) {
			this.pace = pace;
			this.board = board;
		}

		public String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** One ship: whose, what, and the courses it goes between, round and round. */
	public record Ship(int number, OuterPeople people, Kind kind, int[] ports) {
		public String key() {
			return this.people.key() + "_" + this.kind.key();
		}

		/** Its own name. */
		public Component title() {
			return Component.translatable("space.jaymospowers.ship." + key());
		}
	}

	/** Where a ship is: which way its nose points (flat), which port it left last (or lies at) and which it makes for, whether it's lying there, and whether it's anywhere at all just now. */
	public record Where(Vec3 at, Vec3 way, int from, int to, boolean lying, boolean there) {
		/** Where its trader stands: on the board out of its right side. */
		public Vec3 board(Kind kind) {
			return this.at.add(this.way.z * kind.board, 0.0, -this.way.x * kind.board);
		}
	}

	public static final List<Ship> ALL = new ArrayList<>();
	/** How long each ship lies and goes, leg by leg, and round (ticks); how high each leg swings. */
	private static final List<int[]> LEGS = new ArrayList<>();
	private static final List<double[]> SWINGS = new ArrayList<>();
	private static final List<Integer> ROUNDS = new ArrayList<>();

	/** The trade stops, and home. */
	private static final int HALFWAY = stop("halfway_stop"), LAMPLIGHT = stop("lamplight_stop"), HOME = SpaceFlight.HOME;

	static {
		// (a freighter keeps to a few ports; a courier goes everywhere)
		ship(OuterPeople.VELARI, Kind.FREIGHTER, OuterWorld.CORALLION, OuterWorld.HIVEMERE, OuterWorld.AMBERLOW);
		ship(OuterPeople.VELARI, Kind.COURIER, OuterWorld.CORALLION, HOME, OuterWorld.GREAT_TESS);
		ship(OuterPeople.KORRUN, Kind.FREIGHTER, OuterWorld.REDSTAIR, HALFWAY, OuterWorld.OLD_THUNDER);
		ship(OuterPeople.KORRUN, Kind.COURIER, OuterWorld.REDSTAIR, HOME, OuterWorld.TANGLEWOLD);
		ship(OuterPeople.IXI, Kind.FREIGHTER, OuterWorld.HIVEMERE, OuterWorld.SABLEWASTE, OuterWorld.CORALLION);
		ship(OuterPeople.IXI, Kind.COURIER, OuterWorld.HIVEMERE, LAMPLIGHT, HOME, OuterWorld.VINEMOTHER);
		ship(OuterPeople.LUMENID, Kind.FREIGHTER, OuterWorld.SHARDHOLM, OuterWorld.BLOSSOMDEEP, OuterWorld.DUSKMOOR);
		ship(OuterPeople.LUMENID, Kind.COURIER, OuterWorld.SHARDHOLM, OuterWorld.CROWNSCAR, HOME);
		ship(OuterPeople.SENNITH, Kind.FREIGHTER, OuterWorld.BLOSSOMDEEP, OuterWorld.CINDERPERCH, OuterWorld.RIMEWING);
		ship(OuterPeople.SENNITH, Kind.COURIER, OuterWorld.BLOSSOMDEEP, HALFWAY, OuterWorld.TANGLEWOLD);
		ship(OuterPeople.CORUNDI, Kind.FREIGHTER, OuterWorld.CINDERPERCH, OuterWorld.SHARDHOLM, OuterWorld.THE_ROOK);
		ship(OuterPeople.CORUNDI, Kind.COURIER, OuterWorld.CINDERPERCH, OuterWorld.REDSTAIR, LAMPLIGHT);
		ship(OuterPeople.THALLOI, Kind.FREIGHTER, OuterWorld.TANGLEWOLD, HOME, OuterWorld.LONGLEA);
		ship(OuterPeople.THALLOI, Kind.COURIER, OuterWorld.TANGLEWOLD, OuterWorld.ELDERBOUGH, OuterWorld.MORELIGHT);
		ship(OuterPeople.KAAVI, Kind.FREIGHTER, OuterWorld.OLD_THUNDER, OuterWorld.REDSTAIR, LAMPLIGHT);
		ship(OuterPeople.KAAVI, Kind.COURIER, OuterWorld.OLD_THUNDER, HOME, OuterWorld.THE_ROOK, OuterWorld.THE_REGENT);
		ship(OuterPeople.MURREL, Kind.FREIGHTER, OuterWorld.HOARFELL, HOME, HALFWAY);
		ship(OuterPeople.MURREL, Kind.COURIER, OuterWorld.HOARFELL, OuterWorld.RIMEWING, OuterWorld.WHITEHOLLOW);
		ship(OuterPeople.FERRIK, Kind.FREIGHTER, OuterWorld.CROWNSCAR, OuterWorld.UNDERGLASS, OuterWorld.MOULDERING);
		ship(OuterPeople.FERRIK, Kind.COURIER, OuterWorld.CROWNSCAR, HOME, LAMPLIGHT, OuterWorld.CINDERPERCH);
	}

	private OuterShips() {
	}

	private static int stop(String key) {
		for (int i = 0; i < SpacePlaces.ALL.size(); i++) {
			if (SpacePlaces.ALL.get(i).key().equals(key)) {
				return SpacePlaces.COURSE + i;
			}
		}
		throw new IllegalStateException(key);
	}

	private static void ship(OuterPeople people, Kind kind, Object... ports) {
		int[] courses = new int[ports.length];
		for (int i = 0; i < ports.length; i++) {
			courses[i] = ports[i] instanceof OuterWorld world ? world.course() : (Integer) ports[i];
		}
		int[] legs = new int[ports.length];
		double[] swings = new double[ports.length];
		int round = 0;
		for (int i = 0; i < ports.length; i++) {
			int from = courses[i], to = courses[(i + 1) % ports.length];
			Vec3 a = centre(from, 0L), b = centre(to, 0L);
			boolean leaps = a.distanceTo(b) > LEAPS;
			swings[i] = leaps ? 0.0 : swing(from, to, a, b);
			legs[i] = leaps ? RUN * 2 + GONE : (int) Math.ceil((ours(a) ? length(a, b, swings[i]) : a.distanceTo(b)) / kind.pace);
			round += LOADS + legs[i];
		}
		ALL.add(new Ship(ALL.size(), people, kind, courses));
		LEGS.add(legs);
		SWINGS.add(swings);
		ROUNDS.add(round);
	}

	// ---------------------------------------------------------------- the ways

	private static Vec3 centre(int course, long time) {
		Vec3 at = SpacePlaces.is(course) ? SpacePlaces.centre(course) : SpaceFlight.centre(course, time);
		return at == null ? Vec3.ZERO : at;
	}

	private static double size(int course) {
		return SpacePlaces.is(course) ? SpacePlaces.ALL.get(course - SpacePlaces.COURSE).r() : SpaceFlight.size(course);
	}

	/** How high to go over the straight way from {@code a} to {@code b}: the first of {@link #LIFTS} clear of the sun and of every world that keeps its place. */
	private static double swing(int from, int to, Vec3 a, Vec3 b) {
		Galaxy galaxy = Galaxy.at(a);
		double[] lifts = ours(a) ? ROADS : LIFTS;
		double best = lifts[0], most = Double.NEGATIVE_INFINITY;
		for (double lift : lifts) {
			double clear = Double.MAX_VALUE;
			for (int i = 5; i < 124; i++) {
				Vec3 at = along(a, b, lift, i / 128.0);
				clear = Math.min(clear, at.distanceTo(galaxy.centre()) - (galaxy.fresh() ? galaxy.sunRadius() : SpaceFlight.SUN_HEAT));
				for (OuterWorld world : OuterWorld.values()) {
					if (world.galaxy == galaxy && world.course() != from && world.course() != to) {
						clear = Math.min(clear, at.distanceTo(world.centre()) - world.radius());
					}
				}
			}
			if (clear > CLEAR) {
				return lift;
			}
			if (clear > most) {
				most = clear;
				best = lift;
			}
		}
		return best;
	}

	private static boolean ours(Vec3 at) {
		return Galaxy.at(at) == Galaxy.OURS;
	}

	private static double length(Vec3 a, Vec3 b, double road) {
		return Math.abs(road - a.y) + b.subtract(a).multiply(1.0, 0.0, 1.0).length() + Math.abs(road - b.y);
	}

	/** {@code far} blocks along the high road from {@code a} to {@code b}, corners and all. */
	private static Vec3 road(Vec3 a, Vec3 b, double road, double far) {
		double up = Math.abs(road - a.y), over = b.subtract(a).multiply(1.0, 0.0, 1.0).length();
		if (far < up) {
			return a.add(0.0, Math.signum(road - a.y) * far, 0.0);
		}
		double s = Math.min(1.0, (far - up) / Math.max(1.0, over));
		return new Vec3(a.x + (b.x - a.x) * s, far < up + over ? road : road + Math.signum(b.y - road) * Math.min(Math.abs(b.y - road), far - up - over), a.z + (b.z - a.z) * s);
	}

	/** {@code done} of the way from {@code a} to {@code b}. */
	private static Vec3 along(Vec3 a, Vec3 b, double lift, double done) {
		if (ours(a)) {
			double all = length(a, b, lift), far = all * done, round = Math.min(CORNER, Math.min(far, all - far));
			return road(a, b, lift, far - round).add(road(a, b, lift, far)).add(road(a, b, lift, far + round)).scale(1.0 / 3.0);
		}
		return a.lerp(b, done).add(0.0, Math.sin(done * Math.PI) * lift * a.distanceTo(b), 0.0);
	}

	/** Off the face of {@code course} on the side toward {@code other}. */
	private static Vec3 off(int course, Vec3 centre, Vec3 other) {
		Vec3 way = other.subtract(centre).multiply(1.0, 0.0, 1.0);
		return centre.add((way.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : way.normalize()).scale(size(course) + OFF));
	}

	/** Where {@code ship} is {@code time} ticks into the world's life, were it never late; the worlds as they hang at {@code clock}. */
	static Where at(Ship ship, double time, long clock) {
		int[] legs = LEGS.get(ship.number), ports = ship.ports;
		double t = (time + ship.number * 1237.0) % ROUNDS.get(ship.number);
		if (t < 0.0) {
			t += ROUNDS.get(ship.number);
		}
		for (int i = 0; i < legs.length; i++) {
			int from = ports[i], to = ports[(i + 1) % ports.length];
			if (t >= LOADS + legs[i]) {
				t -= LOADS + legs[i];
				continue;
			}
			Vec3 ca = centre(from, clock), cb = centre(to, clock), a = off(from, ca, cb), b = off(to, cb, ca), toward = flat(cb.subtract(ca));
			double gone = t - LOADS;
			// (which way round it goes is settled as it comes in)
			long began = clock - (long) t;
			if (gone < 0.0) {
				// (it came in the other side of the world it lies at: round it goes, while it loads)
				int back = ports[(i + ports.length - 1) % ports.length];
				Vec3 in = off(from, ca, centre(back, clock)), one = in.subtract(ca), two = a.subtract(ca);
				double s = smooth(t / LOADS), turn = Math.atan2(one.x, one.z), more = wrap(Math.atan2(two.x, two.z) - turn);
				double then = wrap(bearing(centre(from, began), centre(to, began)) - bearing(centre(from, began), centre(back, began)));
				if (Math.abs(then) > 1.5 && then * more < 0.0) {
					more += Math.signum(then) * Math.PI * 2.0;
				}
				double at = turn + more * s, r = one.length();
				Vec3 spot = ca.add(Math.sin(at) * r, 0.0, Math.cos(at) * r);
				return new Where(spot, Math.abs(more) < 0.05 ? toward : new Vec3(Math.cos(at) * Math.signum(more), 0.0, -Math.sin(at) * Math.signum(more)), from, to, true, true);
			}
			double leg = legs[i], lift = SWINGS.get(ship.number)[i];
			if (ca.distanceTo(cb) > LEAPS) {
				if (gone < RUN) {
					double s = gone / RUN;
					return new Where(run(a, toward, s * s * s, clock), toward, from, to, false, true);
				}
				if (gone > leg - RUN) {
					double s = (leg - gone) / RUN;
					return new Where(run(b, toward.scale(-1.0), s * s * s, clock), toward, from, to, false, true);
				}
				return new Where(b, toward, from, to, false, false);
			}
			double s = smooth(gone / leg);
			return new Where(round(along(a, b, lift, s), clock), flat(b.subtract(a)), from, to, false, true);
		}
		return new Where(centre(ports[0], clock), new Vec3(0.0, 0.0, 1.0), ports[0], ports[1], true, false);
	}

	/** The worlds that go round our own sun, which may be in the way one day and not another; and how much room they're given (blocks). */
	static final int[] MOVING = {HOME, ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.CINDER, ZFighterSpace.MAW, ZFighterSpace.VERDANT, ZFighterSpace.GIANT};
	private static final double ROOM = 70.0;
	/** {@code done} of the run off {@code from} before a leap (or in after one): up onto the high road and away over everything. */
	private static Vec3 run(Vec3 from, Vec3 toward, double done, long clock) {
		return ours(from) ? round(along(from, new Vec3(from.x + toward.x * RUN_UP, ROADS[0], from.z + toward.z * RUN_UP), ROADS[0], done), clock)
			: from.add(toward.add(0.0, 0.5, 0.0).scale(RUN_UP * done));
	}

	/** {@code at}, or if that's in one of the {@link #MOVING} (which only happens close by where a ship sets out), out over its face. */
	private static Vec3 round(Vec3 at, long clock) {
		if (ours(at)) {
			for (int world : MOVING) {
				Vec3 centre = centre(world, clock), rel = at.subtract(centre);
				double off = rel.length(), room = size(world) + ROOM;
				if (off < room && off > 1.0) {
					at = centre.add(rel.scale(room / off));
				}
			}
		}
		return at;
	}

	private static Vec3 flat(Vec3 way) {
		Vec3 flat = way.multiply(1.0, 0.0, 1.0);
		return flat.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : flat.normalize();
	}

	private static double bearing(Vec3 from, Vec3 to) {
		return Math.atan2(to.x - from.x, to.z - from.z);
	}

	private static double wrap(double a) {
		return Math.IEEEremainder(a, Math.PI * 2.0);
	}

	/** Away gently, and in gently. */
	private static double smooth(double s) {
		return s * s * (3.0 - 2.0 * s);
	}

	// ---------------------------------------------------------------- late

	/** How late each ship is, and since when it has been waiting (the game's time; -1: it isn't): the server's, and each game's copy of it. */
	public static final class Timetable {
		final long[] late = new long[ALL.size()], since = new long[ALL.size()];

		Timetable() {
			clear();
		}

		public void clear() {
			java.util.Arrays.fill(this.late, 0L);
			java.util.Arrays.fill(this.since, -1L);
		}

		/** Where {@code ship} is at the game's time {@code now} (with the part of a tick). */
		public Where at(Ship ship, double now) {
			long since = this.since[ship.number];
			return OuterShips.at(ship, (since >= 0L ? since : now) - this.late[ship.number], SpaceFlight.clock());
		}

		public boolean waits(Ship ship) {
			return this.since[ship.number] >= 0L;
		}
	}

	/** The server's timetable, and this game's copy. (In one game they'd be one: so two.) */
	public static final Timetable SERVER = new Timetable(), SEEN = new Timetable();

	/** Server to client: every ship's lateness and since when it has waited, to whoever is in deep space. */
	public record Late(long[] late, long[] since) implements CustomPacketPayload {
		public static final Type<Late> TYPE = new Type<>(JaymosPowers.id("outer_ships_late"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Late> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeLongArray(p.late);
			buf.writeLongArray(p.since);
		}, buf -> new Late(buf.readLongArray(), buf.readLongArray()));

		@Override
		public Type<Late> type() {
			return TYPE;
		}
	}

	/** (Client) as told. */
	public static void seen(Late late) {
		if (late.late.length == ALL.size() && late.since.length == ALL.size()) {
			System.arraycopy(late.late, 0, SEEN.late, 0, ALL.size());
			System.arraycopy(late.since, 0, SEEN.since, 0, ALL.size());
		}
	}

	/** The people at {@code course}, or null. */
	static @Nullable OuterPeople at(int course) {
		OuterWorld world = OuterWorld.of(course);
		return world == null ? null : OuterPeople.of(world);
	}

	/** What {@code course} is called. */
	static Component place(int course) {
		OuterWorld world = OuterWorld.of(course);
		return world != null ? world.title() : SpacePlaces.is(course) ? Component.translatable("space.jaymospowers.place." + SpacePlaces.ALL.get(course - SpacePlaces.COURSE).key()) : Component.translatable("space.jaymospowers.ship.home");
	}
}
