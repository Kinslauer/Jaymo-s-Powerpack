package com.jaymoskitchen.ragdoll.balance;

import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollRig;
import java.util.Arrays;

/**
 * A body on four legs keeping its balance: shoved, its trunk gives, rolls and swings round over the feet that stand, and
 * the legs on the side it goes to step out under it, one or a diagonal pair at a time; driven faster than that it bounds. On
 * a hurt leg it goes on three. No Minecraft types, no allocation once running, and the same calls with the same build
 * and seed always give the same motion. {@link BalanceBody} does the same for a person, and is used the same way.
 *
 * <h2>Once a tick</h2>
 * Exactly one of {@link #tickFollowed}, with the position and body yaw as they are <b>drawn</b> at the end of this tick,
 * or {@link #tickFree}, when only its own weight moves it (films, checks). Then {@link #sample} each frame.
 *
 * <h2>Who falls</h2>
 * In the game the server says: tell it {@link #mayFall}{@code (false)} and it always keeps its feet. A free body shoved
 * harder than its legs can catch goes {@link BalanceBody.State#FALLING}.
 *
 * <h2>Whose walk</h2>
 * A sound body's gait is the game's own. {@link #share} is how much of this pose to draw: 1 while it is off balance, limps or
 * braces, and it goes to 0 once the game simply stands it or walks it on.
 */
public final class BeastBody {
	private static final double TICK = 0.05, STEP = TICK / 3.0, GRAVITY = 32.0;
	/** How fast planted legs take a shove's speed out of the body, a second. */
	private static final double LEGS = 10.0;
	/** Its weight going to rest this far (blocks, for legs as long as a person's) past its feet, for this many ticks, is lost. */
	private static final double LOST = 1.12;
	private static final int LOST_FOR = 3;
	/** How far a foot may be from under its joint, as a share of the leg: forward and back, and across; and where it must lift. */
	private static final double REACH = 0.5, WIDE = 0.45, MOST = 0.64;
	/** Gone this much of its reach a foot steps; standing still, this far from its place (share of the leg). */
	private static final double STEPS = 0.6, HOME = 0.035;
	/** The furthest the trunk is held down by feet left below it, as a share of the leg. */
	private static final double LEFT = 0.45;
	/** A step takes this many ticks at the least; on legs hardly longer than they are thick, which have no knee to fold, so many. */
	private static final int QUICK = 6, SHORT = 4;
	/** How high a foot is lifted: of the leg (and in a hurry), and at the least, in texels. Under one it would be seen to scrape. */
	private static final double LIFT = 0.1, HURRIED = 0.05, LIFTED = 1.7, CLEARS = 1.6, STUBS = 1.4, HOPS = 1.7;
	/**
	 * A foot is as high in each tick of its step as its knee, folding so far a tick (the half of it, radians) from the first and
	 * until the last, has it, and at the least so high (texels): it folds a long way for a little height, and all of it in one tick
	 * is seen as a jerk.
	 */
	private static final double FOLDS = 0.35, PICKS = 1.1;
	/** What a foot clears once the body goes this share of a leg a tick, and the most it is lifted while no other stands (texels). */
	private static final double GOES = 0.15, HASTES = 1.5, ALONE = 1.6;
	/** The furthest a foot in the air goes in a tick, seen from the body (its leg's share): the spot it's going to can jump as the body is turned. */
	private static final double WHIPS = 0.28;
	/** In a hurry a foot goes nowhere for this much of its first tick and of its last. */
	private static final double SETS = 0.5;
	/** How much of the body's way in the tick it lands its feet have come along. */
	private static final double COMES = 0.6;
	/** How far ahead a leg reaches for the ground as the body comes down (its own share). */
	private static final double AHEAD = 0.4;
	/** How much further a leg is drawn up in the air a tick (its own share). */
	private static final double TUCKS = 0.045;
	/** How far it turns in a tick (degrees): the game can spin a body that runs off right round in two or three. */
	private static final double TURNS = 18.0;
	/** Less hurt than this a leg goes as a sound one does; more than that it's carried. */
	private static final double LAME = 0.05, CARRIED = 0.5;
	/** Ticks of even walking till the game's gait has it back, and of standing in place; and of giving way. */
	private static final int EVENLY = 4, SETTLED = 3, FADE = 5;
	/**
	 * Carried along faster than this (its own leg's length a tick), no step of its keeps up, and its legs would whip from one to the
	 * next: the game's run has them at once, if that is even to so much of its pace.
	 */
	private static final double OUTRUN = 0.7, OUTRUNS = 0.35;
	/** Over so many ticks; till then its feet hang under it, this high (texels). */
	private static final double SWEPT = 4.0, SKIMS = 2.0;
	/** The latest a step is held back for its spot to come in reach, ticks; and for the foot to come near it, or it'd be thrown there in one. */
	private static final int HELD = 3, NEARS = 5;

	private final BeastBuild build;
	private final long seed;
	private final Footholds feet;
	private final BeastFigure was = new BeastFigure(), now = new BeastFigure(), drawn = new BeastFigure();
	private final double size, kappa, omega2, root;

	private long dice;
	private BalanceBody.State state = BalanceBody.State.STEADY;
	private boolean resting = true, mayFall = true, free, airborne;
	private final double[] hurt = new double[4];
	private int lame = -1;

	// the game's place for it, or its own; its speed (blocks a second), and how that changes
	private double rx, ry, rz, yaw, vx, vy, vz, lasts = 0.6, floor;
	// how far the trunk has swayed from there, and where it is swaying to
	private double ox, oz, ovx, ovz, toX, toZ;
	// the trunk's height against standing, its roll, pitch and swing round, and their speeds
	private double h, hv, roll, rollV, pitch, pitchV, swing, swingV, crouch;
	private double nod, nodV, look, lookV, tilt, tiltV;
	private double rollFrom, pitchFrom;

	// each foot: where it is, where it stepped from and to, how far through (ticks), and how many it takes
	private final double[] fx = new double[4], fy = new double[4], fz = new double[4], fyaw = new double[4];
	private final double[] sx = new double[4], sy = new double[4], sz = new double[4], syaw = new double[4];
	private final double[] tx = new double[4], ty = new double[4], tz = new double[4];
	private final boolean[] up = new boolean[4];
	private final int[] through = new int[4], takes = new int[4], held = new int[4], stood = new int[4];
	private final double[] urge = new double[4], lifts = new double[4];
	/** How far from its place each foot had to be set down, for want of ground or room nearer: it isn't moved again for that. */
	private final double[] spare = new double[4];
	/** How often it was tried, and how far below (or above) the body each foot was set down. */
	private final int[] tries = new int[4];
	private final double[] below = new double[4];

	private double off, effort;
	private int lostFor, still, evenly, since = 1000;
	private double give, giveO;
	/** How much of each leg is this pose's: walking on, one goes over to the game's walk while it's in the air, in one step. */
	private final double[] own = new double[4], ownO = new double[4];
	/** The game walks it on, evenly, and nothing else is the matter: its legs are going over to that walk. */
	private boolean leaves;
	/** Where the game's walk is in its round, and how far that goes a tick (radians); and for how long a leg waits for it at the most (ticks). */
	private double round, rounds;
	/** How far that swings its front legs and its hind ones (radians). */
	private double swingsFront, swingsHind;
	/** The walk it has instead, if it has one. */
	private BeastGait gait;
	/** Which legs are on their last step, that comes down where the game's walk has its foot. */
	private final boolean[] last = new boolean[4];
	/** Over how many ticks of that step the leg goes over. */
	private static final double OVER = 3.0;
	private int leaving;
	private static final int WAITS = 18;
	private double pace;

	private int reel, reelOf, lurch;
	private double reelX, reelZ, reelHard;
	private int braced;
	private double braceX, braceZ, braceBy;

	private final double[] v = new double[3], w = new double[3], p = new double[2];

	public BeastBody(BeastBuild build, long seed) {
		this.build = build;
		this.seed = seed;
		size = build.size;
		root = Math.sqrt(size);
		omega2 = GRAVITY / build.middle;
		kappa = (Math.sqrt(LEGS * LEGS + 4.0 * omega2) - LEGS) * 0.5 + LEGS;
		double wide = 0.0;
		for (int i = 0; i < 4; i++) {
			wide += Math.min(build.halfX[i], build.halfZ[i]) / 4.0;
		}
		// (a long body's feet are farther out than a person's of its leg's length)
		feet = new Footholds(wide, Math.max(size, (build.spine * 0.5 + build.leg) / 1.5));
		place(0.0, 0.0, 0.0, 0.0F);
	}

	/** Puts it standing at rest: feet at y, facing {@code yaw} (degrees, as Minecraft's). Forgets any motion and reel. */
	public void place(double x, double y, double z, float yaw) {
		dice = seed;
		state = BalanceBody.State.STEADY;
		rx = x;
		ry = floor = y;
		rz = z;
		this.yaw = Figure.wrap(yaw);
		vx = vy = vz = 0.0;
		reel = braced = 0;
		lame = -1;
		since = 1000;
		shows(0.0);
		shown();
		rest();
		now.rest = was.rest = true;
		keep(now);
		was.set(now);
	}

	/** Every foot and the trunk where they stand at rest at the root. */
	private void rest() {
		resting = true;
		airborne = landing = false;
		fallSide = 0.0;
		ox = oz = ovx = ovz = toX = toZ = 0.0;
		h = hv = roll = rollV = pitch = pitchV = swing = swingV = crouch = rollFrom = pitchFrom = 0.0;
		nod = nodV = look = lookV = tilt = tiltV = 0.0;
		off = effort = pace = 0.0;
		lostFor = still = evenly = 0;
		lasts = 0.6;
		for (int i = 0; i < 4; i++) {
			home(i, 1.0, w);
			fx[i] = w[0];
			fz[i] = w[2];
			fy[i] = ry;
			fyaw[i] = yaw;
			up[i] = false;
			stood[i] = 100;
			through[i] = held[i] = 0;
			spare[i] = below[i] = 0.0;
			tries[i] = 0;
		}
	}

	/** How badly each leg is hurt, 0 to 1. The worst one, hurt badly, is carried; the others are only stood on shorter. */
	public void hurt(float frontRight, float frontLeft, float backRight, float backLeft) {
		hurt(0, frontRight);
		hurt(1, frontLeft);
		hurt(2, backRight);
		hurt(3, backLeft);
		int worst = -1;
		for (int i = 0; i < 4; i++) {
			if (hurt[i] >= CARRIED && (worst < 0 || hurt[i] > hurt[worst])) {
				worst = i;
			}
		}
		if (worst != lame) {
			lame = worst;
			wake();
		}
	}

	private void hurt(int i, float by) {
		double to = Math.max(0.0, Math.min(1.0, by));
		if (to > LAME != hurt[i] > LAME) {
			wake();
		}
		hurt[i] = to;
	}

	/** Whether it may lose its feet at all (it may unless told). */
	public void mayFall(boolean may) {
		mayFall = may;
	}

	/**
	 * A shove, as the speed the game gives the entity: blocks a <b>tick</b>, world axes. A free body is moved by it; a
	 * followed one only takes the jolt, as the game does the moving.
	 *
	 * @param height where it lands, 0 the belly to 1 the back
	 * @param along  where along the trunk, -1 the haunches to 1 the shoulders; one end goes before the other
	 */
	public void shove(double sx, double sy, double sz, double height, double along) {
		wake();
		since = 0;
		double set = braced > 0 ? 1.0 - 0.35 * braceBy : 1.0;
		double x = sx * 20.0 * set, z = sz * 20.0 * set;
		double a = Math.toRadians(yaw), sn = Quat.sin(a), cs = Quat.cos(a);
		double side = (x * cs + z * sn) / root, ahead = (z * cs - x * sn) / root;
		double high = Math.max(0.0, Math.min(1.0, height)) * 1.5 - 0.15;
		rollV -= bound(side * 0.34 * high, 2.6) / root;
		pitchV += bound(ahead * 0.2 * high, 1.4) / root;
		swingV += bound(side * 0.3 * Math.max(-1.0, Math.min(1.0, along)), 2.4) / root;
		// the head is left behind
		lookV -= bound(side * 0.6, 5.0) / root;
		nodV -= bound(ahead * 0.5, 4.0) / root;
		tiltV += bound(side * 0.3, 2.5) / root;
		if (free) {
			vx += x;
			vz += z;
			vy += Math.max(0.0, sy) * 20.0 * set;
		} else {
			// (before {@link #tickFree} has ever been called it may be either: that one takes it from here)
			pushX += x;
			pushY += Math.max(0.0, sy) * 20.0 * set;
			pushZ += z;
		}
	}

	private double pushX, pushY, pushZ;

	/** It goes on reeling on its feet for so many ticks: lurches this way and that, mostly along (x, z). {@code strength} 0 to 1. */
	public void stagger(double x, double z, double strength, int ticks) {
		if (ticks <= 0) {
			return;
		}
		wake();
		double l = Math.sqrt(x * x + z * z);
		reelX = l > 1.0E-6 ? x / l : 0.0;
		reelZ = l > 1.0E-6 ? z / l : 1.0;
		reelHard = Math.max(0.0, Math.min(1.0, strength));
		reel = reelOf = ticks;
		lurch = 0;
	}

	/** Sets itself against a blow it sees coming from the other side of (x, z): low, its feet wide. Say it each tick. */
	public void brace(double x, double z, double strength, int ticks) {
		double l = Math.sqrt(x * x + z * z);
		if (l < 1.0E-6 || ticks <= 0) {
			return;
		}
		if (braced <= 0) {
			wake();
		}
		braceX = x / l;
		braceZ = z / l;
		braceBy = Math.max(0.0, Math.min(1.0, strength));
		braced = ticks;
	}

	/**
	 * The legs as the game has just drawn them: each one's swing at the hip, radians, as the model's {@code xRot} (under 0
	 * forward), in the builds' order. A resting body's next catch starts from there and is whole from its first frame.
	 */
	public void met(double frontRight, double frontLeft, double backRight, double backLeft) {
		if (!resting) {
			return;
		}
		wake();
		met(0, frontRight);
		met(1, frontLeft);
		met(2, backRight);
		met(3, backLeft);
		shows(1.0);
		shown();
		now.rest = false;
		now.y = 0.0;
		Quat.identity(now.turn, 0);
		Quat.identity(now.head, 0);
		keep(now);
		was.set(now);
	}

	private void met(int i, double turned) {
		double t = Math.max(-0.9, Math.min(0.9, turned));
		if (Math.abs(t) < 0.02) {
			return;
		}
		home(i, 1.0, w);
		double ahead = -Quat.sin(t) * build.length[i], a = Math.toRadians(yaw);
		fx[i] = w[0] - Quat.sin(a) * ahead;
		fz[i] = w[2] + Quat.cos(a) * ahead;
		fy[i] = ry + Math.max(0.0, build.length[i] * (1.0 - Quat.cos(t)) - BeastFigure.raise(build, i, t, 0.0));
		// on its way back down
		up[i] = true;
		sx[i] = fx[i];
		sy[i] = ry;
		sz[i] = fz[i];
		syaw[i] = yaw;
		through[i] = 1;
		takes[i] = QUICK;
		lifts[i] = Math.max(fy[i] - ry, (build.stubby ? STUBS : CLEARS) * build.pixel);
	}

	private void wake() {
		if (resting) {
			rest();
			resting = false;
			state = BalanceBody.State.CATCHING;
		}
		evenly = still = 0;
	}

	/** One tick along the way the game moved it. */
	public BalanceBody.State tickFollowed(Ground ground, double x, double y, double z, float yaw) {
		free = false;
		pushX = pushY = pushZ = 0.0;
		double nx = (x - rx) / TICK, ny = (y - ry) / TICK, nz = (z - rz) / TICK;
		double before = Math.sqrt(vx * vx + vz * vz), pace = Math.sqrt(nx * nx + nz * nz);
		double keeps = before > 0.4 ? Math.max(0.5, Math.min(1.0, pace / before)) : 0.6;
		lasts += (keeps - lasts) * 0.5;
		double paced = this.pace;
		this.pace = pace;
		boolean outrun = outrun();
		if (pace >= 0.6 && Math.abs(pace - paced) < (outrun ? OUTRUNS * pace : 0.4)) {
			evenly = outrun ? Math.max(evenly + 1, EVENLY) : evenly + 1;
		} else {
			evenly = 0;
		}
		vx = nx;
		vy = ny;
		vz = nz;
		rx = x;
		ry = y;
		rz = z;
		double round = Figure.wrap(yaw - this.yaw);
		this.yaw += resting ? round : bound(round, TURNS);
		whirls(resting ? 0.0 : bound(round, TURNS));
		if (!resting && Math.abs(round) > TURNS + 2.0) {
			// (still coming round to the way the game has it: that one's walk can't have it back yet)
			evenly = 0;
		}
		tick(ground);
		return state;
	}

	/** One tick in which nothing but its own weight and feet moves it. */
	public BalanceBody.State tickFree(Ground ground) {
		free = true;
		vx += pushX;
		vy += pushY;
		vz += pushZ;
		pushX = pushY = pushZ = 0.0;
		if (!resting) {
			feet.fetch(ground, rx, ry, rz);
			fall();
		}
		tick(ground);
		return state;
	}

	/** Its own weight, over the feet that stand. */
	private void fall() {
		lasts = 0.6;
		boolean flying = true;
		double low = 0.0;
		int n = 0;
		for (int i = 0; i < 4; i++) {
			if (!up[i]) {
				flying = false;
			}
			if (i != lame) {
				low += up[i] && !airborne ? ty[i] : fy[i];
				n++;
			}
		}
		double under = support();
		if (ry < under) {
			ry += bound(under - ry, 0.3 * build.leg);
			vy = Math.max(0.0, vy);
		}
		boolean high = ry > under + 0.02 || vy > 1.0;
		boolean stands = pace < 0.12 && !high && !airborne && !flying && vx * vx + vz * vz < 0.0144 && off <= 0.0;
		// its weight is over the middle of its legs, wherever the game counts its place from
		double a = Math.toRadians(yaw), mx = -Quat.sin(a) * build.midZ, mz = Quat.cos(a) * build.midZ;
		for (int k = 0; k < 3 && !stands; k++) {
			if (high || airborne) {
				vy -= GRAVITY * STEP;
				ry += vy * STEP;
				if (ry <= under && vy <= 0.0) {
					ry = under;
					vy = 0.0;
					high = airborne = false;
				}
			}
			double grip = airborne || high ? 0.4 : flying ? 3.0 : LEGS;
			if (state != BalanceBody.State.FALLING && !flying && !high && !airborne) {
				bear(rx + mx + vx / kappa, rz + mz + vz / kappa);
				// (standing free the weight goes back over the middle of its feet)
				vx += (omega2 * (rx + mx - p[0])) * STEP;
				vz += (omega2 * (rz + mz - p[1])) * STEP;
			}
			vx -= vx * grip * STEP;
			vz -= vz * grip * STEP;
			rx += vx * STEP;
			rz += vz * STEP;
		}
		if (!high && !airborne && n > 0) {
			double to = low / n, most = 0.18 * build.leg;
			ry += bound(to - ry, most);
		}
		pace = Math.sqrt(vx * vx + vz * vz);
		if (stands) {
			vx = vz = pace = 0.0;
		}
		off = airborne || flying ? 0.0 : gap(rx + mx + vx / kappa, rz + mz + vz / kappa);
		double reaches = LOST * root;
		if (since == 0 && mayFall && Math.sqrt(vx * vx + vz * vz) / kappa > reaches * 1.02) {
			lostFor = LOST_FOR;
		}
		lostFor = off > reaches ? lostFor + 1 : lostFor >= LOST_FOR ? lostFor : 0;
		if (mayFall && (lostFor >= LOST_FOR || Math.abs(roll) > 0.9) && state != BalanceBody.State.FALLING) {
			state = BalanceBody.State.FALLING;
		}
	}

	/** The highest ground under any of its legs' places. */
	private double support() {
		double best = Footholds.NONE;
		for (int i = 0; i < 4; i++) {
			home(i, 1.0, w);
			best = Math.max(best, feet.under(w[0], w[2], ry + 0.3 * build.leg));
			if (!up[i]) {
				best = Math.max(best, feet.under(fx[i], fz[i], ry + 0.3 * build.leg));
			}
		}
		// (carried into a step by nothing but its own weight: on top of it)
		for (double up = 0.6; free && best == Footholds.NONE && up < 1.5; up += 0.3) {
			for (int i = 0; i < 4; i++) {
				home(i, 1.0, w);
				best = Math.max(best, feet.under(w[0], w[2], ry + up * build.leg));
			}
		}
		return best == Footholds.NONE ? ry - 64.0 : best;
	}

	/** The spot its feet bear the weight best from, for a weight going to (x, z): that one if it is between them. Into p. */
	private void bear(double x, double z) {
		double best = Double.MAX_VALUE;
		for (int i = 0; i < 4; i++) {
			if (up[i]) {
				continue;
			}
			for (int j = i; j < 4; j++) {
				if (up[j]) {
					continue;
				}
				double ex = fx[j] - fx[i], ez = fz[j] - fz[i], l = ex * ex + ez * ez;
				double t = l < 1.0E-9 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - fx[i]) * ex + (z - fz[i]) * ez) / l));
				double px = fx[i] + ex * t, pz = fz[i] + ez * t, d = (px - x) * (px - x) + (pz - z) * (pz - z);
				if (d < best) {
					best = d;
					p[0] = px;
					p[1] = pz;
				}
				for (int k = j + 1; k < 4 && j > i; k++) {
					if (!up[k] && within(x, z, i, j, k)) {
						// inside: borne right under, and a little beyond, so that it comes back to the middle
						double cx = 0.0, cz = 0.0, n = 0.0;
						for (int m = 0; m < 4; m++) {
							if (!up[m]) {
								cx += fx[m];
								cz += fz[m];
								n++;
							}
						}
						p[0] = x + (x - cx / n) * 0.25;
						p[1] = z + (z - cz / n) * 0.25;
						return;
					}
				}
			}
		}
		if (best == Double.MAX_VALUE) {
			p[0] = x;
			p[1] = z;
		}
	}

	private double gap(double x, double z) {
		bear(x, z);
		double dx = p[0] - x, dz = p[1] - z, d = Math.sqrt(dx * dx + dz * dz);
		return d < 0.3 * build.across ? 0.0 : d;
	}

	private boolean within(double x, double z, int i, int j, int k) {
		double a = cross(x, z, i, j), b = cross(x, z, j, k), c = cross(x, z, k, i);
		return a >= 0.0 && b >= 0.0 && c >= 0.0 || a <= 0.0 && b <= 0.0 && c <= 0.0;
	}

	private double cross(double x, double z, int i, int j) {
		return (fx[j] - fx[i]) * (z - fz[i]) - (fz[j] - fz[i]) * (x - fx[i]);
	}

	private void tick(Ground ground) {
		was.set(now);
		shown();
		since = Math.min(since + 1, 100000);
		if (resting) {
			if (lame < 0) {
				rest();
				now.rest = true;
				keep(now);
				shows(0.0);
				return;
			}
			wake();
		}
		if (!free) {
			feet.fetch(ground, rx, ry, rz);
		}
		if (state == BalanceBody.State.FALLING) {
			topple();
			now.rest = false;
			keep(now);
			shows(1.0);
			return;
		}
		double under = support();
		boolean wasUp = airborne;
		boolean high = ry > under + 0.07 * build.leg + 0.02;
		if (free) {
			airborne = high;
		} else {
			// (the game stands a body on any corner of its box, whatever is under its legs; and one that comes down past an edge hasn't landed on it)
			level = Math.abs(vy) * TICK < 1.0E-3 ? level + 1 : 0;
			boolean passing = wasUp && vy * TICK < -0.04 && Math.abs(ry - under) > 0.03;
			airborne = level < 2 && (high || passing);
		}
		footed = airborne || Math.abs(vy) * TICK > 0.02 * build.leg ? 0 : footed + 1;
		if (wasUp && !airborne) {
			hv -= Math.min(6.0, Math.max(0.0, -fell)) * 0.3;
		}
		fell = vy;
		sway();
		springs();
		for (int i = 0; i < 4; i++) {
			if (airborne) {
				hang(i, under);
			}
		}
		// (kept off each other once all of them have been carried along: until then the one beside it is still where it was)
		for (int i = 0; i < 4; i++) {
			if (airborne) {
				apart(i);
				sx[i] = fx[i];
				sz[i] = fz[i];
			}
		}
		boolean swept = !airborne && leaves && outrun();
		if (swept) {
			// (no step keeps up: they hang under it, off the ground's hold, while the game's run takes them over)
			for (int i = 0; i < 4; i++) {
				hang(i, under);
				fy[i] = ry + SKIMS * build.pixel;
			}
			for (int i = 0; i < 4; i++) {
				apart(i);
				sx[i] = fx[i];
				sz[i] = fz[i];
			}
		} else if (!airborne) {
			step();
		}
		ride();
		judge();
		now.rest = resting;
		keep(now);
	}

	private double fell;
	/** For how many ticks the game has kept it at one height. */
	private int level;
	/** For how many ticks it has been on its feet. */
	private int footed;

	/** A reel's lurches, a brace's set, a hurt leg's lean: where the trunk is swaying to. */
	private void sway() {
		double wx = 0.0, wz = 0.0;
		if (reel > 0) {
			if (--lurch <= 0) {
				lurch = 7 + (int) (roll() * 5.0);
				double turn = (roll() - 0.5) * 3.4, far = (0.18 + 0.14 * roll()) * build.leg * reelHard;
				double sn = Quat.sin(turn), cs = Quat.cos(turn);
				swayX = (reelX * cs - reelZ * sn) * far;
				swayZ = (reelX * sn + reelZ * cs) * far;
				reelX = -(reelX * cs - reelZ * sn);
				reelZ = -(reelX * sn + reelZ * cs);
				double l = Math.max(1.0E-6, Math.sqrt(reelX * reelX + reelZ * reelZ));
				reelX /= l;
				reelZ /= l;
			}
			double ebb = Math.min(1.0, reel / 8.0);
			wx = swayX * ebb;
			wz = swayZ * ebb;
			reel--;
		}
		if (braced > 0) {
			braced--;
			wx -= braceX * 0.1 * build.leg * braceBy;
			wz -= braceZ * 0.1 * build.leg * braceBy;
		}
		if (lame >= 0 && !airborne) {
			// over the three that bear it
			double a = Math.toRadians(yaw), sn = Quat.sin(a), cs = Quat.cos(a);
			double lx = -Math.signum(build.x[lame]) * 0.07 * build.leg, lz = -Math.signum(build.z[lame] - build.midZ) * 0.09 * build.leg;
			wx += lx * cs - lz * sn;
			wz += lx * sn + lz * cs;
		}
		toX = wx;
		toZ = wz;
	}

	private double swayX, swayZ;

	private double roll() {
		dice = dice * 6364136223846793005L + 1442695040888963407L;
		return ((dice >>> 24) & 0xFFFFFF) / 16777216.0;
	}

	/** The trunk over its legs, and the head on it. */
	private void springs() {
		double front = 0.0, hind = 0.0, right = 0.0, left = 0.0;
		for (int i = 0; i < 4; i++) {
			double y = (airborne ? ry : up[i] ? ty[i] : fy[i]) - ry;
			if (i == lame) {
				y = (airborne ? ry : fy[i ^ 1]) - ry;
			}
			if (i < 2) {
				front += y * 0.5;
			} else {
				hind += y * 0.5;
			}
			if ((i & 1) == 0) {
				right += y * 0.5;
			} else {
				left += y * 0.5;
			}
		}
		double pitchTo = airborne ? -bound(vy * 0.012, 0.12) : -StrictMath.atan2(bound(front - hind, 0.7 * build.spine), build.spine);
		double rollTo = airborne ? 0.0 : 0.42 * StrictMath.atan2(bound(left - right, build.across), build.across);
		if (lame >= 0) {
			rollTo += Math.signum(build.x[lame]) * 0.03;
			pitchTo += lame < 2 ? -0.03 : 0.03;
		}
		if (braced > 0) {
			double a = Math.toRadians(yaw), sn = Quat.sin(a), cs = Quat.cos(a);
			rollTo += (braceX * cs + braceZ * sn) * 0.05 * braceBy;
			pitchTo -= (braceZ * cs - braceX * sn) * 0.04 * braceBy;
		}
		// (the trunk isn't thrown after a step in the ground, it is brought over it)
		rollFrom += bound(rollTo - rollFrom, 0.06);
		pitchFrom += bound(pitchTo - pitchFrom, 0.07);
		double s = 1.0 / root, w1 = 11.0 * s, d1 = 2.0 * 0.5 * w1, w2 = 13.0 * s, d2 = 2.0 * 0.42 * w2, w3 = 9.0 * s, d3 = 2.0 * 0.85 * w3;
		for (int k = 0; k < 3; k++) {
			double ra = -w1 * w1 * (roll - rollFrom) - d1 * rollV, pa = -w1 * w1 * (pitch - pitchFrom) - d1 * pitchV,
				sa = -w1 * w1 * 0.6 * swing - d1 * swingV;
			rollV += ra * STEP;
			pitchV += pa * STEP;
			swingV += sa * STEP;
			roll += rollV * STEP;
			pitch += pitchV * STEP;
			swing += swingV * STEP;
			nodV += (-w2 * w2 * nod - d2 * nodV - pa * 0.25) * STEP;
			lookV += (-w2 * w2 * look - d2 * lookV - sa * 0.25) * STEP;
			tiltV += (-w2 * w2 * tilt - d2 * tiltV - ra * 0.25) * STEP;
			nod += nodV * STEP;
			look += lookV * STEP;
			tilt += tiltV * STEP;
			ovx += (w3 * w3 * (toX - ox) - d3 * ovx) * STEP;
			ovz += (w3 * w3 * (toZ - oz) - d3 * ovz) * STEP;
			ox += ovx * STEP;
			oz += ovz * STEP;
		}
		roll = bound(roll, 0.5);
		pitch = bound(pitch, 0.7);
		swing = bound(swing, 0.4);
		nod = bound(nod, 0.5);
		look = bound(look, 0.5);
		tilt = bound(tilt, 0.35);
	}

	private void shows(double all) {
		Arrays.fill(last, false);
		give = all;
		Arrays.fill(own, all);
	}

	private void shown() {
		giveO = give;
		System.arraycopy(own, 0, ownO, 0, 4);
	}

	/** Where leg {@code i} stands at rest under the trunk as it is now, {@code wide} times as far out. World, into {@code out}. */
	private void home(int i, double wide, double[] out) {
		double a = Math.toRadians(yaw), sn = Quat.sin(a), cs = Quat.cos(a);
		double x = build.x[i] * wide, z = build.midZ + (build.z[i] - build.midZ) * (1.0 + (wide - 1.0) * 0.4);
		out[0] = rx + ox + x * cs - z * sn;
		out[1] = ry;
		out[2] = rz + oz + x * sn + z * cs;
	}

	private double wide() {
		return braced > 0 ? 1.0 + 0.4 * braceBy : 1.0;
	}

	/** In the air: the feet go with the trunk, drawn up a little and reaching down again for the ground. */
	private void hang(int i, double under) {
		home(i, 1.0, w);
		double l = build.length[i], far = ry - under, most = i == lame ? 0.2 : 0.12;
		double tuck = vy > 0.0 ? 0.05 * l : Math.min(most * l, Math.max(0.0, far * 0.35));
		if (!up[i]) {
			up[i] = true;
			through[i] = 0;
			tucked[i] = 0.0;
		} else if (!landing) {
			tucked[i] = Math.max(0.0, Math.min(most * l, fy[i] - ry));
		}
		// (drawn up and let down over some ticks: a knee folds furthest in the first of it)
		tucked[i] = tuck = tucked[i] + bound(tuck - tucked[i], TUCKS * l);
		double a = Math.toRadians(yaw);
		// left behind a little, by the way it goes
		double back = bound((vz * Quat.cos(a) - vx * Quat.sin(a)) * 0.02, 0.16 * l);
		double ax = w[0] + Quat.sin(a) * back, az = w[2] - Quat.cos(a) * back;
		double pace = Math.sqrt(vx * vx + vz * vz);
		if (vy < 0.0 && far < l && pace * TICK > 0.02 * l) {
			// coming down it reaches out for the ground ahead of it, the way it goes, for the body to come over it from there
			double ahead = Math.min(AHEAD * l, pace * TICK * 0.9);
			ax = w[0] + vx / pace * ahead;
			az = w[2] + vz / pace * ahead;
		}
		// (carried along with the body, and brought under it a part of the way each tick)
		double bx = fx[i] + vx * TICK, bz = fz[i] + vz * TICK;
		fx[i] = bx + (ax - bx) * 0.45;
		fz[i] = bz + (az - bz) * 0.45;
		fy[i] = ry + tuck;
		fyaw[i] = yaw + Figure.wrap(fyaw[i] - yaw) * 0.5;
		within(i, MOST * 0.8);
		landing = true;
	}

	private boolean landing, hops;
	/** How far each foot is drawn up in the air (blocks). */
	private final double[] tucked = new double[4];

	/**
	 * Turned round by so much in a tick (degrees): its feet in the air go round with it, or each leg would be whipped the other way.
	 * One on the ground stays there, and steps after it.
	 */
	private void whirls(double by) {
		for (int i = 0; i < 4; i++) {
			if (!up[i] || i == lame || by == 0.0) {
				continue;
			}
			double a = Math.toRadians(by), sn = Quat.sin(a), cs = Quat.cos(a);
			round(fx, fz, i, sn, cs);
			round(sx, sz, i, sn, cs);
			round(tx, tz, i, sn, cs);
			syaw[i] += by;
			fyaw[i] += by;
		}
	}

	private void round(double[] x, double[] z, int i, double sn, double cs) {
		double dx = x[i] - rx, dz = z[i] - rz;
		x[i] = rx + dx * cs - dz * sn;
		z[i] = rz + dx * sn + dz * cs;
	}

	/** Keeps foot {@code i}, in the air, this near under its joint (share of the leg). */
	private void within(int i, double far) {
		home(i, 1.0, w);
		double dx = fx[i] - w[0], dz = fz[i] - w[2], d = Math.sqrt(dx * dx + dz * dz), most = far * build.length[i];
		if (d > most) {
			fx[i] = w[0] + dx / d * most;
			fz[i] = w[2] + dz / d * most;
		}
	}

	/** Keeps foot {@code i}, in the air, off the leg beside it and the one before or behind it. */
	private void apart(int i) {
		v[0] = fx[i];
		v[2] = fz[i];
		apart(i, v, false);
		fx[i] = v[0];
		fz[i] = v[2];
	}

	private void apart(int i, double[] at, boolean goingTo) {
		double a = Math.toRadians(yaw), sn = Quat.sin(a), cs = Quat.cos(a);
		for (int pass = 0; pass < 2; pass++) {
			int o = pass == 0 ? i ^ 1 : i ^ 2;
			boolean to = goingTo && up[o] && o != lame && !airborne;
			double dx = at[0] - (to ? tx[o] : fx[o]), dz = at[2] - (to ? tz[o] : fz[o]);
			double bx = dx * cs + dz * sn, bz = dz * cs - dx * sn;
			if (pass == 0) {
				double need = build.halfX[i] + build.halfX[o] + 0.6 * build.pixel;
				double had = Math.abs(build.x[i] - build.x[o]);
				need = Math.min(need, had);
				double side = Math.signum(build.x[i] - build.x[o]);
				if (bx * side < need) {
					double by = need * side - bx;
					at[0] += by * cs;
					at[2] += by * sn;
				}
			} else {
				double need = Math.min(build.halfZ[i] + build.halfZ[o] + 1.2 * build.pixel, build.spine);
				double side = i < 2 ? 1.0 : -1.0;
				if (bz * side < need && Math.abs(bx) < (build.halfX[i] + build.halfX[o]) * 1.1) {
					double by = need * side - bz;
					at[0] -= by * sn;
					at[2] += by * cs;
				}
			}
		}
	}

	private void step() {
		if (landing) {
			// down on all of them where they are
			landing = false;
			for (int i = 0; i < 4; i++) {
				if (i == lame) {
					continue;
				}
				// (they came down with it, the most of the way: where they were the tick before it has left behind)
				fx[i] += vx * TICK * COMES;
				fz[i] += vz * TICK * COMES;
				double on = feet.stand(fx[i], fz[i], ry + 0.35 * build.leg);
				if (on != Footholds.NONE && on > ry - 0.35 * build.leg) {
					plant(i, on);
				} else {
					lift(i);
				}
			}
		}
		double a = Math.toRadians(yaw), sn = Quat.sin(a), cs = Quat.cos(a);
		int aloft = 0;
		for (int i = 0; i < 4; i++) {
			if (i == lame) {
				carry(i);
			} else if (up[i]) {
				aloft++;
			}
		}
		// how far each has been left from its place, against how far it reaches
		double wide = wide(), speed = Math.sqrt(vx * vx + vz * vz) * TICK;
		double gx = (vx + ovx) * TICK * 0.5, gz = (vz + ovz) * TICK * 0.5;
		for (int i = 0; i < 4; i++) {
			urge[i] = 0.0;
			if (up[i] || i == lame) {
				continue;
			}
			stood[i]++;
			home(i, wide, w);
			double l = build.length[i], dx = fx[i] - w[0], dz = fz[i] - w[2];
			double bx = dx * cs + dz * sn, bz = dz * cs - dx * sn;
			double ax = (dx - gx) * cs + (dz - gz) * sn, az = (dz - gz) * cs - (dx - gx) * sn;
			double u = Math.max(span(i, bx, bz), 0.9 * span(i, ax, az));
			if (spare[i] > 0.0 && pace < 0.3 && Math.abs(Math.sqrt(dx * dx + dz * dz) - spare[i]) < 0.06 * l) {
				// (there is nowhere nearer)
				u = 0.0;
			}
			u = Math.max(u, Math.abs(Figure.wrap(fyaw[i] - yaw)) / 32.0);
			if (Math.abs(ry - fy[i] - below[i]) > 0.3 * l) {
				// (the body was set up on a step: it's brought up after it)
				u = Math.max(u, 2.0);
			}
			if (hurt[i] > LAME) {
				u *= 1.35;
			}
			urge[i] = u;
		}
		boolean moving = speed > 0.02 || reel > 0;
		hops = false;
		if (build.stubby && moving && aloft == 0) {
			// legs with no knee to lift them by: it hops, all of them at once
			for (int i = 0; i < 4; i++) {
				hops |= !up[i] && i != lame && urge[i] >= STEPS;
			}
			for (int i = 0; hops && i < 4; i++) {
				if (i != lame) {
					lift(i);
					takes[i] = QUICK;
					aloft++;
				}
			}
		}
		for (int pass = 0; pass < 4; pass++) {
			int next = -1;
			for (int i = 0; i < 4; i++) {
				if (!up[i] && i != lame && stood[i] >= 1 && (next < 0 || urge[i] > urge[next])) {
					next = i;
				}
			}
			if (next < 0) {
				break;
			}
			double u = urge[next];
			boolean pair = aloft == 1 && up[3 - next];
			double needs = aloft == 0 ? STEPS : pair ? 0.5 * STEPS : aloft == 1 ? 0.9 : aloft == 2 ? 1.0 : 1.12;
			if (lame >= 0 && aloft > 0) {
				needs = aloft == 1 ? 0.85 : 1.0;
			}
			if (u < needs) {
				break;
			}
			lift(next);
			aloft++;
			int across = 3 - next;
			if (aloft == 1 && moving && across != lame && !up[across] && stood[across] >= 1 && urge[across] > 0.45 * STEPS) {
				lift(across);
				aloft++;
			}
		}
		if (aloft == 0 && !moving) {
			// stood again, it puts its feet back one by one
			int next = -1;
			double most = 0.0;
			for (int i = 0; i < 4; i++) {
				if (i == lame) {
					continue;
				}
				home(i, wide, w);
				double dx = fx[i] - w[0], dz = fz[i] - w[2], far = (Math.sqrt(dx * dx + dz * dz) - spare[i]) / (HOME * build.leg);
				far = Math.max(far, Math.abs(Figure.wrap(fyaw[i] - yaw)) / 2.5);
				if (far > 1.0 && far > most && stood[i] >= 2) {
					most = far;
					next = i;
				}
			}
			if (next >= 0) {
				lift(next);
				// (and the one across from it along with it)
				int across = 3 - next;
				if (across != lame && lame < 0) {
					home(across, wide, w);
					double dx = fx[across] - w[0], dz = fz[across] - w[2];
					if (Math.sqrt(dx * dx + dz * dz) - spare[across] > HOME * build.leg && stood[across] >= 2) {
						lift(across);
					}
				}
			}
		}
		for (int i = 0; i < 4; i++) {
			if (up[i] && i != lame) {
				swing(i);
			}
		}
		// (and once more when all have moved: the one beside it went, or came down, after it)
		for (int i = 0; i < 4; i++) {
			if (up[i] && i != lame) {
				apart(i);
			}
		}
	}

	/** How much of its reach a foot is from its place (body space): less towards the leg before or behind it. */
	private double span(int i, double x, double z) {
		double l = build.length[i] * (build.stubby ? 0.75 : 1.0), reach = REACH * l;
		double between = Math.max(0.2 * l, (build.spine - build.halfZ[0] - build.halfZ[2] - 1.2 * build.pixel) * 0.5);
		if (i < 2 == z < 0.0) {
			reach = Math.min(reach, between);
		}
		double a = x / (WIDE * l), b = z / reach;
		return Math.sqrt(a * a + b * b);
	}

	private void lift(int i) {
		up[i] = true;
		sx[i] = tx[i] = fx[i];
		sy[i] = ty[i] = fy[i];
		sz[i] = tz[i] = fz[i];
		syaw[i] = fyaw[i];
		through[i] = held[i] = 0;
		double speed = Math.sqrt(vx * vx + vz * vz) * TICK;
		double slow = 6.2 * root * (reel > 0 ? 0.85 : 1.0);
		takes[i] = Math.max(build.stubby ? SHORT : QUICK, (int) Math.rint(slow - speed / (0.07 * build.leg)));
		lifts[i] = build.stubby ? (hops ? HOPS : STUBS) * build.pixel : Math.max(LIFTED * build.pixel, (takes[i] > QUICK ? LIFT : HURRIED) * build.length[i]);
	}

	private void plant(int i, double on) {
		up[i] = false;
		stood[i] = 0;
		below[i] = ry - on;
		through[i] = held[i] = 0;
		fy[i] = on;
		tx[i] = fx[i];
		ty[i] = on;
		tz[i] = fz[i];
	}

	/** One tick of a step: picked up first, carried over, set down. */
	private void swing(int i) {
		int left = Math.max(0, takes[i] - through[i] - 1);
		// where the trunk will be when it comes down, and half as long again as it will stand
		double keep = 1.0, sum = 0.0;
		for (int k = 0; k < left; k++) {
			keep *= lasts;
			sum += keep;
		}
		double after = sum + keep * lasts / Math.max(0.15, 1.0 - lasts * 0.85) * 0.55;
		home(i, wide(), w);
		double ax = bound(vx * TICK * after + ovx * TICK * Math.min(left, 2), 2.0), az = bound(vz * TICK * after + ovz * TICK * Math.min(left, 2), 2.0);
		double comes = sum, hx = w[0] + vx * TICK * comes, hz = w[2] + vz * TICK * comes;
		double gx = w[0] + ax - hx, gz = w[2] + az - hz, g = Math.sqrt(gx * gx + gz * gz), most = (build.stubby ? 0.3 : 0.42) * build.length[i];
		double k = g > most ? most / g : 1.0;
		v[0] = hx + gx * k;
		v[2] = hz + gz * k;
		if (last[i] && rounds > 0.0) {
			double swings = Quat.cos(round + rounds * left) * (i < 2 ? swingsFront : swingsHind), a = Math.toRadians(yaw);
			double ahead = gait != null ? gait.ahead(i, left) : Quat.sin(build.walks(i, i == 0 || i == 3 ? swings : -swings)) * build.length[i];
			home(i, 1.0, w);
			v[0] = w[0] + vx * TICK * left - Quat.sin(a) * ahead;
			v[2] = w[2] + vz * TICK * left + Quat.cos(a) * ahead;
		}
		apart(i, v, true);
		double wantX = v[0], wantZ = v[2];
		double dx = wantX - sx[i], dz = wantZ - sz[i], d = Math.sqrt(dx * dx + dz * dz);
		if (through[i] < takes[i] - 1 || held[i] > 0) {
			double nx = d > 1.0E-6 ? dx / d : 0.0, nz = d > 1.0E-6 ? dz / d : 1.0;
			double a = Math.toRadians(yaw), side = Math.signum(build.x[i]);
			int o = i ^ 1;
			double fine = feet.stand(wantX, wantZ, ry + 0.45 * build.leg);
			if (fine != Footholds.NONE && Math.abs(fine - ry) < 0.02 && !feet.tight(wantX, wantZ, fine)) {
				tx[i] = wantX;
				ty[i] = fine;
				tz[i] = wantZ;
			} else if (feet.search(wantX, wantZ, nx, nz, ry, 0.62 * build.leg, hx, hz, MOST * 0.85 * build.length[i], up[o] ? tx[o] : fx[o],
				up[o] ? tz[o] : fz[o], Quat.cos(a) * side, Quat.sin(a) * side)) {
				tx[i] = feet.x;
				ty[i] = feet.y;
				tz[i] = feet.z;
			} else {
				tx[i] = wantX;
				ty[i] = ry;
				tz[i] = wantZ;
			}
		}
		through[i]++;
		double s = Math.min(1.0, (double) through[i] / takes[i]);
		home(i, 1.0, w);
		if (s >= 1.0) {
			double ex = tx[i] - w[0], ez = tz[i] - w[2], far = Math.sqrt(ex * ex + ez * ez);
			double rx = tx[i] - fx[i], rz = tz[i] - fz[i], rush = Math.sqrt(rx * rx + rz * rz);
			if (far > MOST * build.length[i] && held[i] < HELD || rush > 0.45 * build.length[i] && held[i] < NEARS) {
				// its spot isn't under it yet, or any more: a little longer in the air
				held[i]++;
				through[i]--;
				s = Math.max(0.5, (takes[i] - 1.0) / takes[i]);
			}
		}
		// (with time for it, it's picked up before it goes anywhere, and is over its spot before it's put down)
		boolean slow = takes[i] > (build.stubby ? SHORT : QUICK);
		double over = slow ? smooth((through[i] - 1.0) / (takes[i] - 2.0)) : smooth((through[i] - SETS) / (takes[i] - 2.0 * SETS));
		double wasX = fx[i] + vx * TICK, wasZ = fz[i] + vz * TICK;
		fx[i] = sx[i] + (tx[i] - sx[i]) * over;
		fz[i] = sz[i] + (tz[i] - sz[i]) * over;
		// (a stubby leg hops there in so few that it has to)
		if (s < 1.0 && !build.stubby) {
			double goX = fx[i] - wasX, goZ = fz[i] - wasZ, goes = Math.sqrt(goX * goX + goZ * goZ), whips = WHIPS * build.length[i];
			if (goes > whips) {
				fx[i] = wasX + goX / goes * whips;
				fz[i] = wasZ + goZ / goes * whips;
			}
		}
		double ground = ty[i] > sy[i] ? sy[i] + (ty[i] - sy[i]) * Math.min(1.0, s * 2.4) : sy[i] + (ty[i] - sy[i]) * Math.max(0.0, s * 2.0 - 1.0);
		// (clear of the ground from its first tick to its last)
		double lift = s >= 1.0 ? 0.0 : build.stubby ? lifts[i]
			: Math.min(lifts[i], Math.max((Math.sqrt(vx * vx + vz * vz) * TICK > GOES * build.leg ? HASTES : PICKS) * build.pixel,
				build.length[i] * (1.0 - Quat.cos(FOLDS * Math.min(through[i], takes[i] - through[i])))));
		if (!build.stubby && up[0] && up[1] && up[2] && up[3]) {
			lift = Math.min(lift, ALONE * build.pixel);
		}
		if (s < 1.0) {
			double clear = feet.clear(fx[i], fz[i], ry + 0.7 * build.leg);
			if (clear != Footholds.NONE) {
				ground = Math.max(ground, clear);
			}
			within(i, MOST);
			apart(i);
		}
		fy[i] = ground + lift;
		fyaw[i] = syaw[i] + Figure.wrap(yaw - syaw[i]) * over;
		if (s >= 1.0) {
			fyaw[i] = yaw;
			plant(i, ty[i]);
			home(i, wide(), w);
			double ex = tx[i] - w[0], ez = tz[i] - w[2], astray = Math.sqrt(ex * ex + ez * ez);
			tries[i] = astray > HOME * build.leg ? tries[i] + 1 : 0;
			spare[i] = tries[i] >= 2 && pace < 0.3 ? astray : 0.0;
		}
	}

	/** A badly hurt leg, held up under the body and swinging a little with it. */
	private void carry(int i) {
		up[i] = true;
		home(i, 1.0, w);
		double l = build.length[i], a = Math.toRadians(yaw), tuck = (i < 2 ? -0.06 : 0.08) * l;
		double ax = w[0] - Quat.sin(a) * tuck, az = w[2] + Quat.cos(a) * tuck, ay = ry + (build.stubby ? STUBS * build.pixel : Math.max(CLEARS * build.pixel, 0.17 * l));
		double bx = fx[i] + vx * TICK, bz = fz[i] + vz * TICK, by = fy[i] + vy * TICK;
		fy[i] = Math.max(ry, by + bound(ay - by, 0.1 * l));
		if (fy[i] > ry + 1.0 * build.pixel || Math.abs(ax - bx) + Math.abs(az - bz) < 0.02 * l) {
			fx[i] = bx + (ax - bx) * 0.3;
			fz[i] = bz + (az - bz) * 0.3;
		}
		fyaw[i] = yaw;
		tx[i] = fx[i];
		ty[i] = ry;
		tz[i] = fz[i];
		within(i, MOST);
		apart(i);
	}

	/** How high the trunk rides: as its legs let it, and giving a little when it is at work. */
	private void ride() {
		double low = 0.02 * Math.min(1.0, effort) + (braced > 0 ? 0.1 * braceBy : 0.0);
		if (build.stubby) {
			low *= 0.5;
		}
		crouch += bound(low * build.leg - crouch, 0.025 * build.leg);
		double s = 1.0 / root, w1 = 16.0 * s, d1 = 2.0 * 0.8 * w1;
		for (int k = 0; k < 3; k++) {
			hv += (w1 * w1 * (-crouch - h) - d1 * hv) * STEP;
			h += hv * STEP;
		}
		if (h > 0.0) {
			h = 0.0;
			hv = Math.min(0.0, hv);
		}
		h = Math.max(h, -LEFT * build.leg);
		turned();
		now.y = h;
		if (build.stubby && !airborne) {
			// its hop: up with its feet
			double hop = 9.0;
			for (int i = 0; i < 4; i++) {
				if (i != lame) {
					hop = Math.min(hop, up[i] ? Math.min(fy[i] - Math.max(sy[i], ty[i]), HOPS * build.pixel) : 0.0);
				}
			}
			now.y += Math.max(0.0, hop);
		}
		place(now);
		// no leg is longer than it is
		double most = 0.0;
		for (int pass = 0; pass < 2; pass++) {
			double over = 0.0;
			for (int i = 0; i < 4; i++) {
				if (i == lame || airborne || up[i]) {
					continue;
				}
				now.hip(build, i, v);
				double a = Math.toRadians(yaw), sn = Quat.sin(a), cs = Quat.cos(a);
				double wx = fx[i] - rx, wz = fz[i] - rz, dx = wx * cs + wz * sn - v[0], dz = wz * cs - wx * sn - v[2];
				double l = build.length[i], x = bound(dx / l, 0.9), z = bound(dz / l, 0.9);
				double left = l * l - dx * dx - dz * dz;
				double tall = Math.sqrt(Math.max(left, 0.2 * l * l)) + BeastFigure.raise(build, i, StrictMath.asin(z), StrictMath.asin(x));
				over = Math.max(over, v[1] - (fy[i] - ry + tall));
			}
			if (over <= 1.0E-9) {
				break;
			}
			now.y = Math.max(now.y - over, -LEFT * build.leg);
			most += over;
		}
		if (most > 0.0) {
			// held down by its legs: it comes up again from there
			h = now.y;
			hv = Math.min(hv, 0.0);
		}
	}

	private void turned() {
		Quat.turn(0.0, swing, 0.0, now.turn, 0);
		Quat.turn(pitch, 0.0, 0.0, q, 0);
		Quat.mul(now.turn, 0, q, 0, now.turn, 0);
		Quat.turn(0.0, 0.0, roll, q, 0);
		Quat.mul(now.turn, 0, q, 0, now.turn, 0);
		Quat.turn(0.0, look, 0.0, now.head, 0);
		Quat.turn(nod, 0.0, tilt, q, 0);
		Quat.mul(now.head, 0, q, 0, now.head, 0);
	}

	private final double[] q = new double[4];

	private void place(BeastFigure f) {
		double a = Math.toRadians(yaw), sn = Quat.sin(a), cs = Quat.cos(a);
		f.rootX = rx;
		f.rootY = ry;
		f.rootZ = rz;
		f.yaw = yaw;
		f.x = ox * cs + oz * sn;
		f.z = oz * cs - ox * sn;
	}

	private void keep(BeastFigure f) {
		place(f);
		if (f.rest) {
			f.y = 0.0;
			Quat.identity(f.turn, 0);
			Quat.identity(f.head, 0);
		} else if (state == BalanceBody.State.FALLING) {
			turned();
			f.y = h;
		}
		for (int i = 0; i < 4; i++) {
			f.fx[i] = fx[i];
			f.fy[i] = fy[i];
			f.fz[i] = fz[i];
			f.fyaw[i] = fyaw[i];
		}
		f.knees(build, was);
	}

	/** Whether it is still catching itself, and whether the game's own pose may have it back. */
	private void judge() {
		double worst = 0.0;
		boolean down = true;
		for (int i = 0; i < 4; i++) {
			if (i == lame) {
				continue;
			}
			down &= !up[i];
			worst = Math.max(worst, urge[i]);
		}
		double turns = Math.abs(rollV) + Math.abs(pitchV) + Math.abs(swingV) + 4.0 * (Math.abs(roll - rollFrom) + Math.abs(pitch - pitchFrom) + Math.abs(swing));
		double to = Math.min(1.0, (down ? 0.0 : 0.5) + worst * 0.4 + turns * 0.35 + pace * 0.06 / root + (reel > 0 ? reelHard : 0.0));
		effort += (to - effort) * (to > effort ? 0.6 : 0.2);
		boolean busy = reel > 0 || airborne || since < 4;
		boolean quiet = pace < 0.3 && down && !busy && turns < 0.25 && Math.abs(ox) + Math.abs(oz) < 0.1 * build.leg;
		still = quiet ? still + 1 : 0;
		boolean sound = lame < 0;
		for (int i = 0; i < 4; i++) {
			sound &= hurt[i] <= LAME;
		}
		boolean walks = !free && evenly >= EVENLY && footed >= EVENLY && !busy;
		if (braced > 0) {
			state = BalanceBody.State.BRACING;
		} else {
			state = still >= 2 || walks || lame >= 0 && settled() ? BalanceBody.State.STEADY : BalanceBody.State.CATCHING;
		}
		boolean back = sound && braced <= 0 && (walks || still >= SETTLED && home());
		leaves = back && walks;
		leaving = leaves ? leaving + 1 : 0;
		if (leaves) {
			give = 0.0;
			for (int i = 0; i < 4; i++) {
				last[i] |= up[i] && through[i] == 1 && goesAhead(i);
				if (outrun()) {
					own[i] = Math.max(0.0, own[i] - 1.0 / SWEPT);
				} else if (last[i]) {
					own[i] = up[i] ? Math.min(own[i], (takes[i] - through[i]) / OVER) : 0.0;
				}
				give = Math.max(give, own[i]);
			}
		} else {
			give = back ? Math.max(0.0, give - 1.0 / FADE) : Math.min(1.0, give + 0.5);
			for (int i = 0; i < 4; i++) {
				own[i] = back ? Math.min(own[i], give) : Math.min(1.0, own[i] + 0.5);
				last[i] = false;
			}
		}
		if (back && give <= 0.0) {
			rest();
			state = BalanceBody.State.STEADY;
		}
	}

	/** See {@link #OUTRUN}. */
	private boolean outrun() {
		return pace * TICK > OUTRUN * build.leg;
	}

	/** Whether the game's walk has leg {@code i} out in front by the time it comes down from the step it begins. */
	private boolean goesAhead(int i) {
		if (gait != null && rounds > 0.0) {
			return leaving > WAITS || last[0] || last[1] || last[2] || last[3] || gait.ahead(i, takes[i] - 1) > 0.15 * build.length[i];
		}
		double ahead = Quat.cos(round + rounds * (takes[i] - 1)) * Math.signum(i < 2 ? swingsFront : swingsHind);
		// (once one has gone the others follow with their next steps, or they'd walk through each other)
		return rounds <= 0.0 || leaving > WAITS || last[0] || last[1] || last[2] || last[3] || (i == 0 || i == 3 ? ahead : -ahead) > 0.3;
	}

	/**
	 * Where the game's own walk is in its round, {@code at}, and how far that goes in a tick (radians): each leg is turned
	 * by the cosine of it at the hip, right front and left hind forward as the others go back, so far as {@code front} and
	 * {@code hind} say (radians; under 0 the other way round). Say it each tick, before the body's own.
	 */
	public void gait(double at, double by, double front, double hind) {
		round = at;
		rounds = by;
		swingsFront = front;
		swingsHind = hind;
	}

	/** The same for a walk that is drawn so instead (null: the game's own is). Say it each tick, before the body's own. */
	public void gait(BeastGait walk) {
		gait = walk;
		rounds = walk == null ? 0.0 : walk.by();
	}

	/** Standing on three, with nothing to catch. */
	private boolean settled() {
		return pace < 0.3 && since > 12 && reel <= 0 && effort < 0.3;
	}

	private boolean home() {
		for (int i = 0; i < 4; i++) {
			home(i, 1.0, w);
			double dx = fx[i] - w[0], dz = fz[i] - w[2];
			if (i != lame && Math.sqrt(dx * dx + dz * dz) - spare[i] > 1.3 * HOME * build.leg) {
				return false;
			}
		}
		return true;
	}

	/** Lost: it goes over the way it was driven, its legs going from under it. */
	private void topple() {
		double a = Math.toRadians(yaw), sn = Quat.sin(a), cs = Quat.cos(a);
		if (fallSide == 0.0) {
			double side = vx * cs + vz * sn;
			fallSide = side >= 0.0 ? -1.0 : 1.0;
		}
		rollV += fallSide * 9.0 / root * TICK * (0.6 + Math.abs(roll) * 3.0);
		rollV = bound(rollV, 5.0 / root);
		roll = bound(roll + rollV * TICK, 1.45);
		swing += swingV * TICK * 0.5;
		swingV *= 0.9;
		double over = Math.abs(roll) / 1.45;
		h = -(build.midY - Math.max(build.halfX[0] * 2.0, 0.5 * build.across)) * over * over;
		for (int i = 0; i < 4; i++) {
			up[i] = true;
			now.hip(build, i, v);
			double l = build.length[i] * 0.97, sway = Quat.sin(roll), down = Quat.cos(roll);
			double x = v[0] + sway * l, y = v[1] - down * l, z = v[2];
			fx[i] = rx + x * cs - z * sn;
			fy[i] = ry + Math.max(0.0, y);
			fz[i] = rz + x * sn + z * cs;
			fyaw[i] = yaw;
		}
	}

	private double fallSide;

	/** The pose {@code partial} (0 to 1) of the way from the last tick to this one. */
	public void sample(float partial, BeastPose out) {
		drawn.mix(was, now, partial);
		drawn.pose(build, out);
	}

	/** How much of the pose to draw (0 to 1): the rest is the game's own. */
	public float share(float partial) {
		return (float) (giveO + (give - giveO) * partial);
	}

	/** As {@link #share(float)}, for leg {@code i}. */
	public float share(int i, float partial) {
		return (float) (ownO[i] + (own[i] - ownO[i]) * partial);
	}

	/** How much of a leg's fold shows with {@code share} of its pose: longer than the rest, as it holds the foot off the ground. */
	public static float folds(float share) {
		return share * (2.0F - share);
	}

	/** Whether the game walks it on evenly: its legs are going over to that walk, or will, and it must be going by then. */
	public boolean walksOn() {
		return !resting && (leaves || evenly > 0 && footed > 0 && reel <= 0);
	}

	public BalanceBody.State state() {
		return state;
	}

	/** Standing in the game's own pose, or walking its walk: nothing of this one shows. */
	public boolean resting() {
		return resting;
	}

	/** The way it faces (degrees): the way it was last told, or still coming round to that. */
	public double yaw() {
		return yaw;
	}

	// ---- Going limp ----

	/**
	 * A ragdoll of {@code rig} in the pose of the latest tick, moving as it moves now: {@link BalanceBody#handover} for a body
	 * on four legs. A ragdoll's legs are a way each, from trunk to foot: here that of their upper halves, as they're drawn.
	 * What its points can't say is in {@link #rest}. Allocates; meant for the moment it falls.
	 *
	 * @param looks which way the game has its head turned from the way the trunk faces, and {@code nods} how far down (degrees)
	 */
	public RagdollBody handover(RagdollRig rig, double looks, double nods) {
		if (rig.shape != RagdollRig.Shape.QUADRUPED) {
			return RagdollBody.standing(rig, now.rootX, now.rootY, now.rootZ, (float) now.yaw);
		}
		RagdollBody body = new RagdollBody(rig);
		BeastPose pose = new BeastPose();
		was.pose(build, pose);
		points(pose, rig, looks, nods, body.px, body.py, body.pz);
		now.pose(build, pose);
		points(pose, rig, looks, nods, body.x, body.y, body.z);
		for (int i = 0; i < 4; i++) {
			along(body, RagdollRig.FR_FOOT + i, RagdollRig.FRONT_RIGHT + i, 0.3);
		}
		along(body, RagdollRig.MUZZLE, RagdollRig.SNOUT, 0.6);
		return body;
	}

	/**
	 * The rest of the pose {@link #handover} gives: how far each leg is folded, the lower half about its own x (as
	 * {@link BeastPose#bend}), into {@code folds}; the whole turn of each leg, then of the head with its look, and then of what
	 * the balance does to the head alone, as the trunk sees them (body space, four numbers each), into {@code turns}; and how
	 * far each joint is from where the trunk would have it, on the trunk's own axes (blocks, three each), into {@code joints}.
	 */
	public void rest(double looks, double nods, double[] folds, double[] turns, double[] joints) {
		BeastPose pose = new BeastPose();
		now.pose(build, pose);
		double[] at = new double[3];
		for (int i = 0; i < 4; i++) {
			folds[i] = pose.bend[i];
			Quat.from(pose.turn, 0, pose.legTurn, i * 4, turns, i * 4);
			placed(pose, build.x[i], build.y[i], build.z[i], at);
			for (int k = 0; k < 3; k++) {
				at[k] = (k == 0 ? build.x[i] + pose.legX[i] : k == 1 ? build.y[i] + pose.legY[i] : build.z[i] + pose.legZ[i]) - at[k];
			}
			double[] back = {-pose.turn[0], -pose.turn[1], -pose.turn[2], pose.turn[3]};
			Quat.rotate(back, 0, at, 0);
			System.arraycopy(at, 0, joints, i * 3, 3);
		}
		head(pose, looks, nods, turns, 16);
		Quat.copy(pose.head, 0, turns, 20);
	}

	/** The head's whole turn on the trunk, the way the game has it looking and the balance's own over that. */
	private static void head(BeastPose pose, double looks, double nods, double[] out, int o) {
		double[] a = new double[4], b = new double[4];
		Quat.turn(0.0, -Math.toRadians(looks), 0.0, a, 0);
		Quat.turn(Math.toRadians(nods), 0.0, 0.0, b, 0);
		Quat.mul(a, 0, b, 0, b, 0);
		Quat.mul(pose.head, 0, b, 0, out, o);
	}

	/** Where the trunk has a place of its own at rest (body space), body space. */
	private void placed(BeastPose pose, double x, double y, double z, double[] out) {
		out[0] = x;
		out[1] = y - build.midY;
		out[2] = z - build.midZ;
		Quat.rotate(pose.turn, 0, out, 0);
		out[0] += pose.x;
		out[1] += pose.y + build.midY;
		out[2] += pose.z + build.midZ;
	}

	private void points(BeastPose pose, RagdollRig rig, double looks, double nods, double[] x, double[] y, double[] z) {
		double[] v = new double[3], q = new double[4];
		double raise = 0.0;
		for (int i = 0; i < rig.count; i++) {
			raise = Math.max(raise, rig.radius[i] - rig.restY[i]);
		}
		for (int i = 0; i < rig.count; i++) {
			if (i == RagdollRig.MUZZLE || i >= RagdollRig.FR_FOOT && i <= RagdollRig.BL_FOOT) {
				continue;
			}
			placed(pose, rig.restX[i], rig.restY[i], rig.restZ[i], v);
			x[i] = v[0];
			y[i] = v[1];
			z[i] = v[2];
		}
		for (int i = 0; i < 4; i++) {
			int root = RagdollRig.FRONT_RIGHT + i, tip = RagdollRig.FR_FOOT + i;
			v[0] = v[2] = 0.0;
			v[1] = -far(rig, root, tip);
			Quat.rotate(pose.legTurn, i * 4, v, 0);
			x[tip] = x[root] + v[0];
			y[tip] = y[root] + v[1];
			z[tip] = z[root] + v[2];
		}
		head(pose, looks, nods, q, 0);
		Quat.mul(pose.turn, 0, q, 0, q, 0);
		v[0] = v[1] = 0.0;
		v[2] = far(rig, RagdollRig.SNOUT, RagdollRig.MUZZLE);
		Quat.rotate(q, 0, v, 0);
		x[RagdollRig.MUZZLE] = x[RagdollRig.SNOUT] + v[0];
		y[RagdollRig.MUZZLE] = y[RagdollRig.SNOUT] + v[1];
		z[RagdollRig.MUZZLE] = z[RagdollRig.SNOUT] + v[2];
		double a = Math.toRadians(pose.yaw), sn = Quat.sin(a), cs = Quat.cos(a);
		for (int i = 0; i < rig.count; i++) {
			double bx = x[i], bz = z[i];
			x[i] = pose.rootX + bx * cs - bz * sn;
			y[i] += pose.rootY + raise;
			z[i] = pose.rootZ + bx * sn + bz * cs;
		}
	}

	private static double far(RagdollRig rig, int a, int b) {
		double x = rig.restX[a] - rig.restX[b], y = rig.restY[a] - rig.restY[b], z = rig.restZ[a] - rig.restZ[b];
		return Math.sqrt(x * x + y * y + z * z);
	}

	/** Leaves point {@code p} only the share {@code keep} of its speed past point {@code root}'s. */
	private static void along(RagdollBody body, int p, int root, double keep) {
		double x = body.x[root] - body.px[root], y = body.y[root] - body.py[root], z = body.z[root] - body.pz[root];
		body.px[p] = body.x[p] - x - (body.x[p] - body.px[p] - x) * keep;
		body.py[p] = body.y[p] - y - (body.y[p] - body.py[p] - y) * keep;
		body.pz[p] = body.z[p] - z - (body.z[p] - body.pz[p] - z) * keep;
	}

	/** How hard it is fighting for its balance, 0 to 1. */
	public double effort() {
		return resting ? 0.0 : effort;
	}

	/** Whether foot {@code i} is on the ground. */
	public boolean planted(int i) {
		return !up[i];
	}

	public BeastBuild build() {
		return build;
	}

	private static double bound(double v, double most) {
		return Math.max(-most, Math.min(most, v));
	}

	private static double smooth(double s) {
		double t = Math.max(0.0, Math.min(1.0, s));
		return t * t * (3.0 - 2.0 * t);
	}
}
