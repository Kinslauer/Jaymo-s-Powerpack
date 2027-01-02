package com.jaymoskitchen.ragdoll.balance;

import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollRig;

/**
 * A person keeping its balance: shoved, it shifts its weight, steps to catch itself, throws its arms out, catches itself
 * on a wall, or loses its feet and is handed to the ragdoll. No Minecraft types, no allocation once running, and the same
 * calls with the same build and seed always give the same motion.
 *
 * <h2>Once a tick</h2>
 * Call exactly one of:
 * <ul>
 * <li>{@link #tickFollowed}: the game moves the body and this keeps up with it. Give the position and body yaw <b>as they
 * are drawn at the end of this tick</b>: on a client that is the entity's {@code getX()/getY()/getZ()} and
 * {@code yBodyRot} after its own tick, which for a mob or another player is already smoothed over the last packets. Feet
 * are planted in the world under that path, so any other position (the server's newest, say) would make them slide.</li>
 * <li>{@link #tickFree}: nobody moves it but its own weight (films, checks). Read where it is from the pose's root.</li>
 * </ul>
 * Then, each frame, {@link #sample} with the partial tick. It stands between the last two ticks given, as the game's own
 * {@code lerp(partial, xo, x)} does.
 *
 * <h2>A shove in the game</h2>
 * When the shove lands call {@link #shove} with the entity's new speed, or nothing at all: a followed body that is
 * suddenly driven off takes it as a shove to the chest. {@link #stagger} is for reels that go on after the push is
 * spent (a broken posture's 30 ticks); it also says that the body is meant to keep its feet, so a free one scrambles after
 * a shove that would otherwise throw it down. {@link #brace} before a blow it sees coming.
 */
public final class BalanceBody {
	/**
	 * A followed body with a hurt leg keeps its own steps up while the game walks it: it limps, its feet planted in the
	 * world, and {@link #share} stays 1. Only a sound one gives way to the game's walk.
	 */
	public static final boolean WALKS_HURT = true;

	public enum State {
		/** On its feet, still or walking, nothing to catch. */
		STEADY,
		/** Off balance: stepping, arms out. */
		CATCHING,
		/** Set against a blow it expects. */
		BRACING,
		/** Held up by a wall, with a hand or its back. */
		LEANING,
		/** Past saving. Take {@link #handover} now; the body goes on toppling loosely until then. */
		FALLING
	}

	// ---- What it can do. Lengths are for a player's model and are scaled by the build's size; times are seconds. ----

	private static final double TICK = 0.05, STEP = TICK / 3.0, GRAVITY = 32.0;
	/** How fast legs planted on the ground take a shove's speed out of the body, a second (the game's ground takes 12). */
	private static final double LEGS = 10.0;
	/** How far round a sole's middle the weight can be borne, and how much further hips and arms can stretch that. */
	private static final double SOLE = 0.12, HIPS = 0.09;
	/** The furthest a foot may be set down from the hips, and may be left behind before it has to lift. */
	private static final double REACH = 0.50, TRAIL = 0.55;
	/** A step takes this long, hurried and not; a catching foot is set down this much past where the weight would stop. */
	private static final double QUICK = 0.125, SLOW = 0.27, PAST = 0.05;
	/** How long (seconds) a body that saw nothing coming is off balance before it starts to step. */
	private static final double REACT = 0.035;
	/**
	 * Further off than this (blocks, past the edge of its feet) for this long (seconds) and it is lost. Knocked clean off the
	 * ground, with no foot down to step from, it is lost at once if its weight is going to travel the last of these.
	 */
	private static final double LOST = 1.05, LOST_FOR = 0.12, THROWN = 0.72;
	/** Told to reel, not fall, it scrambles after its weight on any shove slower than this, blocks a second. */
	private static final double CLINGS = 22.0;
	/** The most a lifted foot folds its knee in one step of the solver. */
	private static final double FOLD = Math.toRadians(9.0);
	/** The most a leg may swing about its hip, and fold (half its knee's bend), in one step of the solver. */
	private static final double SWINGS = Math.toRadians(6.4), FOLDS = Math.toRadians(3.2);
	/** The highest edge a foot is set up onto while staggering; a higher one stops the shins, this far from the hips. */
	private static final double STEP_UP = 0.3, SHINS = 0.28;
	/** Landing faster than this, legs fold, blocks a second. */
	private static final double HARD_LANDING = 9.5;
	/** Less hurt than this a leg goes as a sound one does. */
	private static final double LAME = 0.05;
	/** Ticks of the last ease into the standing pose, and of giving way to the game's own walk. */
	private static final int EASE = 9, FADE = 6;

	private final Build build;
	private final long seed;
	private final double size, leg, px, lambda, omega2, kappa;
	private final UpperBody upper;
	private final Footholds feet;
	private final Figure was = new Figure(), now = new Figure(), drawn = new Figure();

	private long dice;
	private State state = State.STEADY;
	private boolean resting = true, mayFall = true, free, calm;
	private final double[] hurt = new double[2];

	// the weight: where it is over the ground and its speed (blocks a second); the hips' height and speed
	private double cx, cz, vx, vz, hipY, hipVy, hipX, hipZ, hipVx, hipVz;
	// the game's place for it (followed), the tick before and now, and its speed
	private double rx, ry, rz, yaw, rvx, rvz, tau;
	private final double[] turn = {0, 0, 0, 1};
	/** Followed: how far the hips have swayed from the game's place, and how fast. */
	private double ox, oz, ovx, ovz;

	// each foot: where it is (and where it started from and is going to), and how far through its step
	private final double[] fx = new double[2], fy = new double[2], fz = new double[2], fyaw = new double[2];
	private final double[] tx = new double[2], ty = new double[2], tz = new double[2], tyaw = new double[2];
	private final double[] by = new double[2], sy = new double[2], through = new double[2], lasts = new double[2], arc = new double[2];
	private final boolean[] swings = new boolean[2], homing = new boolean[2];
	/** When each foot last came down (in steps of the solver), and how much of its length its leg reached over last step: how far its knee was folded. */
	private final int[] landed = {-1, -1};
	private final double[] fold = {1.0, 1.0};
	private int clock;
	/** Each leg as the last step left it, the way the body faces: the way from hip to sole (a unit), and half its knee's bend. */
	private final double[] legAt = new double[6], half = new double[2];
	/** Swept off its spot by the hips rushing past: it skims the ground and bears no weight, but still slows the body. */
	private final boolean[] skims = new boolean[2];
	/** For how many steps of the solver a foot due on the ground has been held back from it. */
	private final int[] late = new int[2];

	// how far off balance it is: the edge of its feet to where its weight is going, and the same smoothed
	private double ex, ez, off, effort, lost, unsteady, nx, nz, sx, sz;
	private double crouch, quiet, hipsLeft;
	private int still, walking, ease, jolted = 1000, age, fade;
	private double homeX, homeY, homeZ;
	private boolean homeSet, airborne;
	private double level;

	// a reel, a brace, a wall
	private int reel, reelOf, nextLurch;
	/** Ticks left of being meant to stay up: whoever asks for a reel means it to keep its feet, so it fights harder for them. */
	private int meant;
	private double reelX, reelZ, reelHard, swayX, swayZ, swayTwist;
	private int braced;
	private double braceX, braceZ, braceBy;
	private int leaning;
	private final boolean[] hold = new boolean[2];
	private final double[] holdX = new double[2], holdY = new double[2], holdZ = new double[2];
	private double wallX, wallZ, wallAt = 9.0;
	private final double[] luck = new double[4];

	private final double[] a = new double[4], b = new double[4], v = new double[3], w = new double[3], acc = new double[2], near = new double[2];
	private final Figure rest = new Figure();
	/** Whether that standing pose is one off a hurt leg. */
	private boolean favours;

	public BalanceBody(Build build, long seed) {
		this.build = build;
		this.seed = seed;
		px = build.pixel();
		size = build.size();
		leg = build.leg();
		omega2 = GRAVITY / build.middle();
		// the falling way out of x'' = w2 x - LEGS x': the weight comes to rest over p = x + v / kappa if p is stood on
		lambda = (Math.sqrt(LEGS * LEGS + 4.0 * omega2) - LEGS) * 0.5;
		kappa = lambda + LEGS;
		upper = new UpperBody(build);
		feet = new Footholds(build);
		place(0.0, 0.0, 0.0, 0.0F);
	}

	/** Puts it standing at rest: soles at y, facing {@code yaw} (degrees, as Minecraft's). Forgets any motion and reel. */
	public void place(double x, double y, double z, float yaw) {
		dice = seed;
		state = State.STEADY;
		resting = true;
		calm = limping = false;
		rx = cx = hipX = x;
		ry = level = y;
		rz = cz = hipZ = z;
		this.yaw = Figure.wrap(yaw);
		hipY = y + leg;
		vx = vz = hipVy = hipVx = hipVz = rvx = rvz = ox = oz = ovx = ovz = 0.0;
		effort = off = lost = unsteady = crouch = ex = ez = 0.0;
		reel = braced = leaning = meant = 0;
		aloft = false;
		lands = evenly = 0;
		falling = above = flown = soak = 0.0;
		airs = 0;
		jolted = 1000;
		fade = 0;
		shoveX = shoveY = shoveZ = shiftX = shiftZ = offX = offZ = 0.0;
		face();
		for (int i = 0; i < 2; i++) {
			swings[i] = homing[i] = hold[i] = false;
			fx[i] = homeOf(i, x, z, true);
			fz[i] = homeOf(i, x, z, false);
			fy[i] = y;
			fyaw[i] = this.yaw;
		}
		skims[0] = skims[1] = met = false;
		fresh();
		stance();
		upper.reset(turn);
		upper.walls(null);
		restful();
		now.set(rest);
		was.set(rest);
	}

	/**
	 * How badly each leg is hurt, 0 to 1. A hurt leg gives under weight, steps slower and is stood on as little as can be:
	 * at rest it stands off it, and a followed body limps when the game walks it. May be told every tick; a small change
	 * in a leg that's hurt already doesn't make it shift its feet.
	 */
	public void hurt(float right, float left) {
		double r = clamp(right, 0, 1), l = clamp(left, 0, 1);
		if (r != hurt[0] || l != hurt[1]) {
			// (one that's slowly mending needn't shift its feet each time)
			boolean little = !free && Math.max(r, l) > LAME == Math.max(hurt[0], hurt[1]) > LAME && Math.abs(r - hurt[0]) + Math.abs(l - hurt[1]) < 0.06;
			hurt[0] = r;
			hurt[1] = l;
			if (!little) {
				wake();
			}
		}
	}

	/** What each hand carries, kilograms (a sword 1.5, a shield 6, a great hammer 8): a loaded arm swings lower and later. */
	public void load(double right, double left) {
		upper.load(0, right);
		upper.load(1, left);
		loads[0] = Math.max(0.0, right);
		loads[1] = Math.max(0.0, left);
	}

	/** Whether it may lose its feet at all (it may unless told). If not it scrambles on however hard it's driven. */
	public void mayFall(boolean may) {
		mayFall = may;
	}

	/**
	 * A shove, as the speed the game gives the entity: blocks a <b>tick</b>, world axes ({@code push(x, y, z)}).
	 * A free body is moved by it. A followed body only takes the jolt through trunk, head and arms, as the game does
	 * the moving.
	 *
	 * @param height where it lands, 0 the hips to 1 the head; 0.6 is the chest. A low one takes the feet from under it
	 */
	public void shove(double vx, double vy, double vz, double height) {
		double give = braced > 0 ? 1.0 - 0.3 * braceBy : 1.0;
		jolt(vx * 20.0 * give, vz * 20.0 * give, height);
		shoveX += vx * 20.0 * give;
		shoveY += vy * 20.0 * give;
		shoveZ += vz * 20.0 * give;
		jolted = 0;
	}

	/** The blow itself: the trunk goes before the hips do, the head last and furthest, and it wakes. */
	private void jolt(double x, double z, double height) {
		wake();
		double s = Math.sqrt(x * x + z * z);
		if (s < 1.0E-6) {
			return;
		}
		double most = Math.min(s, 9.0) * 0.55 * (clamp(height, 0, 1) * 1.9 - 0.25) * size;
		upper.tip(x / s * most, z / s * most);
		// (left behind by the shoulders, so it snaps the other way)
		double whip = Math.min(s, 8.0) * 0.5 / size;
		upper.snap(-z / s * whip, x / s * whip);
		unsteady = 0.0;
		fussed = 0;
		hipsLeft = 1.0;
		for (int i = 0; i < 4; i++) {
			luck[i] = roll();
		}
	}

	/**
	 * Keeps it reeling for {@code ticks}: it lurches about, chiefly along the level way given, each lurch weaker than the
	 * last, and steps to catch every one while staying within a quarter of a block of its place. Calling it again renews it.
	 *
	 * @param strength 0 to 1; 0.5 for an ordinary stagger, 1 for a broken posture
	 */
	public void stagger(double dx, double dz, double strength, int ticks) {
		double s = Math.sqrt(dx * dx + dz * dz);
		if (s < 1.0E-6) {
			dx = yawSin();
			dz = -yawCos();
			s = 1.0;
		}
		reelX = dx / s;
		reelZ = dz / s;
		reelHard = clamp(strength, 0, 1);
		reel = reelOf = Math.max(0, ticks);
		meant = ticks > 0 ? ticks + 24 : 0;
		nextLurch = 4;
		swayX = swayZ = swayTwist = 0.0;
		for (int i = 0; i < 4; i++) {
			luck[i] = roll();
		}
		wake();
	}

	/**
	 * It sees a blow coming that will push it the way given: for {@code ticks} it sets one foot before the other
	 * along that way, the arm that carries the shield up in front, sinks and leans into it. A shove that lands meanwhile
	 * moves it less. May be told again every tick.
	 */
	public void brace(double dx, double dz, double amount, int ticks) {
		double s = Math.sqrt(dx * dx + dz * dz);
		if (s < 1.0E-6 || ticks <= 0) {
			braced = 0;
			return;
		}
		braceX = dx / s;
		braceZ = dz / s;
		braceBy = clamp(amount, 0, 1);
		if (braced <= 0) {
			braceSteps = 0;
		}
		braced = ticks;
		wake();
	}

	/** One tick on its own weight. */
	public State tickFree(Ground ground) {
		if (!free) {
			free = true;
			level = ry;
		}
		if (resting) {
			was.set(now);
			return state;
		}
		feet.fetch(ground, cx, hipY - leg, cz);
		tick(ground);
		return state;
	}

	/** How far it turns in a tick (degrees): the game can turn one it shoves right round in a single one, with its feet still on their spots. */
	private static final double PIVOTS = 30.0;

	/** One tick of following the game: where it is drawn at the end of this tick, and its body yaw in degrees. */
	public State tickFollowed(Ground ground, double x, double y, double z, float yaw) {
		free = false;
		double dx = x - rx, dy = y - ry, dz = z - rz, dyaw = Figure.wrap(yaw - this.yaw);
		if (dx * dx + dy * dy + dz * dz > 9.0 * size * size) {
			place(x, y, z, yaw);
			return state;
		}
		if (!resting && Math.abs(dyaw) > PIVOTS) {
			// (still coming round to the way the game has it: its walk can't have it back yet)
			dyaw = Math.copySign(PIVOTS, dyaw);
			evenly = 0;
		}
		double nvx = dx / TICK, nvz = dz / TICK;
		double was = Math.sqrt(rvx * rvx + rvz * rvz), is = Math.sqrt(nvx * nvx + nvz * nvz);
		double ax = nvx - rvx, az = nvz - rvz, change = Math.sqrt(ax * ax + az * az);
		// (a small body sets off walking as fast as a big one, so that much is a walk at any size)
		if (jolted > 4 && change > 2.2 * Math.max(1.0, size) && is > was) {
			// driven off all at once: a shove nobody told it of
			jolt(ax, az, 0.6);
			jolted = 0;
		}
		evenly = change < 0.25 * size && is > 0.35 * size ? evenly + 1 : 0;
		// how long it will go on at this rate: a body sliding to a stop is met where it will stop, not where it is
		double keep = was > 0.3 && is > 1.0E-3 ? is / was : 0.6;
		tau = keep >= 0.97 ? 0.6 : Math.min(0.6, TICK / -StrictMath.log(Math.max(0.05, keep)));
		if (jolted < 14) {
			tau = Math.min(tau, 0.16);
		}
		if (resting && is > WALKS * size && is < 9.0 * size && Math.max(hurt[0], hurt[1]) > LAME) {
			wake();
			limps();
		}
		if (resting) {
			rx = x;
			ry = y;
			rz = z;
			this.yaw += dyaw;
			rvx = nvx;
			rvz = nvz;
			this.was.set(now);
			restful();
			now.set(rest);
			return state;
		}
		double ox0 = rx, oy0 = ry, oz0 = rz, yaw0 = this.yaw;
		// the hips are heavy: they come after the push by a little
		double lag = clamp(change, 0, 6.0 * size) * 0.16 / Math.max(1.0E-9, change);
		ovx -= ax * lag;
		ovz -= az * lag;
		rvx = nvx;
		rvz = nvz;
		feet.fetch(ground, x, y, z);
		goX = ox0;
		goY = oy0;
		goZ = oz0;
		goYaw = yaw0;
		toX = x;
		toY = y;
		toZ = z;
		toYaw = yaw0 + dyaw;
		tick(ground);
		rx = x;
		ry = y;
		rz = z;
		this.yaw = toYaw;
		return state;
	}

	/** For how many ticks the game has moved it at one even pace: that's a walk, not the end of a shove. */
	private int evenly;
	/** A shove waiting for the next tick, blocks a second. */
	private double shoveX, shoveY, shoveZ;
	private double goX, goY, goZ, goYaw, toX, toY, toZ, toYaw;

	/** The state the last tick left it in. */
	public State state() {
		return state;
	}

	/** At rest in the vanilla standing pose (or, with a hurt leg, its favouring one). Ticks cost nothing and the game's own pose may be drawn. */
	public boolean resting() {
		return resting;
	}

	/** How hard it's fighting for balance, 0 to 1: for a grunt, a face, or how much of another pose to let through. */
	public float effort() {
		return (float) effort;
	}

	/**
	 * How much of this pose to draw over the game's own ({@code pose.mix(game, pose, share)}), 0 to 1. It rises over the
	 * first two ticks after waking, to take over from whatever the game was drawing, and stays 1 until this is at rest
	 * again (and at rest too if a leg is hurt: the game has no such pose); but a followed body that has its balance back and is simply walking gives way to the game's walk over
	 * {@value #FADE} ticks, and then rests.
	 */
	public float share(float partial) {
		if (resting) {
			return Math.max(hurt[0], hurt[1]) > LAME ? 1.0F : 0.0F;
		}
		double in = Math.min(1.0, (age - 1 + partial) / 2.0), out = fade > 0 ? 1.0 - (fade - 1 + partial) / FADE : 1.0;
		return (float) clamp(Math.min(in, out), 0, 1);
	}

	/** The pose between the last two ticks. {@code partial} 0 is the one before, 1 the latest. */
	public void sample(float partial, BalancePose out) {
		if (resting && hurt[0] == 0.0 && hurt[1] == 0.0 && (partial >= 1.0F || was.hipY == now.hipY && still(was))) {
			out.rest();
			out.rootX = was.x + (now.x - was.x) * partial;
			out.rootY = was.y + (now.y - was.y) * partial;
			out.rootZ = was.z + (now.z - was.z) * partial;
			out.yaw = (float) (was.yaw + Figure.wrap(now.yaw - was.yaw) * partial);
			return;
		}
		drawn.between(was, now, partial);
		drawn.solve(px);
		drawn.pose(out);
	}

	/** Whether the right (0) or left (1) foot has borne weight, unmoving, through the whole of the last tick. */
	public boolean planted(int foot) {
		return was.planted[foot] && now.planted[foot];
	}

	/** Where the middle of the right (0) or left (1) foot's sole is in the world by the latest tick (its x and z into {@code into}), and whether it's down. */
	public boolean foot(int foot, double[] into) {
		into[0] = now.footX[foot];
		into[1] = now.footZ[foot];
		return now.planted[foot];
	}

	/** Whether a figure is the plain standing one. */
	private static boolean still(Figure f) {
		return f.turns[3] == 1.0 && f.turns[7] == 1.0 && f.turns[11] == 1.0 && f.turns[15] == 1.0 && f.elbow[0] == 0.0 && f.elbow[1] == 0.0;
	}

	/**
	 * A ragdoll of {@code rig} in the pose of the latest tick, moving as it moves now (its limbs a little more with the
	 * trunk): the fall carries on with no jump. Allocates; meant for the moment it falls.
	 */
	public RagdollBody handover(RagdollRig rig) {
		RagdollBody body = new RagdollBody(rig);
		if (rig.shape != RagdollRig.Shape.HUMANOID) {
			return RagdollBody.standing(rig, now.x, now.y, now.z, (float) now.yaw);
		}
		points(was, rig, body.px, body.py, body.pz);
		points(now, rig, body.x, body.y, body.z);
		// its solid parts start from one speed each: a foot still on its spot under a body already gone would be yanked after it
		for (int i = 0; i < 2; i++) {
			along(body, RagdollRig.R_HIP + i, RagdollRig.CHEST, 0.3);
			along(body, RagdollRig.R_SHOULDER + i, RagdollRig.CHEST, 0.8);
			along(body, RagdollRig.R_HAND + i, RagdollRig.R_SHOULDER + i, 0.6);
			along(body, RagdollRig.R_FOOT + i, RagdollRig.R_HIP + i, 0.25);
		}
		return body;
	}

	/** Leaves point {@code p} only the share {@code keep} of its speed past point {@code root}'s. */
	private static void along(RagdollBody body, int p, int root, double keep) {
		double x = body.x[root] - body.px[root], y = body.y[root] - body.py[root], z = body.z[root] - body.pz[root];
		body.px[p] = body.x[p] - x - (body.x[p] - body.px[p] - x) * keep;
		body.py[p] = body.y[p] - y - (body.y[p] - body.py[p] - y) * keep;
		body.pz[p] = body.z[p] - z - (body.z[p] - body.pz[p] - z) * keep;
	}

	/** Where a rig's points are on a figure: the rig's own lengths, every part turned as the figure's is. */
	private void points(Figure f, RagdollRig rig, double[] x, double[] y, double[] z) {
		f.solve(px);
		double hips = (rig.restY[RagdollRig.R_HIP] + rig.restY[RagdollRig.L_HIP]) * 0.5;
		double raise = 0.0;
		for (int i = 0; i < rig.count; i++) {
			raise = Math.max(raise, rig.radius[i] - rig.restY[i]);
		}
		for (int i = 0; i < rig.count; i++) {
			if (i == RagdollRig.HEAD || i >= RagdollRig.R_HAND && i <= RagdollRig.L_FOOT) {
				continue;
			}
			v[0] = rig.restX[i];
			v[1] = rig.restY[i] - hips;
			v[2] = rig.restZ[i];
			Quat.rotate(f.trunk, 0, v, 0);
			x[i] = v[0] + f.hx * px;
			y[i] = v[1] + f.hy * px;
			z[i] = v[2] + f.hz * px;
		}
		v[0] = rig.restX[RagdollRig.HEAD] - rig.restX[RagdollRig.NECK];
		v[1] = rig.restY[RagdollRig.HEAD] - rig.restY[RagdollRig.NECK];
		v[2] = rig.restZ[RagdollRig.HEAD] - rig.restZ[RagdollRig.NECK];
		Quat.rotate(f.head, 0, v, 0);
		x[RagdollRig.HEAD] = x[RagdollRig.NECK] + v[0];
		y[RagdollRig.HEAD] = y[RagdollRig.NECK] + v[1];
		z[RagdollRig.HEAD] = z[RagdollRig.NECK] + v[2];
		for (int i = 0; i < 2; i++) {
			tip(rig, RagdollRig.R_SHOULDER + i, RagdollRig.R_HAND + i, f.shoulder, f.hand, i * 3, Figure.ELBOW + Figure.HAND, x, y, z);
			tip(rig, RagdollRig.R_HIP + i, RagdollRig.R_FOOT + i, f.root, f.sole, i * 3, Figure.LEG, x, y, z);
		}
		for (int i = 0; i < rig.count; i++) {
			double bx = x[i], bz = z[i];
			x[i] = f.x + bx * f.cos - bz * f.sin;
			y[i] += f.y + raise;
			z[i] = f.z + bx * f.sin + bz * f.cos;
		}
	}

	private void tip(RagdollRig rig, int from, int to, double[] a, double[] b, int o, double full, double[] x, double[] y, double[] z) {
		double dx = rig.restX[to] - rig.restX[from], dy = rig.restY[to] - rig.restY[from], dz = rig.restZ[to] - rig.restZ[from];
		double k = Math.sqrt(dx * dx + dy * dy + dz * dz) / full;
		// (the model's hand is a pixel outside the joint it hangs from)
		x[to] = x[from] + (b[o] - a[o]) * k;
		y[to] = y[from] + (b[o + 1] - a[o + 1]) * k;
		z[to] = z[from] + (b[o + 2] - a[o + 2]) * k;
	}

	// ---- The tick ----

	private static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}

	/** The next number from 0 to 1. */
	private double roll() {
		dice += 0x9E3779B97F4A7C15L;
		long z = dice;
		z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
		z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
		return ((z ^ z >>> 31) >>> 11) * 0x1.0p-53;
	}

	private void wake() {
		if (resting) {
			resting = false;
			// (what it was drawn in off a hurt leg was this pose already: there's nothing to come in from)
			age = favours || met ? 3 : 0;
			// planted where the standing pose has them
			for (int i = 0; i < 2; i++) {
				fx[i] = rest.footX[i];
				fy[i] = ry;
				fz[i] = rest.footZ[i];
				fyaw[i] = rest.footYaw[i];
				swings[i] = homing[i] = false;
			}
			cx = rx;
			cz = rz;
			hipX = rest.hipX;
			hipY = rest.hipY;
			hipZ = rest.hipZ;
			shiftX = hipX - cx;
			shiftZ = hipZ - cz;
			level = ry;
			vx = vz = hipVy = hipVx = hipVz = ox = oz = ovx = ovz = 0.0;
			crouch = ry + leg - hipY;
			effort = 0.0;
			face();
			skims[0] = skims[1] = false;
			stance();
			rest.solve(px);
			if (met) {
				met();
			}
			keepLegs(met ? now : rest);
			// (they hung still until now, or were walking)
			java.util.Arrays.fill(went, met ? Math.toRadians(9.0) : 0.0);
			met = false;
			fresh();
			upper.stand(rest.turns, rest.elbow, turn);
		}
		calm = limping = false;
		ease = 0;
		still = walking = fade = fussed = lingers = 0;
	}

	/** No foot or knee has gone anywhere yet. */
	private void fresh() {
		for (int i = 0; i < 2; i++) {
			low[i] = true;
			held[i] = kneeGoes[i] = 0.0;
		}
		clears = 0.0;
	}

	/** Its legs were drawn by somebody else until now, turned so at the hip (radians, as the model's own turn: under 0 is forward). */
	private boolean met;
	private final double[] metAt = new double[2];

	/**
	 * How the legs of a body at rest were drawn until now, straight and turned {@code right} and {@code left} at the hip
	 * (radians, as a model's own xRot). Its next shove or step starts from there, and {@link #share} is whole from the
	 * first tick: there's nothing to blend, where two poses that each stand on the ground would mix to one that doesn't.
	 */
	public void met(double right, double left) {
		if (resting) {
			met = true;
			metAt[0] = clamp(right, -1.0, 1.0);
			metAt[1] = clamp(left, -1.0, 1.0);
		}
	}

	private void met() {
		now.set(rest);
		for (int i = 0; i < 2; i++) {
			if (Math.abs(metAt[i]) < 0.03) {
				continue;
			}
			double f = -Quat.sin(metAt[i]) * leg;
			step(i);
			homing[i] = skims[i] = true;
			fx[i] = rest.footX[i] - f * yawSin();
			fz[i] = rest.footZ[i] + f * yawCos();
			fy[i] = by[i] = sy[i] = Math.max(ry, hipY - leg * Quat.cos(metAt[i]));
			tx[i] = rest.footX[i];
			ty[i] = ry;
			tz[i] = rest.footZ[i];
			tyaw[i] = yaw;
			arc[i] = 0.02 * size;
			lasts[i] = 0.2;
			now.footX[i] = fx[i];
			now.footY[i] = fy[i];
			now.footZ[i] = fz[i];
			now.planted[i] = false;
		}
		stance();
		now.solve(px);
		was.set(now);
	}

	/** Takes both legs as they stand for where their next swing starts from. */
	private void stance() {
		for (int i = 0; i < 2; i++) {
			legOf(i);
			System.arraycopy(v, 0, legAt, i * 3, 3);
			half[i] = w[1];
		}
	}

	/** Leg {@code i} as it is now: the way from hip to sole, the way the body faces, into v; its length and half its bend into w. */
	private void legOf(int i) {
		double c = yawCos(), s = yawSin(), out = (i == 0 ? -1.0 : 1.0) * Figure.HIP * px;
		double x = fx[i] - hipX - out * c, y = fy[i] - hipY, z = fz[i] - hipZ - out * s, l = 1.0, high = 0.0, bent = 0.0;
		for (int k = 0; k < 4; k++) {
			// (drawn, a tipped shin stands on its sole's edge, so the leg is that much shorter: see Figure#leg)
			double up = y + high * px;
			l = Math.max(1.0E-6, Math.sqrt(x * x + up * up + z * z));
			bent = StrictMath.acos(Math.min(1.0, l / leg));
			v[0] = (x * c + z * s) / l;
			v[1] = up / l;
			v[2] = (-x * s + z * c) / l;
			high = tipped(bent);
		}
		w[0] = l;
		w[1] = bent;
	}

	/** Knees give as the weight comes onto them, not all at once: the hips come down no faster than a straight leg can fold. */
	private void gives() {
		double least = -1.0E9;
		for (int i = 0; i < 2; i++) {
			double floor = swings[i] ? feet.under(fx[i], fz[i], hipY - 0.5 * leg) : fy[i];
			if (floor != Footholds.NONE) {
				least = Math.max(least, floor - legAt[i * 3 + 1] * leg * Quat.cos(half[i] + FOLDS * 1.3));
			}
		}
		if (hipY < least && least < hipY + 0.3 * leg) {
			hipY = least;
			hipVy = Math.max(hipVy, (lands > 0 ? -12.0 : -1.5) * size);
		}
	}

	/** How far (pixels) a leg the way v points, its knee half bent by {@code bent}, lifts the middle of its sole. */
	private double tipped(double bent) {
		return Figure.raise(Math.abs(Quat.sin(StrictMath.atan2(v[2], -v[1]) - bent)) + Math.abs(v[0]));
	}

	/**
	 * Keeps leg {@code i} from whipping round faster than a leg can: one in the air is held back, and a planted one the hips
	 * are rushing past is swept off its spot. So a body driven off fast skips along until its feet can keep up.
	 */
	private void swept(int i) {
		legOf(i);
		int o = i * 3;
		double dot = clamp(v[0] * legAt[o] + v[1] * legAt[o + 1] + v[2] * legAt[o + 2], -1, 1), angle = StrictMath.acos(dot);
		double folds = limping ? FOLDS * 1.4 : FOLDS, most = limping ? SWINGS * 1.4 : SWINGS, bent = clamp(w[1], half[i] - folds, half[i] + folds);
		boolean far = angle > most;
		if (!swings[i] && (limping || landed[i] == clock && late[i] > 6) || !swings[i] && !far || swings[i] && !far && bent == w[1]) {
			System.arraycopy(v, 0, legAt, o, 3);
			half[i] = w[1];
			return;
		}
		if (far) {
			double n = Math.max(1.0E-9, Quat.sin(angle)), k0 = Quat.sin(angle - most) / n, k1 = Quat.sin(most) / n, l = 0.0;
			for (int k = 0; k < 3; k++) {
				v[k] = v[k] * k1 + legAt[o + k] * k0;
				l += v[k] * v[k];
			}
			l = Math.sqrt(l);
			v[0] /= l;
			v[1] /= l;
			v[2] /= l;
		}
		double length = bent == w[1] ? w[0] : leg * Quat.cos(bent), x = v[0] * length, y = v[1] * length, z = v[2] * length, high = tipped(bent) * px;
		if (!swings[i]) {
			if (landed[i] == clock) {
				// (not there yet after all)
				late[i]++;
				swings[i] = true;
			} else {
				step(i);
			}
			skims[i] = true;
		}
		double c = yawCos(), s = yawSin(), out = (i == 0 ? -1.0 : 1.0) * Figure.HIP * px;
		fx[i] = hipX + out * c + x * c - z * s;
		fy[i] = hipY + y - high;
		fz[i] = hipZ + out * s + x * s + z * c;
		double floor = feet.under(fx[i], fz[i], hipY - 0.5 * leg);
		if (floor != Footholds.NONE && fy[i] < floor) {
			fy[i] = floor;
		}
		legOf(i);
		System.arraycopy(v, 0, legAt, o, 3);
		half[i] = w[1];
	}

	/** The sine and cosine of the way it faces, kept for as long as it faces that way: they're asked for dozens of times a tick. */
	private double yawOf = Double.NaN, yawSine, yawCosine;

	private double yawSin() {
		if (yawOf != yaw) {
			turns();
		}
		return yawSine;
	}

	private double yawCos() {
		if (yawOf != yaw) {
			turns();
		}
		return yawCosine;
	}

	private void turns() {
		yawOf = yaw;
		yawSine = Quat.sin(Math.toRadians(yaw));
		yawCosine = Quat.cos(Math.toRadians(yaw));
	}

	private void face() {
		Quat.turn(0.0, -Math.toRadians(yaw), 0.0, turn, 0);
	}

	/** A foot's own place under a body standing at ({@code x}, {@code z}). */
	private double homeOf(int i, double x, double z, boolean wantX) {
		double s = (i == 0 ? -1.0 : 1.0) * Figure.HIP * px, r = Math.toRadians(yaw);
		// a hurt leg rests a little out in front with its knee bent
		double f = hurt[i] > LAME ? 0.9 * hurt[i] * px : 0.0;
		return wantX ? x + s * Quat.cos(r) - f * Quat.sin(r) : z + s * Quat.sin(r) + f * Quat.cos(r);
	}

	/** Standing at rest where it is: the vanilla pose, or one off a hurt leg. */
	private void restful() {
		rest.x = rx;
		rest.y = ry;
		rest.z = rz;
		rest.yaw = yaw;
		double off = hurt[1] - hurt[0], worst = Math.max(hurt[0], hurt[1]), lean = off * 1.2 * px, r = Math.toRadians(yaw);
		// (body +x is its left: off a hurt left leg it goes right)
		rest.hipX = rx - lean * Quat.cos(r);
		rest.hipZ = rz - lean * Quat.sin(r);
		rest.hipY = ry + leg;
		for (int i = 0; i < 16; i++) {
			rest.turns[i] = i % 4 == 3 ? 1.0 : 0.0;
		}
		for (int i = 0; i < 2; i++) {
			rest.elbow[i] = 0.0;
			rest.footX[i] = homeOf(i, rx, rz, true);
			rest.footZ[i] = homeOf(i, rx, rz, false);
			rest.footY[i] = ry;
			rest.footYaw[i] = yaw;
			rest.planted[i] = true;
		}
		rest.apart = 0.0;
		favours = worst > LAME;
		if (worst <= LAME) {
			return;
		}
		// the hips out over the good leg, the hurt side's hip let down and its knee loose; the shoulders come back over the feet
		// and the head stays level, that side's hand by its thigh
		rest.hipY -= 0.2 * worst * px;
		Quat.turn(0.05 * worst, 0.0, -0.10 * off, rest.turns, 0);
		Quat.turn(0.06 * worst, 0.0, 0.09 * off, rest.turns, 4);
		for (int i = 0; i < 2; i++) {
			double bad = clamp(hurt[i] - 0.5 * hurt[1 - i], 0, 1), good = clamp(hurt[1 - i] - hurt[i], 0, 1), side = i == 0 ? -1.0 : 1.0;
			Quat.turn(0, 0, side * (0.10 * good + 0.05 * bad), a, 0);
			Quat.turn(-0.30 * bad - 0.03 * good, 0, 0, b, 0);
			Quat.mul(a, 0, b, 0, rest.turns, 8 + i * 4);
			rest.elbow[i] = -(0.42 * bad + 0.14 * good);
		}
		rest.hips(px);
		for (int pass = 0; pass < 4; pass++) {
			double low = 0.0;
			for (int i = 0; i < 2; i++) {
				double bad = clamp(hurt[i] - 0.5 * hurt[1 - i], 0, 1);
				rest.stand(i, ry, bad > 0.0 ? 0.9 * bad : 0.1, px);
				low = Math.max(low, rest.leg(i, px));
			}
			if (low < 1.0E-3) {
				break;
			}
			rest.hipY -= low * px;
			rest.hips(px);
		}
	}

	private void tick(Ground ground) {
		was.set(now);
		age++;
		jolted++;
		if (braced > 0) {
			braced--;
		}
		if (meant > 0) {
			meant--;
		}
		if (leaning > 0) {
			leaning--;
		}
		if (free) {
			vx += shoveX;
			vz += shoveZ;
			boolean clings = meant > 0 && Math.sqrt(vx * vx + vz * vz) < CLINGS * size;
			hipVy += clings ? Math.min(shoveY, 1.2) : shoveY;
			if (shoveY > 2.4 && !clings) {
				// knocked clean off the ground
				lift(0);
				lift(1);
				skims[0] = skims[1] = false;
			}
		}
		shoveX = shoveY = shoveZ = 0.0;
		reeling();
		for (int i = 0; i < 2; i++) {
			if (swings[i] && !homing[i] && !limping && !aloft && through[i] < 0.6 * lasts[i] && state != State.FALLING) {
				aim(i, lasts[i] - through[i]);
			}
		}
		if (!free) {
			flight();
		}
		onOne();
		double yaw0 = yaw;
		for (int s = 1; s <= 3; s++) {
			if (!free) {
				double t = s / 3.0;
				rx = goX + (toX - goX) * t;
				rz = goZ + (toZ - goZ) * t;
				double y = goY + (toY - goY) * t;
				if (!swings[0] || !swings[1]) {
					// (planted: the legs take up the step)
					ry = y;
				} else {
					hipY += y - ry;
					ry = y;
				}
				yaw = goYaw + (toYaw - goYaw) * t;
				face();
			}
			substep();
		}
		yaw = free ? yaw0 : yaw;
		if (state != State.FALLING) {
			settle();
		}
		write();
		decide();
	}

	/**
	 * With both feet off the ground, and the body no longer driven faster than they can be picked up and put down, the one
	 * that's nearest to where it can bear comes straight down where it is, to be stood on while the other steps.
	 */
	private void onOne() {
		if (free || aloft || limping || calm || lands > 0 || !swings[0] || !swings[1] || state == State.FALLING || rushed()) {
			return;
		}
		double going = Math.min(tau, 0.1), x = toX + ox + rvx * going, z = toZ + oz + rvz * going, best = 9.0;
		int go = -1;
		for (int i = 0; i < 2; i++) {
			if (arc[i] <= 0.0 && homing[i]) {
				// (one is on its way down already)
				return;
			}
			double d = Math.sqrt((fx[i] - x) * (fx[i] - x) + (fz[i] - z) * (fz[i] - z)) + 0.5 * (fy[i] - ry), h = feet.stand(fx[i], fz[i], toY + 0.3 * size);
			if (d < best && d < 0.42 * size && h != Footholds.NONE && Math.abs(h - toY) < 0.22 * size) {
				best = d;
				go = i;
				ty[i] = h;
			}
		}
		if (go < 0) {
			return;
		}
		tx[go] = fx[go];
		tz[go] = fz[go];
		tyaw[go] = fyaw[go];
		by[go] = sy[go] = fy[go];
		arc[go] = 0.0;
		through[go] = 0.0;
		lasts[go] = STEP * 2.5;
		homing[go] = true;
		skims[go] = false;
		late[go] = 0;
	}

	/** The next lurch of a reel. */
	private void reeling() {
		if (reel <= 0) {
			swayX *= 0.8;
			swayZ *= 0.8;
			swayTwist *= 0.8;
			return;
		}
		reel--;
		if (--nextLurch > 0 || reel < 4) {
			return;
		}
		nextLurch = 4 + (int) (roll() * 3.0);
		double spent = (double) reel / reelOf, left = Math.sqrt(spent) * (0.45 + 0.55 * spent), hard = reelHard * left * (0.75 + 0.4 * roll());
		// mostly on along the way it was knocked, sometimes swaying back
		double turn = (roll() - 0.5) * 2.6 + (roll() < 0.35 ? Math.PI : 0.0), c = Quat.cos(turn), s = Quat.sin(turn);
		double dx = reelX * c - reelZ * s, dz = reelX * s + reelZ * c;
		if (free) {
			vx += dx * hard * 2.0 * size;
			vz += dz * hard * 2.0 * size;
		} else {
			// (out from its place, or back over it if it has swayed far)
			double k = (ox * dx + oz * dz) > 0.08 * size ? -1.0 : 1.0;
			dx *= k;
			dz *= k;
			ovx += dx * hard * 2.9 * size;
			ovz += dz * hard * 2.9 * size;
		}
		swayX = dx * hard * 0.27;
		swayZ = dz * hard * 0.27;
		swayTwist = (roll() - 0.5) * 0.5 * hard;
		unsteady = Math.min(unsteady, REACT);
		fussed = 0;
		for (int i = 0; i < 4; i++) {
			luck[i] = roll();
		}
	}

	/** How fast the weight is being sped up, over the feet marked planted ({@code f0}, {@code f1}), into acc. */
	private void pull(double x, double z, double svx, double svz, boolean f0, boolean f1) {
		if (!f0 && !f1) {
			double drag = skims[0] || skims[1] ? LEGS : 0.0;
			acc[0] = -drag * svx;
			acc[1] = -drag * svz;
			return;
		}
		// where the weight is going, and the spot under the feet to bear down on to bring it back over their middle
		double gx = x + svx / kappa, gz = z + svz / kappa;
		double mx, mz;
		if (f0 && f1) {
			double h0 = 1.0 - 0.45 * hurt[0], h1 = 1.0 - 0.45 * hurt[1], t = h1 / (h0 + h1);
			mx = fx[0] + (fx[1] - fx[0]) * t;
			mz = fz[0] + (fz[1] - fz[0]) * t;
		} else {
			mx = f0 ? fx[0] : fx[1];
			mz = f0 ? fz[0] : fz[1];
		}
		double px = gx + (gx - mx) * 1.2, pz = gz + (gz - mz) * 1.2;
		nearest(px, pz, f0, f1);
		double dx = px - near[0], dz = pz - near[1], d = Math.sqrt(dx * dx + dz * dz), r = sole(f0, f1);
		if (d > r) {
			px = near[0] + dx / d * r;
			pz = near[1] + dz / d * r;
		}
		acc[0] = omega2 * (x - px) - LEGS * svx;
		acc[1] = omega2 * (z - pz) - LEGS * svz;
	}

	private double sole(boolean f0, boolean f1) {
		double r = SOLE;
		if (f0 != f1) {
			r *= 1.0 - 0.5 * hurt[f0 ? 0 : 1];
		}
		if (braced > 0) {
			r += 0.05 * braceBy;
		}
		return (r + HIPS * hipsLeft) * size;
	}

	/** The nearest point of the line between the planted feet, into near. */
	private void nearest(double x, double z, boolean f0, boolean f1) {
		if (f0 && f1) {
			double dx = fx[1] - fx[0], dz = fz[1] - fz[0], l = dx * dx + dz * dz;
			double t = l < 1.0E-9 ? 0.0 : clamp(((x - fx[0]) * dx + (z - fz[0]) * dz) / l, 0, 1);
			near[0] = fx[0] + dx * t;
			near[1] = fz[0] + dz * t;
		} else {
			near[0] = f0 ? fx[0] : fx[1];
			near[1] = f0 ? fz[0] : fz[1];
		}
	}

	private void substep() {
		boolean p0 = !swings[0], p1 = !swings[1], any = p0 || p1;
		double ohx = hipVx, ohy = hipVy, ohz = hipVz;
		if (free) {
			if (calm) {
				// walked back under itself, its weight goes where it means to stand
				double k = 60.0;
				vx += (k * (homeX - cx) - 2.0 * Math.sqrt(k) * vx) * STEP;
				vz += (k * (homeZ - cz) - 2.0 * Math.sqrt(k) * vz) * STEP;
			} else {
				pull(cx, cz, vx, vz, p0, p1);
				vx += acc[0] * STEP;
				vz += acc[1] * STEP;
			}
			if (hold[0] || hold[1]) {
				double into = vx * wallX + vz * wallZ;
				if (into > 0.0) {
					double k = 1.0 - 1.0 / (1.0 + 10.0 * STEP);
					vx -= wallX * into * k;
					vz -= wallZ * into * k;
				}
			}
			cx += vx * STEP;
			cz += vz * STEP;
			bump();
		} else {
			double w0 = 2.0 * Math.PI * 1.15;
			ovx += (-w0 * w0 * ox - 2.0 * 0.4 * w0 * ovx) * STEP;
			ovz += (-w0 * w0 * oz - 2.0 * 0.4 * w0 * ovz) * STEP;
			ox += ovx * STEP;
			oz += ovz * STEP;
			double o = Math.sqrt(ox * ox + oz * oz), most = 0.24 * size;
			if (o > most) {
				ox *= most / o;
				oz *= most / o;
				ovx *= 0.5;
				ovz *= 0.5;
			}
			cx = rx + ox;
			cz = rz + oz;
			vx = rvx + ovx;
			vz = rvz + ovz;
		}
		// counter-leaning carries the hips the other way
		v[0] = 0.0;
		v[1] = 1.0;
		v[2] = 0.0;
		Quat.rotate(upper.is, 0, v, 0);
		Quat.rotate(turn, 0, v, 0);
		double shift = 0.16 * size * (1.0 - easing());
		double hX = cx - v[0] * shift, hZ = cz - v[2] * shift, follow = 1.0 - 1.0 / (1.0 + 26.0 * STEP);
		double oldX = hipX, oldZ = hipZ;
		if (limping) {
			double to = ((swings[1] ? 0.0 : 1.0) - (swings[0] ? 0.0 : 1.0)) * 0.7 * px, r = Math.toRadians(yaw);
			hX = cx + Quat.cos(r) * to;
			hZ = cz + Quat.sin(r) * to;
			follow = 1.0 - 1.0 / (1.0 + 14.0 * STEP);
		}
		// (the hips go with the weight at once, and only the counter-lean's share of it is eased in)
		shiftX += (hX - cx - shiftX) * follow;
		shiftZ += (hZ - cz - shiftZ) * follow;
		hipX = cx + shiftX;
		hipZ = cz + shiftZ;
		hipVx = (hipX - oldX) / STEP;
		hipVz = (hipZ - oldZ) / STEP;
		judge(p0, p1);
		if (aloft) {
			hang(oldX, oldZ);
		} else if (limping) {
			limp();
		} else if (state != State.FALLING && !calm) {
			choose();
		}
		for (int i = 0; i < 2; i++) {
			if (swings[i] && !aloft) {
				swing(i);
			}
		}
		height();
		if (state != State.FALLING) {
			gives();
			swept(0);
			swept(1);
			for (int i = 0; i < 2; i++) {
				if (swings[i]) {
					beside(i, 3.9);
				}
			}
		}
		clock++;
		for (int i = 0; i < 2; i++) {
			double d = Math.sqrt((fx[i] - hipX) * (fx[i] - hipX) + (fy[i] - hipY) * (fy[i] - hipY) + (fz[i] - hipZ) * (fz[i] - hipZ));
			fold[i] = Math.min(1.0, d / leg);
		}
		// what the hips do is felt above: a share of it, as the spine gives
		double k = 0.38;
		double most = 2.6;
		upper.jolt(clamp(hipVx - ohx, -most, most) * (jolted < 2 ? 0.1 : k), clamp(hipVy - ohy, -1.2, 1.2) * k, clamp(hipVz - ohz, -most, most) * (jolted < 2 ? 0.1 : k));
		posture();
		upper.step(hipX, hipY, hipZ, turn);
		if (upper.failed()) {
			upper.reset(turn);
		}
	}

	private double shiftX, shiftZ;
	private boolean nearWall;

	/** A wall stops the middle of it half its width off, as the game's own box does. */
	private void bump() {
		shins();
		double low = level + 0.55 * size, high = level + 1.0 * size, half = build.width() * 0.5;
		for (int i = 0; i < 4; i++) {
			double wx = i == 0 ? 1 : i == 1 ? -1 : 0, wz = i == 2 ? 1 : i == 3 ? -1 : 0;
			if (vx * wx + vz * wz <= 0.0) {
				continue;
			}
			double d = half + 0.1;
			for (int s = -1; s <= 1; s++) {
				d = Math.min(d, feet.wall(cx + wz * s * half * 0.9, cz + wx * s * half * 0.9, wx, wz, low, high, half + 0.1));
			}
			if (d < half) {
				double into = vx * wx + vz * wz;
				cx -= wx * (half - d);
				cz -= wz * (half - d);
				vx -= wx * into * 1.1;
				vz -= wz * into * 1.1;
				if (into > 0.4) {
					leaning = 16;
				}
			}
		}
	}

	/** An edge too high to step onto stops it at the shins. */
	private void shins() {
		double near = SHINS * size;
		for (int i = 0; i < 4; i++) {
			double wx = i == 0 ? 1 : i == 1 ? -1 : 0, wz = i == 2 ? 1 : i == 3 ? -1 : 0, d = near;
			for (int s = -1; s <= 1; s++) {
				d = Math.min(d, feet.wall(cx + wz * s * 0.16 * size, cz + wx * s * 0.16 * size, wx, wz, level + 0.1 * size, level + STEP_UP * size, near));
			}
			double into = vx * wx + vz * wz;
			if (d < near) {
				double back = Math.min(near - d, 0.04 * size);
				cx -= wx * back;
				cz -= wz * back;
				if (into > 0.0) {
					vx -= wx * into;
					vz -= wz * into;
				}
			}
		}
	}

	/** Works out how far off its feet the weight is going. */
	private void judge(boolean p0, boolean p1) {
		airborne = !p0 && !p1 && !skims[0] && !skims[1];
		if (limping) {
			off = ex = ez = unsteady = lost = 0.0;
			effort *= 1.0 - STEP / 0.2;
			sx *= 0.8;
			sz *= 0.8;
			return;
		}
		double gx, gz;
		if (free) {
			gx = cx + vx / kappa;
			gz = cz + vz / kappa;
		} else {
			double stop = Math.min(tau, 0.12);
			gx = cx + rvx * stop + ovx * 0.07;
			gz = cz + rvz * stop + ovz * 0.07;
		}
		if (!p0 && !p1) {
			// (over where the feet are going)
			nearest(gx, gz, true, true);
		} else {
			nearest(gx, gz, p0, p1);
		}
		double dx = gx - near[0], dz = gz - near[1], d = Math.sqrt(dx * dx + dz * dz), r = (p0 && p1 ? 0.85 : 1.0) * (sole(p0, p1) - HIPS * hipsLeft * size);
		off = Math.max(0.0, d - r);
		ex = gx - near[0];
		ez = gz - near[1];
		if (d > 1.0E-6) {
			nx = dx / d;
			nz = dz / d;
		}
		hipsLeft = off > 0.02 * size ? Math.max(0.0, hipsLeft - STEP / 0.45) : Math.min(1.0, hipsLeft + STEP / 0.8);
		unsteady = off > bearable() ? unsteady + STEP : 0.0;
		double u = clamp(off / (0.32 * size) + Math.sqrt(vx * vx + vz * vz) * (calm || walking > 3 ? 0.0 : 0.06) / size + (reel > 0 ? 0.35 * reelHard : 0.0), 0, 1);
		if ((walking > 3 || evenly > 4) && reel <= 0) {
			u *= 0.2;
		}
		if (aloft) {
			u = Math.max(u, 0.55);
		}
		effort += (u - effort) * (u > effort ? 1.0 - 1.0 / (1.0 + STEP / 0.03) : 1.0 - 1.0 / (1.0 + STEP / 0.28));
		double k = 1.0 - 1.0 / (1.0 + STEP / 0.07);
		sx += (ex - sx) * k;
		sz += (ez - sz) * k;
		if (mayFall && state != State.FALLING && !aloft) {
			double past = airborne ? off - 0.1 * size : off;
			boolean clings = meant > 0 && Math.sqrt(vx * vx + vz * vz) < CLINGS * size;
			// (one the game walks at an even pace is on its feet, whatever its steps are doing)
			lost = past > LOST * (clings ? 2.0 : 1.0) * size && (free || evenly <= 4) ? lost + STEP : Math.max(0.0, lost - STEP * 0.5);
			v[0] = 0.0;
			v[1] = 1.0;
			v[2] = 0.0;
			Quat.rotate(upper.is, 0, v, 0);
			boolean dropped = airborne && free && hipY < level + leg - 0.6 * size && feet.under(hipX, hipZ, hipY) < level - 1.2 * size;
			boolean folded = airborne && free && hipY < Math.min(level, feet.under(hipX, hipZ, hipY)) + 0.45 * leg;
			boolean thrown = airborne && free && !clings && Math.sqrt(vx * vx + vz * vz) / kappa > THROWN * size;
			if (dropped || thrown || lost > LOST_FOR || v[1] < 0.5 || folded) {
				fall();
			}
		}
	}

	private void fall() {
		state = State.FALLING;
		aloft = false;
		limping = false;
		reel = braced = 0;
		hold[0] = hold[1] = false;
	}

	// ---- Off the ground, where the game has thrown it ----

	/** Further up than this (blocks, for a player's size) there's nothing under it to stand on. */
	private static final double OFF = 0.12;
	private boolean aloft;
	/** Ticks since it left the ground, how fast it last came down, blocks a second, and how far to the ground it is now. */
	private int airs;
	/** For how many ticks it has neither risen nor fallen. */
	private int upheld;
	/** How far before it (blocks) a body coming down puts its feet, at the most: it goes on over them as they stop it. */
	private static final double AHEAD = 0.30;
	/** Ticks it's still coming down on its knees after a landing, as fast as they'll fold. */
	private int lands;
	private double falling, hit, above, flown, soak;

	/** The highest thing under the box the game moves, no higher than its feet. */
	private double floorOf(double x, double y, double z) {
		double r = build.width() * 0.48, best = Footholds.NONE;
		for (int i = 0; i < 5; i++) {
			best = Math.max(best, feet.under(x + (i == 4 ? 0.0 : (i & 1) == 0 ? -r : r), z + (i == 4 ? 0.0 : (i & 2) == 0 ? -r : r), y + 0.05));
		}
		return best;
	}

	/** Whether the game has it in the air at the end of this tick: its body goes where the game's does, up and down, legs and all. */
	private void flight() {
		lands = Math.max(0, lands - 1);
		if (lands == 6) {
			soak = clamp(hit * 0.24 / size, 0.4, 3.0);
			hipVy = -Math.min(hit * 1.0, 13.0 * size);
		}
		double floor = floorOf(toX, toY, toZ), down = (goY - toY) / TICK;
		// (held up this long it stands on something, be it the last hair of an edge)
		upheld = Math.abs(toY - goY) < 1.0E-4 ? upheld + 1 : 0;
		if (upheld > 5) {
			floor = toY;
		}
		above = floor == Footholds.NONE ? 9.0 : toY - floor;
		falling = Math.max(down, falling * 0.75);
		if (above > OFF * size) {
			if (!aloft) {
				aloft = true;
				airs = 0;
				limping = false;
				calm = false;
				ease = 0;
				for (int i = 0; i < 2; i++) {
					lift(i);
				}
			}
			airs++;
			flown = Math.min(1.0, flown + 0.16);
			for (int i = 0; i < 2; i++) {
				skims[i] = homing[i] = false;
				late[i] = 0;
			}
			return;
		}
		flown = Math.max(0.0, flown - 0.25);
		if (aloft) {
			// down: the legs take it up, the more the faster it came
			aloft = false;
			hit = falling;
			// (the feet touch first: the hips go on down from the next tick)
			hipVy = 0.0;
			lands = 7;
			for (int i = 0; i < 2; i++) {
				// each foot straight down from where it hangs
				double h = feet.stand(fx[i], fz[i], toY + 0.3 * size);
				tx[i] = fx[i] + toX - goX;
				tz[i] = fz[i] + toZ - goZ;
				ty[i] = h == Footholds.NONE || Math.abs(h - toY) > 0.22 * size ? toY : h;
				sy[i] = by[i] = fy[i];
				tyaw[i] = toYaw;
				arc[i] = 0.0;
				through[i] = 0.0;
				lasts[i] = STEP * 2.5;
				homing[i] = true;
				swings[i] = true;
			}
			jolted = Math.min(jolted, 6);
		}
	}

	/** One step of the solver in the air: the legs go along with the hips, tread for a hold, and reach down as the ground comes. */
	private void hang(double oldX, double oldZ) {
		double lx = yawCos(), lz = yawSin(), t = (airs - 1) * TICK, dy = (toY - goY) / 3.0;
		// (it comes down faster and faster: so long till its feet touch, seconds)
		double lasts = (Math.sqrt(falling * falling + 2.0 * GRAVITY * above) - falling) / GRAVITY, reach = falling > 0.5 ? clamp(1.0 - (lasts - 0.08) / 0.28, 0, 1) : 0.0;
		double sp = Math.sqrt(rvx * rvx + rvz * rvz), ahead = sp > 1.0E-6 ? Math.min(AHEAD * size, sp * 0.05) / sp : 0.0, go = 1.0 - 1.0 / (1.0 + 16.0 * STEP);
		double work = Math.min(1.0, t / 0.25) * (1.0 - reach);
		for (int i = 0; i < 2; i++) {
			double turn = t * 2.0 * Math.PI * 1.7 + (i == 0 ? luck[3] : luck[3] + Math.PI), side = (i == 0 ? -1.0 : 1.0) * (Figure.HIP + 0.7) * px;
			double fwd = (0.17 * work * Quat.cos(turn) + 0.05 * reach * (i == 0 ? 1.0 : -1.0)) * size;
			// (left behind by the throw at first; out the way it's going as it comes down)
			double trail = reach * 2.0 - 1.0, wx = lx * side - lz * fwd + rvx * ahead * trail, wz = lz * side + lx * fwd + rvz * ahead * trail;
			double flat = wx * wx + wz * wz, l = leg * (0.955 - 0.07 * work * (1.0 + Quat.sin(turn)));
			double wy = -Math.sqrt(Math.max(0.3 * leg * leg, l * l - flat));
			fx[i] += hipX - oldX;
			fz[i] += hipZ - oldZ;
			fy[i] += dy;
			fx[i] += (hipX + wx - fx[i]) * go;
			fz[i] += (hipZ + wz - fz[i]) * go;
			fy[i] += (hipY + wy - fy[i]) * go;
			double floor = feet.under(fx[i], fz[i], hipY - 0.3 * leg);
			if (floor != Footholds.NONE) {
				fy[i] = Math.max(fy[i], floor);
			}
			fyaw[i] += Figure.wrap(yaw - fyaw[i]) * go;
			tx[i] = fx[i];
			ty[i] = fy[i];
			tz[i] = fz[i];
			tyaw[i] = yaw;
		}
	}

	// ---- Walking on a hurt leg ----

	/** Faster than this (blocks a second) the game is walking it, and a hurt body's own legs carry it. */
	private static final double WALKS = 0.6;
	private boolean limping;
	/** How far it is through its two steps, 0 to 1 from the good foot's landing; the way it goes; feet hurrying to catch up. */
	private double phase, goesX, goesZ, paceOf = 1.0;
	private final boolean[] hurries = new boolean[2];
	/** When each foot last left the ground, in steps of the solver. */
	private final int[] leftAt = new int[2];
	/** How far each leg is swung forward along the way it faces, as arms go by it. */
	private final double[] strode = new double[2];

	private int worse() {
		return hurt[1] > hurt[0] ? 1 : 0;
	}

	private double lands(int i) {
		if (i != worse()) {
			return 0.0;
		}
		// the hurt foot comes down late and the good one hurries after it, each before the other leaves the ground if it can be
		double good = stride(1 - i, paceOf) / paceOf, bad = stride(i, paceOf) / paceOf, late = 0.5 + 0.10 * hurt[i], room = Math.min(0.04, Math.max(0.0, (good + bad - 1.0) * 0.5));
		return good + bad < 1.0 ? late + ((good + 1.0 - bad) * 0.5 - late) * clamp((1.05 - good - bad) * 10.0, 0, 1) : clamp(late, 1.0 - bad + room, good - room);
	}

	/** How far over the ground foot {@code i} stays down for. */
	private double stride(int i, double pace) {
		double side = Math.abs(goesX * yawCos() + goesZ * yawSin()), most = size * (1.0 - 0.55 * side);
		return i == worse() ? Math.min((0.58 - 0.18 * hurt[i]) * pace, longest(i, most)) : Math.min(0.64 * pace, longest(i, most));
	}

	/** The furthest it goes over foot {@code i} while that stays down. */
	private double longest(int i, double most) {
		return i == worse() ? 0.64 * (1.0 - 0.10 * hurt[i]) * most : 0.66 * most;
	}

	private void limps() {
		limping = true;
		calm = false;
		ease = fade = still = walking = 0;
		quiet = 0;
		double sp = Math.max(1.0E-6, Math.sqrt(rvx * rvx + rvz * rvz));
		goesX = rvx / sp;
		goesZ = rvz / sp;
		paceOf = pace(sp);
		// the hurt foot goes first, off the good one; if that's the one in the air, the other way about
		int bad = worse(), first = swings[1 - bad] && !swings[bad] ? 1 - bad : bad;
		double duty = stride(first, paceOf) / paceOf;
		phase = lands(first) + duty + (1.0 - duty) * 0.15;
		phase -= Math.floor(phase);
		hurries[0] = hurries[1] = false;
	}

	/** The least time (seconds) a foot takes to swing from where it left the ground to where it comes down. */
	private static final double COMES_ROUND = 0.19;

	/** How far it goes in two steps. */
	private double pace(double speed) {
		double side = Math.abs(goesX * yawCos() + goesZ * yawSin());
		double own = size * (0.72 + 0.27 * speed / Math.sqrt(size)) * (1.0 - 0.35 * side), most = size * (1.0 - 0.55 * side);
		// a walker has a foot down all the time: no longer than its two feet carry it, if the good one still has the time to come round
		double good = longest(1 - worse(), most), both = good + longest(worse(), most);
		return Math.min(own, Math.max(0.96 * both, good + COMES_ROUND * speed));
	}

	/** One step of the solver of limping along the way the game moves it: each foot in its turn down, still, and up again. */
	private void limp() {
		double sp = Math.sqrt(rvx * rvx + rvz * rvz);
		if (sp > 0.2 * size) {
			double gx = goesX + (rvx / sp - goesX) * 0.2, gz = goesZ + (rvz / sp - goesZ) * 0.2, l = Math.sqrt(gx * gx + gz * gz);
			if (l > 0.05) {
				goesX = gx / l;
				goesZ = gz / l;
			} else {
				goesX = rvx / sp;
				goesZ = rvz / sp;
			}
		}
		paceOf += (pace(sp) - paceOf) * 0.25;
		phase += sp * STEP / paceOf;
		phase -= Math.floor(phase);
		double lx = yawCos(), lz = yawSin();
		for (int i = 0; i < 2; i++) {
			double down = stride(i, paceOf), duty = down / paceOf, p = phase - lands(i);
			p -= Math.floor(p);
			double ax = fx[i] - cx, az = fz[i] - cz;
			// (it leaves the ground as a tick begins: a foot seen off it by part of a tick's way only looks dragged)
			double soon = clock % 3 == 0 ? p + 1.5 * sp * STEP / paceOf : p < duty + 2.0 * sp * STEP / paceOf ? 0.0 : p;
			if (!swings[i] && (soon >= duty && (1.0 - p) * paceOf > 0.11 * sp || ax * ax + az * az > 0.48 * 0.48 * size * size || Math.abs(ry - fy[i]) > 0.25 * size)) {
				swings[i] = true;
				hurries[i] = false;
				if (soon < duty) {
					// pulled off early: the beat goes with it, or every step after would come off it as well
					phase = lands(i) + duty;
					phase -= Math.floor(phase);
					p = duty;
				}
				homing[i] = false;
				late[i] = 0;
				through[i] = 0.0;
				lasts[i] = 0.12;
				leftAt[i] = clock;
				sy[i] = by[i] = fy[i];
			}
			if (swings[i]) {
				if (skims[i] && p < duty && !hurries[i]) {
					// swept off its spot: it's set down again further on
					hurries[i] = true;
					skims[i] = false;
					through[i] = 0.0;
					lasts[i] = 0.10;
					sy[i] = fy[i];
				}
				double on = Math.max(down * 0.5 - p * paceOf, 0.08 * size) + sp * 0.08;
				if (!hurries[i]) {
					if (p >= duty - 2.0 * sp * STEP / paceOf) {
						on = (1.0 - p) * paceOf + down * 0.5;
						lasts[i] = Math.max(0.05, Math.min(0.6, (1.0 - duty) * paceOf / Math.max(0.3, sp)));
						through[i] = lasts[i] * Math.max(0.0, p - duty) / (1.0 - duty);
					} else {
						// (never up and down again within a tick)
						through[i] = clock - leftAt[i] < 5 ? Math.min(through[i], lasts[i] - 1.5 * STEP) : lasts[i];
					}
				}
				double s = (i == 0 ? -1.0 : 1.0) * (Figure.HIP + 0.3) * px;
				tx[i] = cx + goesX * on + lx * s;
				tz[i] = cz + goesZ * on + lz * s;
				tyaw[i] = yaw;
				double h = feet.stand(tx[i], tz[i], ry + 0.3 * size);
				ty[i] = h == Footholds.NONE || Math.abs(h - ry) > 0.22 * size ? ry : h;
				arc[i] = (i == worse() ? 0.05 - 0.025 * hurt[i] : 0.06) * size;
			}
			double fwd = -(fx[i] - hipX) * lz + (fz[i] - hipZ) * lx;
			strode[i] = clamp(fwd / (0.27 * size), -1.2, 1.2);
		}
	}

	/** Whether a foot has to step, and which. */
	private void choose() {
		for (int i = 0; i < 2; i++) {
			if (!swings[i]) {
				// left too far behind (or the ground dropped away): it comes along whether it will or not
				double dx = fx[i] - hipX, dz = fz[i] - hipZ, dy = hipY - fy[i], flat = Math.sqrt(dx * dx + dz * dz);
				boolean other = swings[1 - i];
				if (!free && ry - fy[i] > 0.25 * size) {
					// the game has lifted it up a step
					step(i);
				} else if (flat > TRAIL * size * (other ? 1.15 : 1.0) || dy > leg * 1.12 && flat * flat + dy * dy > leg * leg * 1.3) {
					// (one that has only just come down and is still too far off got no nearer for the other being in its way)
					step(!other && landed[i] > landed[1 - i] && clock - landed[i] < 12 ? 1 - i : i);
				}
			}
		}
		if (swings[0] || swings[1]) {
			return;
		}
		if (Math.abs(fy[0] - fy[1]) > 0.25 * size) {
			// one foot up a step: the other comes after it, as no leg is long enough to stand like that
			step(landed[0] < landed[1] ? 0 : 1);
			return;
		}
		double wait = braced > 0 ? 0.0 : REACT;
		boolean bracing = setting();
		if (!bracing && off > bearable() && unsteady >= wait) {
			if (Math.sqrt(vx * vx + vz * vz) < 0.6 * size) {
				fussed++;
			}
			int go = pick(nx, nz), o = 1 - go;
			if (landed[go] > landed[o] && from(o) > from(go) && vx * vx + vz * vz < 1.4 * size * size) {
				// it has only just set that one down: the other, left further behind, is what holds it back
				go = o;
			}
			step(go);
			return;
		}
		if (bracing) {
			// the leading foot toward the blow, the other back from it
			if (braceSteps < 4 && jolted > 6) {
				int first = lead();
				for (int n = 0; n < 2; n++) {
					int i = n == 0 ? 1 - first : first;
					set(i);
					if ((fx[i] - w[0]) * (fx[i] - w[0]) + (fz[i] - w[2]) * (fz[i] - w[2]) > 0.09 * 0.09 * size * size) {
						braceSteps++;
						step(i);
						break;
					}
				}
			}
			return;
		}
		for (int i = 0; i < 2; i++) {
			if (Math.abs(Figure.wrap(yaw - fyaw[i])) > 42.0) {
				step(i);
				return;
			}
		}
	}

	/** Setting itself for a blow that hasn't come: with one foot up it's off the other by a little, which is no stumble. */
	private boolean setting() {
		return braced > 0 && (off <= 0.0 || jolted > 6 && reel <= 0 && off < 0.24 * size);
	}

	private int braceSteps;
	/** For how many ticks it has gone on stepping though the game keeps it still. */
	private int astray;
	/** Ticks the last of a fade has been held for a knee. */
	private int lingers;

	/** The side it sets toward a blow: the left, where a shield is, unless only the right hand carries something like one. */
	private int lead() {
		return loads[0] >= 5.0 && loads[1] < 5.0 ? 0 : 1;
	}

	/** Where foot {@code i} stands in a brace, into w. */
	private void set(int i) {
		double lx = yawCos(), lz = yawSin(), side = (i == 0 ? -1.0 : 1.0) * (Figure.HIP + 0.9) * px;
		double across = braceX * lx + braceZ * lz, along = -braceX * lz + braceZ * lx, d = (i == lead() ? -0.20 : 0.24) * size * (0.4 + 0.6 * braceBy);
		// (against one from the side, whichever foot is on that side is the one out to it)
		double out = across * (i == 0 ? -1.0 : 1.0) > 0.0 ? Math.abs(across) * 0.16 * size : Math.abs(across) * 0.10 * size;
		double s = side + (i == 0 ? -1.0 : 1.0) * out, f = d * along;
		w[0] = cx + lx * s - lz * f;
		w[2] = cz + lz * s + lx * f;
	}

	/** Steps it has taken while hardly moving, since it was last shoved. */
	private int fussed;

	/** How far off its feet it will stand: a little more after each step that didn't help (the edge of a slab is in the way). */
	private double bearable() {
		// (on its own weight it can't: it would topple slowly)
		return (free ? 0.03 : Math.min(0.2, 0.03 + 0.03 * Math.max(0, fussed - 2))) * size;
	}

	/** How far over the ground foot {@code i} is from the hips, squared. */
	private double from(int i) {
		return (fx[i] - hipX) * (fx[i] - hipX) + (fz[i] - hipZ) * (fz[i] - hipZ);
	}

	/** Which foot to step with the way given: the one on that side, else the one left behind, else a hurt one, else by luck. */
	private int pick(double wx, double wz) {
		double lx = yawCos(), lz = yawSin();
		double side = wx * lx + wz * lz, ahead = wz * lx - wx * lz;
		double lead = ((fz[1] - fz[0]) * lx - (fx[1] - fx[0]) * lz) * ahead / size;
		// (the left foot is 1: lead is how far it is ahead, front to back only, or a fall sideways would cross its legs)
		double left = -lead * 4.0 + side * 1.1 + (hurt[1] - hurt[0]) * 0.5 + (luck[3] - 0.5) * 0.3;
		return left > 0.0 ? 1 : 0;
	}

	private void lift(int i) {
		if (!swings[i]) {
			step(i);
		}
	}

	private void step(int i) {
		swings[i] = true;
		late[i] = 0;
		homing[i] = false;
		through[i] = 0.0;
		by[i] = sy[i] = fy[i];
		double hurry = clamp(off / (0.3 * size) + (free ? 0.0 : Math.sqrt(rvx * rvx + rvz * rvz) * 0.08), 0, 1);
		if (braced > 0) {
			hurry = Math.max(hurry, 0.85);
		}
		lasts[i] = (SLOW + (QUICK - SLOW) * hurry) * (1.0 + 0.45 * hurt[i]) * (1.0 - 0.25 * hurt[1 - i]) * Math.sqrt(size);
		tyaw[i] = yaw;
		aim(i, lasts[i]);
	}

	/** Picks where foot {@code i} comes down, {@code in} seconds from now. */
	private void aim(int i, double in) {
		double x = cx, z = cz, gx, gz;
		if (free) {
			double svx = vx, svz = vz;
			int n = (int) Math.round(in / STEP);
			for (int k = 0; k < n; k++) {
				pull(x, z, svx, svz, i != 0 && !swings[0], i != 1 && !swings[1]);
				svx += acc[0] * STEP;
				svz += acc[1] * STEP;
				x += svx * STEP;
				z += svz * STEP;
			}
			gx = x + svx / kappa;
			gz = z + svz / kappa;
		} else {
			double go = tau * (1.0 - StrictMath.exp(-in / tau));
			x = toX + rvx * go + ox + ovx * 0.05;
			z = toZ + rvz * go + oz + ovz * 0.05;
			double more = Math.min(tau, 0.12) * StrictMath.exp(-in / tau);
			gx = x + rvx * more + ovx * 0.04;
			gz = z + rvz * more + ovz * 0.04;
		}
		double dx = gx - x, dz = gz - z, d = Math.sqrt(dx * dx + dz * dz), wx = nx, wz = nz;
		if (d > 0.01) {
			wx = dx / d;
			wz = dz / d;
		}
		boolean bracing = setting();
		if (!bracing && off > 0.0) {
			d += PAST * size;
		}
		double reach = REACH * size * (1.0 - 0.3 * hurt[i]);
		d = Math.min(d, reach);
		double lx = yawCos(), lz = yawSin(), s = i == 0 ? -1.0 : 1.0;
		double wide = (Figure.HIP + 0.5 + 1.3 * Math.max(effort, bracing ? 0.8 : 0.0)) * px;
		double px1 = x + wx * d + lx * s * wide, pz1 = z + wz * d + lz * s * wide;
		if (bracing) {
			set(i);
			px1 = w[0];
			pz1 = w[2];
		}
		// not across the other foot: clear of it to its own side, unless it passes well before or behind
		int o = 1 - i;
		double ox1 = swings[o] ? tx[o] : fx[o], oz1 = swings[o] ? tz[o] : fz[o];
		double across = ((px1 - ox1) * lx + (pz1 - oz1) * lz) * s, along = Math.abs(-(px1 - ox1) * lz + (pz1 - oz1) * lx);
		double apart = along > 7.0 * px ? 3.8 * px : 4.3 * px;
		if (across < apart) {
			px1 += lx * s * (apart - across);
			pz1 += lz * s * (apart - across);
		}
		double from = !free ? ry : swings[o] ? level : fy[o];
		if (feet.search(px1, pz1, wx, wz, from, STEP_UP * size, x, z, reach + 0.04 * size, ox1, oz1, lx * s, lz * s)) {
			tx[i] = feet.x;
			ty[i] = feet.y;
			tz[i] = feet.z;
		} else {
			// nothing to stand on: the foot goes out over the drop and down
			tx[i] = px1;
			tz[i] = pz1;
			double h = feet.under(px1, pz1, from + 0.1);
			ty[i] = h == Footholds.NONE ? from - 3.0 : h;
		}
		if (!free && Math.abs(ty[i] - ry) > 0.22 * size) {
			// the game stands it with its box half over an edge: its feet stand where the game has them, as they always do there
			double k = Math.min(1.0, 0.35 * leg / Math.max(1.0E-6, Math.sqrt((px1 - toX) * (px1 - toX) + (pz1 - toZ) * (pz1 - toZ))));
			tx[i] = toX + (px1 - toX) * k;
			tz[i] = toZ + (pz1 - toZ) * k;
			ty[i] = ry;
		}
		// over whatever lies between
		double top = Math.max(sy[i], ty[i]), hump = top;
		for (int k = 1; k <= 3; k++) {
			double h = feet.clear(fx[i] + (tx[i] - fx[i]) * k * 0.25, fz[i] + (tz[i] - fz[i]) * k * 0.25, top + 0.3);
			hump = Math.max(hump, h);
		}
		double far = Math.sqrt((tx[i] - fx[i]) * (tx[i] - fx[i]) + (tz[i] - fz[i]) * (tz[i] - fz[i]));
		arc[i] = hump - top + (0.035 + 0.07 * Math.min(1.0, far / size)) * size * (1.0 - 0.5 * hurt[i]);
	}

	private static double smooth(double s) {
		return s * s * (3.0 - 2.0 * s);
	}

	/** Carries foot {@code i} on through its step, and sets it down. */
	private void swing(int i) {
		double s0 = Math.min(1.0, through[i] / lasts[i]);
		through[i] += STEP;
		double s1 = Math.min(1.0, through[i] / lasts[i]);
		if (state == State.FALLING) {
			// dragged along loosely under it
			double k = 0.18;
			fx[i] += (hipX - fx[i]) * k * 0.5;
			fz[i] += (hipZ - fz[i]) * k * 0.5;
			double floor = feet.under(fx[i], fz[i], hipY);
			fy[i] = Math.max(Math.max(fy[i] - 3.0 * STEP, hipY - leg), floor);
			return;
		}
		double m0 = smooth(s0), m1 = smooth(s1);
		if (limping) {
			// (evenly, as there's little time for it)
			m0 = m0 * 0.2 + s0 * 0.8;
			m1 = m1 * 0.2 + s1 * 0.8;
		} else if (homing[i] && !skims[i]) {
			// (in no hurry it's picked up first, then carried over, then set down)
			m0 = smooth(clamp((s0 - 0.25) / 0.6, 0, 1));
			m1 = smooth(clamp((s1 - 0.25) / 0.6, 0, 1));
		}
		double k = m0 >= 1.0 ? 1.0 : (m1 - m0) / (1.0 - m0);
		fx[i] += (tx[i] - fx[i]) * k;
		fz[i] += (tz[i] - fz[i]) * k;
		fyaw[i] += Figure.wrap(tyaw[i] - fyaw[i]) * k;
		// (never further off than the leg reaches, or it would be drawn short, across the other)
		double awayX = fx[i] - hipX, awayZ = fz[i] - hipZ, away = Math.sqrt(awayX * awayX + awayZ * awayZ), furthest = 0.9 * leg;
		if (away > furthest) {
			fx[i] = hipX + awayX / away * furthest;
			fz[i] = hipZ + awayZ / away * furthest;
		}
		beside(i, 3.8 + 2.0 * s1 * (1.0 - s1));
		double out = (i == 0 ? -1.0 : 1.0) * Figure.HIP * px;
		double legX = tx[i] - hipX - out * yawCos(), legZ = tz[i] - hipZ - out * yawSin();
		double reached = hipY - ty[i], flat2 = legX * legX + legZ * legZ;
		// up early and down late, so a step's edge is cleared either way
		double up = smooth(Math.min(1.0, ty[i] > sy[i] ? s1 * 1.9 : Math.max(0.0, s1 * 1.9 - 0.9)));
		double y = sy[i] + (ty[i] - sy[i]) * up + arc[i] * 4.0 * s1 * (1.0 - s1);
		if (s1 < 1.0) {
			double floor = feet.clear(fx[i], fz[i], Math.max(Math.max(sy[i], ty[i]) + 0.05, hipY - 0.4 * leg));
			// (a leg folded right up under the hips looks like a hop on the spot)
			double away2 = (fx[i] - hipX) * (fx[i] - hipX) + (fz[i] - hipZ) * (fz[i] - hipZ);
			// and no knee folds all at once
			double least = Math.max(0.75, Quat.cos(Math.min(2.0 * StrictMath.acos(fold[i]) + FOLD, Math.PI) * 0.5)) * leg;
			double most = hipY - Math.sqrt(Math.max(0.0, least * least - away2));
			fy[i] = Math.max(Math.min(y, most), floor);
			return;
		}
		boolean lands = ty[i] > level - 2.0 && (homing[i] || limping || Math.sqrt(flat2 + reached * reached) <= leg * 1.01);
		if (lands) {
			fx[i] = tx[i];
			fy[i] = ty[i];
			fz[i] = tz[i];
			fyaw[i] = tyaw[i];
			swings[i] = false;
			landed[i] = clock;
			skims[i] = false;
			if (airborne && hipVy < -HARD_LANDING && mayFall) {
				fall();
			} else {
				// (the weight comes onto it: the knees give a little, and straighten again)
				hipVy -= (calm || limping ? 0.10 : 0.22) * size;
			}
			return;
		}
		// it isn't there yet: hang toward it at the end of the leg and keep looking
		double dy = Math.min(leg * 0.97, Math.sqrt(Math.max(0.1, leg * leg * 0.95 - Math.min(flat2, leg * leg * 0.5))));
		fy[i] = Math.max(hipY - dy, Math.max(ty[i], feet.clear(fx[i], fz[i], hipY - 0.3 * leg)));
		int o = 1 - i;
		if (through[i] > lasts[i] + 0.15 && (!free || !swings[o])) {
			// it has felt about long enough: straight down under its own hip
			double x = homeOf(i, hipX, hipZ, true), z = homeOf(i, hipX, hipZ, false), h = free ? feet.stand(x, z, hipY - 0.35 * leg) : ry;
			if (h != Footholds.NONE && h > hipY - 1.3 * leg) {
				tx[i] = x;
				ty[i] = h;
				tz[i] = z;
				tyaw[i] = yaw;
				sy[i] = fy[i];
				arc[i] = 0.0;
				through[i] = 0.0;
				lasts[i] = 0.12;
				homing[i] = true;
				return;
			}
		}
		if (ty[i] > level - 2.0 && through[i] > lasts[i] + 2.0 * TICK / 3.0) {
			// nowhere it may go is in reach (the other foot is under it, or there's an edge): down as near as it gets
			double k2 = Math.min(1.0, Math.sqrt(Math.max(0.05 * leg * leg, leg * leg * 0.96 - reached * reached) / flat2)), x = hipX + (tx[i] - hipX) * k2, z = hipZ + (tz[i] - hipZ) * k2;
			double h = feet.stand(x, z, hipY - 0.35 * leg);
			if (h != Footholds.NONE && h > hipY - 1.3 * leg) {
				tx[i] = x;
				ty[i] = h;
				tz[i] = z;
				return;
			}
		}
		aim(i, STEP);
		if (!swings[o] && hipY - fy[o] < 0.6 * leg && ty[i] < fy[o] - 0.25 * size) {
			// too far down to step: the other leg is folded as far as it goes, so it drops onto this one
			step(o);
		}
	}

	/** Keeps foot {@code i} on its own side of the other as it goes by, {@code pixels} from it. */
	private void beside(int i, double pixels) {
		int o = 1 - i;
		double s = i == 0 ? -1.0 : 1.0, lx = yawCos() * s, lz = yawSin() * s;
		double lacks = pixels * px - ((fx[i] - fx[o]) * lx + (fz[i] - fz[o]) * lz);
		if (lacks > 0.0) {
			// (gently, in case it starts from the wrong side)
			double k = Math.min(lacks, 0.9 * px);
			fx[i] += lx * k;
			fz[i] += lz * k;
		}
	}

	/** The hips' height: as high as the feet under them let them be, less the crouch. */
	private void height() {
		boolean p0 = !swings[0], p1 = !swings[1];
		if (free) {
			if (p0 || p1) {
				level = calm ? homeY : p0 && p1 ? Math.min(fy[0], fy[1]) + 0.35 * Math.abs(fy[0] - fy[1]) : p0 ? fy[0] : fy[1];
			}
		} else {
			level = ry;
		}
		double sink = calm ? 0.05 : 0.05 + 1.15 * effort * effort;
		if (braced > 0) {
			sink += 0.55 * braceBy;
		}
		if (reel > 0) {
			sink += 0.5 * reelHard;
		}
		soak *= 1.0 - STEP / 0.12;
		sink += soak;
		if (aloft) {
			// (nothing bears on the knees)
			sink = 0.0;
		}
		for (int i = 0; i < 2; i++) {
			if (!swings[i] && swings[1 - i]) {
				// a hurt leg gives when it has to bear it all
				sink += (limping ? 0.55 : 1.6) * hurt[i];
			}
		}
		sink = Math.max(sink, 0.25 * Math.max(hurt[0], hurt[1]));
		if (jolted < 3 && braced <= 0) {
			// (driven off it stands tall for a moment: knees give as the weight comes onto them, not before)
			sink = Math.min(sink, crouch / px);
		}
		crouch += (sink * px - crouch) * (1.0 - 1.0 / (1.0 + STEP / (sink * px > crouch ? 0.16 : 0.08)));
		double want = level + leg - crouch;
		double top = Double.MAX_VALUE, r = Math.toRadians(yaw), side = Figure.HIP * px * Quat.cos(r), sideZ = Figure.HIP * px * Quat.sin(r);
		for (int i = 0; i < 2; i++) {
			double x = swings[i] ? tx[i] : fx[i], y = swings[i] ? ty[i] : fy[i], z = swings[i] ? tz[i] : fz[i];
			// (from the hip it hangs from, not from between them)
			double jx = x - hipX - side * (i == 0 ? -1.0 : 1.0), jz = z - hipZ - sideZ * (i == 0 ? -1.0 : 1.0);
			double flat2 = jx * jx + jz * jz, l = leg * (swings[i] ? 0.985 : 0.997);
			double most = y + Math.sqrt(Math.max(0.2 * l * l, l * l - flat2)) + tiptoe(flat2);
			if (!swings[i]) {
				top = Math.min(top, y + Math.sqrt(Math.max(0.16 * leg * leg, leg * leg - flat2)) + tiptoe(flat2));
				want = Math.min(want, most);
			} else if (!limping && !aloft && ty[i] > level - 0.7 * size) {
				double s = clamp(through[i] / lasts[i], 0, 1);
				want = Math.min(want, want + (most - want) * s * s);
			}
		}
		if (!p0 && !p1 && (free && !skims[0] && !skims[1] || state == State.FALLING)) {
			hipVy -= GRAVITY * STEP;
			hipY += hipVy * STEP;
			double floor = feet.under(hipX, hipZ, hipY);
			if (hipY < floor + 0.3 * leg) {
				hipY = floor + 0.3 * leg;
				hipVy = 0.0;
			}
			return;
		}
		double f = 2.0 * Math.PI * (calm ? 2.4 : 3.4);
		hipVy += (f * f * (want - hipY) - 2.0 * 0.8 * f * hipVy) * STEP;
		hipY += hipVy * STEP;
		if (hipY > top) {
			hipY = top;
			hipVy = Math.min(hipVy, 0.0);
		}
		double low = (p0 && p1 ? Math.min(fy[0], fy[1]) : p0 ? fy[0] : p1 ? fy[1] : level) + 0.55 * leg;
		if (hipY < low) {
			hipY = low;
			hipVy = Math.max(hipVy, 0.0);
		}
	}

	/** A leg standing aslant stands on the edge of its sole, which puts the hips this much higher than its middle would. */
	private double tiptoe(double flat2) {
		return px * Figure.raise(Math.min(0.8, Math.sqrt(flat2) / leg));
	}

	private double easing() {
		return ease <= 0 ? 0.0 : Math.min(1.0, (double) ease / EASE);
	}

	/** Sets every muscle's aim: lean against the fall, arms out the other way, head kept level. */
	private void posture() {
		double c = yawCos(), s = yawSin();
		// the way it's going over, in body space: x to its left, z to its front
		double bx = (sx * c + sz * s) / size, bz = (-sx * s + sz * c) / size, d = Math.sqrt(bx * bx + bz * bz);
		double k = d > 1.0E-6 ? Math.min(1.0, d / 0.3) / d : 0.0;
		bx *= k;
		bz *= k;
		double u = calm ? effort * 0.5 : effort, loose = reel > 0 ? reelHard : 0.0;
		// lean: against the fall; a wall at its back or a hand on one lets it stay up
		double lx = -bx * 0.30 * u, lz = -bz * (bz < 0.0 ? 0.42 : 0.24) * u + 0.10 * u;
		lx += (swayX * c + swayZ * s);
		lz += (-swayX * s + swayZ * c) + 0.02 * loose;
		double braceTurn = 0.0;
		if (braced > 0) {
			double qx = braceX * c + braceZ * s, qz = -braceX * s + braceZ * c;
			lx -= qx * 0.20 * braceBy;
			lz -= qz * 0.22 * braceBy;
			braceTurn = (lead() == 0 ? -1.0 : 1.0) * qz * 0.35 * braceBy;
		}
		for (int i = 0; i < 2; i++) {
			if (!swings[i] && hurt[i] > 0.0) {
				// over the hurt leg as it's stood on, as a limp goes
				lx += (i == 0 ? -1.0 : 1.0) * (limping ? 0.24 : 0.10) * hurt[i] * (swings[1 - i] ? 1.0 : 0.0);
			}
		}
		double twist = swayTwist;
		if (flown > 0.0) {
			double go = airs * TICK * 2.0 * Math.PI * 1.1;
			lx += flown * 0.10 * Quat.sin(go);
			lz += flown * (0.06 + 0.08 * Quat.cos(go));
			twist += flown * 0.12 * Quat.sin(go * 1.4);
		}
		if (limping) {
			lz += 0.07 + 0.05 * Math.max(hurt[0], hurt[1]);
			twist += (strode[1] - strode[0]) * 0.09;
		}
		for (int i = 0; i < 2; i++) {
			if (swings[i] && !homing[i] && !limping) {
				// the shoulders turn against the stepping leg
				double ahead = (-(tx[i] - hipX) * s + (tz[i] - hipZ) * c) / size;
				twist += (i == 0 ? 1.0 : -1.0) * -0.35 * ahead;
			}
		}
		twist = clamp(twist + braceTurn, -0.4, 0.4);
		double e = 1.0 - easing();
		// a lean toward +x is a turn about -z, one toward +z about +x
		Quat.turn(clamp(lz, -0.35, 0.4) * e, twist * e, -clamp(lx, -0.38, 0.38) * e, upper.want, 0);
		if (ease > 0 && hurt[0] != hurt[1]) {
			Quat.copy(rest.turns, 0, a, 0);
			Quat.lerp(upper.want, 0, a, 0, easing(), upper.want, 0);
		}
		upper.trunkHertz = calm ? 1.9 : 2.5 - 0.2 * loose;
		upper.armHertz = calm ? 1.7 : 2.3 - 0.5 * loose;
		// the eyes stay level: the head takes back most of what the trunk does
		Quat.vector(upper.is, 0, v, 0);
		double keep = loose > 0.0 ? 0.5 : 0.62;
		Quat.turn(clamp(-v[0] * keep + 0.05 * loose, -0.5, 0.5) * e, clamp(-v[1] * 0.7, -0.5, 0.5) * e, clamp(-v[2] * keep, -0.36, 0.36) * e, upper.want, 4);
		for (int i = 0; i < 2; i++) {
			double side = i == 0 ? -1.0 : 1.0, heavy = 1.0 / (1.0 + 0.12 * loads[i]);
			// high on the side it's falling away from, out to both, forward against a fall back and back against one forward
			double away = -bx * side;
			double l = luck[i] - 0.5, wave = Quat.sin(age * TICK * 11.0 + luck[i] * 6.3) * (0.22 * u + 0.55 * loose * Math.min(1.0, 1.6 * (double) reel / Math.max(1, reelOf)));
			double out = (0.10 + u * (0.62 + 0.45 * away + 0.5 * l) + 0.40 * loose * Math.min(1.0, 1.6 * (double) reel / Math.max(1, reelOf))) * heavy + Math.abs(wave) * 0.5;
			double fwd = (u * (bz < 0.0 ? -bz * 0.95 : -bz * 0.45) + 0.12 * u + l * 0.5 * u) * heavy + wave * 0.6;
			double bent = 0.16 + u * (0.45 + 0.5 * (1.0 - luck[i])) + 0.25 * loose * luck[i];
			if (flown > 0.0) {
				// nothing underfoot: the arms go round for something to hold, more the longer it lasts
				double go = airs * TICK * 2.0 * Math.PI * 1.5 + (i == 0 ? 0.0 : 2.4);
				out += flown * (0.45 + 0.35 * Quat.sin(go)) * heavy;
				fwd += flown * 0.75 * Quat.cos(go) * heavy;
				bent += flown * (0.25 + 0.2 * Quat.sin(go + 1.0));
			}
			if (limping) {
				// each arm goes with the other side's leg, the one by the hurt leg held in to it
				fwd += strode[1 - i] * 0.42 * (1.0 - 0.6 * hurt[i]) * heavy + 0.16 * hurt[i];
				out += 0.10 * hurt[1 - i];
				bent += 0.12 + 0.35 * hurt[i] + 0.15 * Math.max(0.0, strode[1 - i]);
			}
			if (braced > 0) {
				// the leading arm up across its front, the other ready close by
				boolean leads = i == lead();
				out += (leads ? 0.02 : 0.12) * braceBy;
				fwd += (leads ? 0.92 : 0.25) * braceBy;
				bent += (leads ? 1.20 : 0.75) * braceBy;
			}
			// no further than there's room for between it and a wall
			double most = room(beside[i]), front = room(ahead);
			out = clamp(out, 0.03, Math.max(0.03, Math.min(1.5, most)));
			if (front < 1.5) {
				fwd = Math.min(fwd, front);
				bent = Math.min(bent, front);
			}
			upper.firm[i] = false;
			if (hold[i] && reach(i)) {
				upper.firm[i] = true;
				continue;
			}
			Quat.turn(0, 0, side * out * e, a, 0);
			Quat.turn(-clamp(fwd, -0.7, 1.6) * e, 0, 0, b, 0);
			Quat.mul(a, 0, b, 0, upper.want, 8 + i * 4);
			upper.wantElbow[i] = -clamp(bent, 0.0, 1.8) * e;
		}
	}

	/** How far an arm may be raised (radians) with a wall {@code away} from its shoulder. */
	private double room(double away) {
		double out = (away - 2.0 * px) / (10.0 * px);
		return out >= 1.0 ? Math.PI / 2.0 : StrictMath.asin(Math.max(0.0, out));
	}

	private final double[] loads = new double[2];
	/** How near a wall is beside each shoulder, and in front. */
	private final double[] beside = {9.0, 9.0};
	private double ahead = 9.0;

	/** Aims arm {@code i} so that its hand is on the wall spot it holds. False once that is out of reach. */
	private boolean reach(int i) {
		double side = i == 0 ? -1.0 : 1.0;
		// the spot as seen from the shoulder, in the trunk's space
		v[0] = holdX[i] - hipX;
		v[1] = holdY[i] - hipY;
		v[2] = holdZ[i] - hipZ;
		Quat.copy(turn, 0, a, 0);
		a[0] = -a[0];
		a[1] = -a[1];
		a[2] = -a[2];
		Quat.rotate(a, 0, v, 0);
		Quat.copy(upper.is, 0, a, 0);
		a[0] = -a[0];
		a[1] = -a[1];
		a[2] = -a[2];
		Quat.rotate(a, 0, v, 0);
		double dx = v[0] - side * 6.0 * px, dy = v[1] - Figure.SHOULDER_Y * px, dz = v[2];
		double d = Math.sqrt(dx * dx + dy * dy + dz * dz), l1 = Figure.ELBOW * px, l2 = Figure.HAND * px;
		if (d > (l1 + l2) * 1.12 || d < 1.0E-4) {
			return false;
		}
		d = clamp(d, l2 - l1 + 0.3 * px, (l1 + l2) * 0.998);
		double n = Math.sqrt(dx * dx + dy * dy + dz * dz), ux = dx / n, uy = dy / n, uz = dz / n;
		// the elbow hangs down and a little out
		double kx = side * 0.35, ky = -1.0, kz = -0.3, f = kx * ux + ky * uy + kz * uz;
		kx -= ux * f;
		ky -= uy * f;
		kz -= uz * f;
		double kl = Math.max(1.0E-6, Math.sqrt(kx * kx + ky * ky + kz * kz));
		kx /= kl;
		ky /= kl;
		kz /= kl;
		double along = (l1 * l1 - l2 * l2 + d * d) / (2.0 * d), out = Math.sqrt(Math.max(0.0, l1 * l1 - along * along));
		double yx = -(ux * along + kx * out) / l1, yy = -(uy * along + ky * out) / l1, yz = -(uz * along + kz * out) / l1;
		// the forearm folds toward the upper arm's front, so its front is away from the elbow's jut
		double zx = -(kx * along - ux * out) / l1, zy = -(ky * along - uy * out) / l1, zz = -(kz * along - uz * out) / l1;
		double xx = yy * zz - yz * zy, xy = yz * zx - yx * zz, xz = yx * zy - yy * zx;
		Quat.axes(xx, xy, xz, yx, yy, yz, zx, zy, zz, upper.want, 8 + i * 4);
		upper.wantElbow[i] = -(Math.PI - StrictMath.acos(clamp((l1 * l1 + l2 * l2 - d * d) / (2.0 * l1 * l2), -1, 1)));
		return true;
	}

	/** Looks for a wall the way it's going over, and puts a hand out to one in reach. */
	private void walls() {
		boolean near = false;
		double low = level + 0.6 * size, high = level + 1.15 * size, shoulderY = hipY + Figure.SHOULDER_Y * px;
		for (int i = 0; i < 4; i++) {
			double wx = i == 0 ? 1 : i == 1 ? -1 : 0, wz = i == 2 ? 1 : i == 3 ? -1 : 0;
			near |= feet.wall(hipX, hipZ, wx, wz, low, high, 1.1 * size) < 1.1 * size;
		}
		nearWall = near;
		upper.walls(near ? feet : null);
		beside[0] = beside[1] = ahead = 2.0 * size;
		if (!near || state == State.FALLING) {
			hold[0] = hold[1] = false;
			return;
		}
		double faceX = -yawSin(), faceZ = yawCos();
		for (int i = 0; i < 2; i++) {
			double side = i == 0 ? -1.0 : 1.0, shX = hipX + side * 6.0 * px * faceZ, shZ = hipZ - side * 6.0 * px * faceX;
			beside[i] = feet.wall(shX, shZ, side * faceZ, -side * faceX, low, high, size);
			ahead = Math.min(ahead, feet.wall(shX, shZ, faceX, faceZ, low, high, size));
		}
		double sp = Math.sqrt(vx * vx + vz * vz), wx = nx, wz = nz;
		boolean wants = off > 0.02 * size || sp > 1.5 * size || reel > 0;
		double c = yawCos(), s = yawSin();
		double arm = (Figure.ELBOW + Figure.HAND) * px;
		if (wants && !calm && !hold[0] && !hold[1]) {
			// the square way nearest to the one it's going
			if (Math.abs(wx) > Math.abs(wz)) {
				wx = Math.signum(wx);
				wz = 0.0;
			} else {
				wx = 0.0;
				wz = Math.signum(wz);
			}
			double bx = wx * c + wz * s, bz = -wx * s + wz * c;
			if (bz > -0.5) {
				for (int i = 0; i < 2; i++) {
					double side = i == 0 ? -1.0 : 1.0;
					if (bx * side < -0.3) {
						continue;
					}
					double shX = hipX + side * 6.0 * px * c, shZ = hipZ + side * 6.0 * px * s;
					double d = feet.wall(shX, shZ, wx, wz, shoulderY - 0.2 * size, shoulderY, arm * 0.98);
					// (right up against it there's no room for an arm between: the shoulder takes it)
					if (d < arm * 0.96 && d > arm * 0.5) {
						hold[i] = true;
						wallX = wx;
						wallZ = wz;
						holdX[i] = shX + wx * (d - 0.01);
						holdY[i] = shoulderY - 1.5 * px;
						holdZ[i] = shZ + wz * (d - 0.01);
						leaning = 12;
					}
				}
			}
		}
		for (int i = 0; i < 2; i++) {
			if (hold[i]) {
				double side = i == 0 ? -1.0 : 1.0;
				double dx = holdX[i] - hipX - side * 6.0 * px * c, dz = holdZ[i] - hipZ - side * 6.0 * px * s, dy = holdY[i] - shoulderY;
				if (leaning <= 0 && !wants || dx * dx + dy * dy + dz * dz > arm * arm * 1.1 || dx * wallX + dz * wallZ < arm * 0.35) {
					hold[i] = false;
				}
			}
		}
	}

	/** Once it has its balance: back under itself in small steps, then still. */
	private void settle() {
		walls();
		double speed = free ? Math.sqrt(vx * vx + vz * vz) : Math.sqrt(rvx * rvx + rvz * rvz);
		boolean swaying = Math.sqrt(ox * ox + oz * oz) > 0.035 * size || Math.sqrt(ovx * ovx + ovz * ovz) > 0.3 * size;
		boolean busy = aloft || reel > 0 || braced > 0 || leaning > 0 || jolted < 6;
		boolean lame = !free && Math.max(hurt[0], hurt[1]) > LAME;
		if (limping) {
			if (lame && !busy && speed > 0.6 * WALKS * size) {
				return;
			}
			limping = false;
			quiet = walking = 0;
		} else if (lame && !busy && !swaying && speed > WALKS * size && (calm || ++walking > 3)) {
			limps();
			return;
		}
		if (!free && !lame && !busy && speed > 0.35 * size && (evenly > 4 || off < 0.3 * size)) {
			// simply walking: the game's walk can have it back
			walking++;
			if (walking > 5 && effort < 0.25 && ++fade > FADE) {
				if (Math.max(now.knee[0], now.knee[1]) > KNEE * 0.9 && ++lingers < 6) {
					// (a knee still has some way to straighten)
					fade = FADE;
				} else {
					rested();
				}
				return;
			}
		} else if (!lame || speed <= WALKS * size) {
			walking = 0;
			if (fade > 0 && (busy || speed <= 0.35 * size)) {
				fade = 0;
			}
		}
		if (calm) {
			if (busy || !free && (speed > 0.6 * size || Math.sqrt((rx - homeX) * (rx - homeX) + (rz - homeZ) * (rz - homeZ)) > 0.02)) {
				calm = false;
				ease = 0;
				return;
			}
			boolean moving = swings[0] || swings[1];
			if (!moving) {
				int go = -1;
				// (once it's easing upright a foot a hair off its place is no reason to step again)
				double far = ease > 0 ? 0.03 * size : 1.0E-7;
				for (int i = 0; i < 2; i++) {
					double hx = homeOf(i, homeX, homeZ, true), hz = homeOf(i, homeX, homeZ, false);
					double d = Math.sqrt((hx - fx[i]) * (hx - fx[i]) + (hz - fz[i]) * (hz - fz[i])) + Math.abs(fy[i] - homeY) + Math.abs(Figure.wrap(yaw - fyaw[i])) * 0.002;
					if (d > far) {
						far = d;
						go = i;
					}
				}
				if (go >= 0) {
					still = 0;
					swings[go] = homing[go] = true;
					late[go] = 0;
					through[go] = 0.0;
					sy[go] = by[go] = fy[go];
					tx[go] = homeOf(go, homeX, homeZ, true);
					ty[go] = homeY;
					tz[go] = homeOf(go, homeX, homeZ, false);
					tyaw[go] = yaw;
					lasts[go] = (0.15 + 0.13 * Math.min(1.0, far / (0.4 * size))) * (1.0 + 0.4 * hurt[go]) * Math.sqrt(size);
					arc[go] = (0.025 + 0.07 * Math.min(1.0, far / (0.5 * size))) * size;
				} else if (++still > 2) {
					if (++ease >= EASE + 1) {
						rested();
					}
				}
			}
			return;
		}
		astray = !free && !busy && !limping && speed < 0.1 * size ? astray + 1 : 0;
		if (astray > (swaying ? 30 : 16)) {
			// its feet have been at it for long enough, and the game stands it still: both straight down under it
			astray = 0;
			quiet = 2;
			for (int i = 0; i < 2; i++) {
				swings[i] = homing[i] = true;
				skims[i] = false;
				late[i] = 0;
				through[i] = 0.0;
				lasts[i] = i == 0 ? 0.2 : 0.3;
				sy[i] = by[i] = fy[i];
				tx[i] = homeOf(i, rx, rz, true);
				ty[i] = ry;
				tz[i] = homeOf(i, rx, rz, false);
				tyaw[i] = yaw;
				arc[i] = 0.02 * size;
			}
		}
		quiet = astray == 0 && quiet == 2 && homing[0] && homing[1] ? 2 : !busy && !swaying && off <= bearable() + 0.005 * size && !swings[0] && !swings[1] && speed < (free ? 0.35 : 0.1) * size ? quiet + 1 : 0;
		if (quiet >= 2) {
			calm = true;
			still = ease = 0;
			homeX = free ? cx : rx;
			homeZ = free ? cz : rz;
			homeY = free ? level : ry;
			if (free) {
				// on the level its feet are on, a little to one side if an edge is in the way
				double ox1 = Figure.HIP * px * yawCos(), oz1 = Figure.HIP * px * yawSin();
				double ground = Math.abs(fy[0] - fy[1]) < 0.03 ? fy[0] : level;
				search:
				for (int ring = 0; ring < 6; ring++) {
					for (int n = 0; n < (ring == 0 ? 1 : 8); n++) {
						double w = n * Math.PI / 4.0, x = cx + ring * 0.09 * size * Quat.cos(w), z = cz + ring * 0.09 * size * Quat.sin(w);
						if (feet.roomy(x - ox1, z - oz1, ground) && feet.roomy(x + ox1, z + oz1, ground)) {
							homeX = x;
							homeZ = z;
							homeY = ground;
							break search;
						}
					}
				}
			}
		}
	}

	private void rested() {
		resting = true;
		calm = false;
		if (free) {
			rx = homeX;
			ry = homeY;
			rz = homeZ;
		}
		state = State.STEADY;
		effort = 0.0;
		shiftX = shiftZ = 0.0;
	}

	/** Puts down how it stands at the end of this tick. */
	private void write() {
		if (!free) {
			now.x = toX;
			now.y = toY;
			now.z = toZ;
			now.yaw = toYaw;
		} else {
			now.x = cx;
			now.y = hipY - leg + crouch;
			now.z = cz;
			now.yaw = yaw;
			if (!resting) {
				rx = now.x;
				ry = now.y;
				rz = now.z;
			}
		}
		if (resting) {
			double kx = rx, ky = ry, kz = rz;
			if (!free) {
				rx = toX;
				ry = toY;
				rz = toZ;
			}
			restful();
			rx = kx;
			ry = ky;
			rz = kz;
			now.set(rest);
			return;
		}
		now.hipX = hipX;
		now.hipY = hipY;
		now.hipZ = hipZ;
		System.arraycopy(upper.is, 0, now.turns, 0, 16);
		now.elbow[0] = upper.isElbow[0];
		now.elbow[1] = upper.isElbow[1];
		for (int i = 0; i < 2; i++) {
			now.footX[i] = fx[i];
			now.footY[i] = fy[i];
			now.footZ[i] = fz[i];
			now.footYaw[i] = fyaw[i];
			now.planted[i] = !swings[i];
		}
		if (ease <= 0) {
			fromWalls();
			if (fade > 0) {
				fadeOut(1.0 / (FADE + 1 - fade));
			} else {
				steadyLegs();
			}
		}
		if (ease > 0) {
			// the last of it: everything runs out together, the knees straightening at an even rate
			double x = rx, y = ry, z = rz;
			rx = now.x;
			ry = free ? homeY : now.y;
			rz = now.z;
			restful();
			rx = x;
			ry = y;
			rz = z;
			double t = Math.min(1.0, (double) ease / (EASE + 1)), left = 1.0 - t, was = left + 1.0 / (EASE + 1);
			double k = 1.0 - left / was, sunk = 1.0 - left * left / (was * was);
			easeIn(k, sunk);
			// (what it stood off a wall is in last tick's picture already)
			offX = offZ = 0.0;
			fromWalls();
			steadyLegs();
		}
	}

	/** How far the hips are drawn off from a wall that an arm, a shoulder or the head would otherwise be in, blocks. */
	private double offX, offZ;

	private void fromWalls() {
		offX *= 0.75;
		offZ *= 0.75;
		now.hipX += offX;
		now.hipZ += offZ;
		if (state == State.FALLING) {
			return;
		}
		double r = Math.toRadians(now.yaw), c = Math.abs(Quat.cos(r)), s = Math.abs(Quat.sin(r)), wide = 1.1 * size, low = now.hipY - 0.1 * size;
		// (the game stands a body so near that its arms are in the wall even at rest: no further in than that)
		double ownX = (8.0 * c + 2.0 * s) * px, ownZ = (8.0 * s + 2.0 * c) * px;
		for (int round = 0; round < 2 && feet.highest() >= low; round++) {
			boolean placed = false;
			double left = 0.0, right = 0.0, back = 0.0, front = 0.0;
			for (int n = 0; n < feet.count(); n++) {
				double x0 = feet.get(n, 0), y0 = feet.get(n, 1), z0 = feet.get(n, 2), x1 = feet.get(n, 3), y1 = feet.get(n, 4), z1 = feet.get(n, 5);
				if (y1 < low || y0 > low + 2.0 * size || x0 > now.x + wide || x1 < now.x - wide || z0 > now.z + wide || z1 < now.z - wide) {
					continue;
				}
				if (!placed) {
					placed = true;
					now.hips(px);
					now.upper();
				}
				for (int k = 0; k < 48; k++) {
					now.corner(k, px, v);
					if (v[0] <= x0 || v[0] >= x1 || v[1] <= y0 || v[1] >= y1 - 0.01 || v[2] <= z0 || v[2] >= z1) {
						continue;
					}
					// out by the nearest side the body is on
					double e = now.x <= x0 ? v[0] - x0 : 9.0, w = now.x >= x1 ? x1 - v[0] : 9.0, f = now.z <= z0 ? v[2] - z0 : 9.0, b = now.z >= z1 ? z1 - v[2] : 9.0;
					double least = Math.min(Math.min(e, w), Math.min(f, b));
					if (least > 8.0) {
						continue;
					}
					if (least == e) {
						right = Math.max(right, e - Math.max(0.0, ownX - (x0 - now.x)));
					} else if (least == w) {
						left = Math.max(left, w - Math.max(0.0, ownX - (now.x - x1)));
					} else if (least == f) {
						front = Math.max(front, f - Math.max(0.0, ownZ - (z0 - now.z)));
					} else {
						back = Math.max(back, b - Math.max(0.0, ownZ - (now.z - z1)));
					}
				}
			}
			double most = 2.0 * px, dx = clamp(left - right, -most, most), dz = clamp(back - front, -most, most);
			if (dx == 0.0 && dz == 0.0) {
				break;
			}
			offX += dx;
			offZ += dz;
			now.hipX += dx;
			now.hipZ += dz;
		}
	}

	/** Each thigh's turn and knee's bend as last drawn, the way from its hip to its sole (a unit) and its sole's tip. */
	private final double[] legWas = new double[8], kneeWas = new double[2], wayWas = new double[6], liftWas = new double[2];
	/** The most a thigh turns, and a knee bends, from one tick's picture to the next. */
	private static final double THIGH = Math.toRadians(27.0), KNEE = Math.toRadians(27.0);
	/** The most a knee's own pace changes, from folding to straightening or back, in a tick; and how each went in the last. */
	private static final double TURNS = Math.toRadians(36.0);
	private final double[] kneeGoes = new double[2];
	/** How much more of all that a leg does as it walks. */
	private static final double STRIDES = 1.2;
	/** The most a knee folds. */
	private static final double FOLDED = Math.toRadians(126.0);
	/** The most the hips come down, and up, in a tick, pixels, but for a fall or a leap. */
	private static final double SINKS = 1.3, RISES = 1.7;
	/** How high over the ground a foot on its way is drawn, pixels; less while the other isn't down either, or it would seem to float. */
	private static final double CLEARS = 2.4, NEAR = 1.9, SWUNG = 1.3;
	/** Where knee and hip can't lift it in time the whole body rises, so that its sole is this high, pixels; and how fast that lift is let go again, pixels a tick. */
	private static final double LIFTS = 0.7, EASES = 0.45, SETTLES = 0.5;
	/** How high each foot was lifted so last tick, and is in this one, blocks. */
	private final double[] held = new double[2], holds = new double[2];
	/** Legs drawn through each other by less than this (pixels) only brush: as they stand, they share two tenths. */
	private static final double BRUSH = 0.35;

	private void keepLegs(Figure f) {
		System.arraycopy(f.leg, 0, legWas, 0, 8);
		System.arraycopy(halves, 0, halvesWas, 0, 16);
		for (int i = 0; i < 2; i++) {
			Quat.copy(f.leg, i * 4, halves, i * 8);
			Quat.copy(f.shin, i * 4, halves, i * 8 + 4);
			went[i * 2] = between(halves, i * 8, halvesWas, i * 8);
			went[i * 2 + 1] = between(halves, i * 8 + 4, halvesWas, i * 8 + 4);
			kneeGoes[i] = f.knee[i] - kneeWas[i];
			kneeWas[i] = f.knee[i];
			liftWas[i] = f.lift[i];
			int o = i * 3;
			double dx = f.sole[o] - f.root[o], dy = f.sole[o + 1] - f.root[o + 1], dz = f.sole[o + 2] - f.root[o + 2], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			wayWas[o] = dx / d;
			wayWas[o + 1] = dy / d;
			wayWas[o + 2] = dz / d;
		}
	}

	/** How much too fast leg {@code i} of the picture just worked out moves: over 1 is too fast, and anything less than that just fast enough. */
	private double rushes(int i) {
		int o = i * 4;
		if (Math.abs(now.knee[i] - kneeWas[i]) <= KNEE && alike(now.leg, o, halves, i * 8) >= SLIGHT && alike(now.shin, o, halves, i * 8 + 4) >= SLIGHT) {
			// (nearly always: no angle has to be worked out for that)
			double back = (now.knee[i] - kneeWas[i]) * -Math.signum(kneeGoes[i]);
			return limping ? back / Math.max(1.0E-3, TURNS * STRIDES - Math.abs(kneeGoes[i])) : ease > 0 || fade > 0 ? 0.0 : back / Math.max(1.0E-3, TURNS - Math.abs(kneeGoes[i]));
		}
		double dot = Math.abs(now.leg[o] * legWas[o] + now.leg[o + 1] * legWas[o + 1] + now.leg[o + 2] * legWas[o + 2] + now.leg[o + 3] * legWas[o + 3]);
		double fast = Math.max(2.0 * StrictMath.acos(Math.min(1.0, dot)) / THIGH, Math.abs(now.knee[i] - kneeWas[i]) / KNEE);
		if (limping) {
			// (walking, a leg swings all the time: it's in motion already)
			return Math.max(Math.max(fast / STRIDES, starts(i)), (now.knee[i] - kneeWas[i]) * -Math.signum(kneeGoes[i]) / Math.max(1.0E-3, TURNS * STRIDES - Math.abs(kneeGoes[i])));
		}
		fast = Math.max(fast, starts(i));
		// nor does a knee that was folding straighten the next moment, or the other way about
		return ease > 0 || fade > 0 ? fast : Math.max(fast, (now.knee[i] - kneeWas[i]) * -Math.signum(kneeGoes[i]) / Math.max(1.0E-3, TURNS - Math.abs(kneeGoes[i])));
	}

	/** Each thigh's and shin's turn in the last picture and the one before it, and how far (radians) it went between the two. */
	private final double[] halves = new double[16], halvesWas = new double[16], went = new double[4];
	/** A half of a leg that hung still turns no further than this in its first tick, and then this many times as far again in the next. */
	private static final double STARTS = Math.toRadians(13.0), QUICKENS = 2.2;
	/** Half a leg that turned by less than {@link #STARTS} has neither rushed nor set off too suddenly: the cosine of half that. */
	private static final double SLIGHT = Quat.cos(STARTS * 0.5);
	/** Having gone one way by more than that, it goes no further back than this in the next tick. */
	private static final double BACK = Math.toRadians(14.0);

	private static double between(double[] p, int i, double[] q, int j) {
		return 2.0 * StrictMath.acos(Math.min(1.0, alike(p, i, q, j)));
	}

	/** The cosine of half the angle between two turns. */
	private static double alike(double[] p, int i, double[] q, int j) {
		return Math.abs(p[i] * q[j] + p[i + 1] * q[j + 1] + p[i + 2] * q[j + 2] + p[i + 3] * q[j + 3]);
	}

	/** How much too suddenly the thigh or the shin of leg {@code i} sets off, or turns back: over 1 is too suddenly. */
	private double starts(int i) {
		double worst = 0.0;
		Quat.copy(now.leg, i * 4, half4, 0);
		Quat.copy(now.shin, i * 4, half4, 4);
		for (int h = 0; h < 2; h++) {
			int n = i * 2 + h;
			double turn = between(half4, h * 4, halves, n * 4), was = went[n], most = STARTS + QUICKENS * was;
			if (was > BACK && turn > 1.0E-3) {
				double both = between(half4, h * 4, halvesWas, n * 4);
				if (both * both < turn * turn + was * was - turn * was) {
					most = BACK;
				}
			}
			worst = Math.max(worst, turn / most);
		}
		return worst;
	}

	private final double[] half4 = new double[8];

	/**
	 * The last word on the legs, in the picture itself: none turns or folds faster than a leg does, and none goes through
	 * the other. A leg kept back is somewhere on the way from how it hung last tick to how it was to be, and hanging just as
	 * it did is always slow enough; what it then lacks of room over the ground, the hips come down less. So a jolt is taken
	 * up by knee, hip and height together. The feet's heights
	 * are taken as those of their soles' edges, and left as those of their middles.
	 */
	private void steadyLegs() {
		double wanted = now.hipY, lifted = 0.0;
		if (state != State.FALLING) {
			// (the ground itself may go up or down under it, when the game moves it)
			double ground = free ? 0.0 : now.y - was.y, drop = Math.max(lands > 0 ? 3.0 : SINKS, airborne ? -hipVy * TICK * 1.1 / px : 0.0);
			now.hipY = clamp(now.hipY, was.hipY + Math.min(0.0, ground) - drop * px, was.hipY + Math.max(0.0, ground) + Math.max(RISES * px, airborne ? hipVy * TICK * 1.1 : 0.0));
			double down = was.hipY + Math.min(0.0, ground) - Math.max(SETTLES * px, clears - CARRIES * px);
			if (Math.max(held[0], held[1]) > 0.0 && lands <= 0 && now.hipY < down) {
				// carried over the ground it comes down in one piece, not step by step
				lifted = down - now.hipY;
				now.hipY = down;
			}
		}
		for (int i = 0; i < 2; i++) {
			aimX[i] = now.footX[i];
			aimY[i] = now.footY[i];
			aimZ[i] = now.footZ[i];
			bears[i] = now.planted[i];
			if (!bears[i] && state != State.FALLING && ease <= 0 && fade <= 0) {
				if (low[i] && !rushed() && hastens() < 2.0) {
					// it's picked up before it goes anywhere
					double gx = aimX[i] - was.footX[i], gz = aimZ[i] - was.footZ[i], go = Math.sqrt(gx * gx + gz * gz), k = Math.min(1.0, 0.8 * px / Math.max(1.0E-9, go));
					aimX[i] = was.footX[i] + gx * k;
					aimZ[i] = was.footZ[i] + gz * k;
					if (k < 1.0) {
						double floor = feet.under(aimX[i], aimZ[i], now.hipY - 0.5 * leg);
						if (floor != Footholds.NONE) {
							aimY[i] = Math.max(aimY[i], floor + CLEARS * px);
						}
						continue;
					}
				}
				// one that's off the ground is seen to be: it doesn't scrape along it
				double dx = aimX[i] - was.footX[i], dz = aimZ[i] - was.footZ[i], far = Math.sqrt(dx * dx + dz * dz) / px;
				double floor = feet.under(aimX[i], aimZ[i], now.hipY - 0.5 * leg);
				if (floor != Footholds.NONE) {
					aimY[i] = Math.max(aimY[i], floor + (limping ? CLEARS + (SWUNG - CLEARS) * hastens() : now.planted[1 - i] ? CLEARS : NEAR) * Math.max(clamp(far * 0.8 - 0.3, 0, 1), rises(i)) * px);
				}
			}
		}
		now.apart = was.apart;
		double give = Math.max(0.0, was.apart - 0.25), lacks = 0.0;
		for (int round = 0; round < 7; round++) {
			now.hipY += lacks;
			now.hips(px);
			now.apart = give;
			for (int i = 0; i < 2; i++) {
				keptBack(i);
			}
			double deep = now.crossing();
			if (deep > BRUSH && give < Math.min(Figure.GIVES, was.apart + 0.45)) {
				give = now.apart = Math.min(Math.min(Figure.GIVES, was.apart + 0.45), give + (deep - 0.2) * 0.55);
				for (int i = 0; i < 2; i++) {
					keptBack(i);
				}
				deep = now.crossing();
			}
			for (int k = 0; k < 4 && deep > BRUSH; k++) {
				part(deep);
				deep = now.crossing();
			}
			if (deep > 2.0 * BRUSH) {
				// no way past each other in one tick: both wait part of the way back, as they hung clear of each other
				for (int i = 0; i < 2; i++) {
					int o = i * 3;
					double dx = now.sole[o] - now.root[o], dy = now.sole[o + 1] - now.root[o + 1], dz = now.sole[o + 2] - now.root[o + 2], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
					to[o] = dx / d;
					to[o + 1] = dy / d;
					to[o + 2] = dz / d;
					bent[i] = now.knee[i];
				}
				double best = 1.0, least = deep;
				for (int k = 1; k <= 5; k++) {
					double share = k == 5 ? best : 1.0 - 0.25 * k;
					for (int i = 0; i < 2; i++) {
						System.arraycopy(to, i * 3, way, 0, 3);
						hung(i, share, bent[i]);
						now.drawnFoot(i, px);
					}
					deep = now.crossing();
					if (deep < least - 0.05) {
						least = deep;
						best = share;
						if (deep < BRUSH) {
							break;
						}
					}
				}
			}
			lacks = 0.0;
			double needs = 0.0;
			for (int i = 0; i < 2; i++) {
				double floor = bears[i] ? aimY[i] : feet.under(now.footX[i], now.footZ[i], now.hipY - 0.5 * leg);
				// (one the leg can't keep on its spot is no longer borne on either)
				double torn = (now.footX[i] - aimX[i]) * (now.footX[i] - aimX[i]) + (now.footZ[i] - aimZ[i]) * (now.footZ[i] - aimZ[i]), over = 0.0;
				if (((skims[i] || torn > px * px) && jolted < 8 && lands <= 0 || lugs(i) || held[i] > 0.0 && !bears[i]) && state != State.FALLING && ease <= 0 && fade <= 0) {
					double dx = now.footX[i] - was.footX[i], dz = now.footZ[i] - was.footZ[i];
					// (and let down again bit by bit)
					over = lugs(i) ? CARRIES * px : Math.max((skims[i] || torn > px * px) && jolted < 8 && lands <= 0 ? LIFTS * clamp(Math.sqrt(dx * dx + dz * dz) / px * 1.5 - 0.5, 0, 1) * px : 0.0, held[i] - EASES * px);
					holds[i] = Math.max(0.0, over);
				} else {
					holds[i] = 0.0;
				}
				if (floor != Footholds.NONE) {
					double lack = floor - (now.footY[i] - now.lift[i] * px);
					needs = Math.max(needs, lack);
					lacks = Math.max(lacks, lack + over);
				}
			}
			lifted += lacks - needs;
			if (lacks < 0.03 * px) {
				break;
			}
		}
		// (what it's lifted by to clear its feet is in the picture alone: it doesn't push itself up off the ground by it)
		hipY += now.hipY - wanted - lifted;
		held[0] = holds[0];
		held[1] = holds[1];
		clears = 9.0;
		for (int i = 0; i < 2; i++) {
			double floor = feet.under(now.footX[i], now.footZ[i], now.hipY - 0.5 * leg), up = floor == Footholds.NONE ? 0.0 : now.footY[i] - now.lift[i] * px - floor;
			low[i] = up < SEEN * px;
			clears = Math.min(clears, up);
		}
		for (int i = 0; i < 2; i++) {
			double dx = now.footX[i] - aimX[i], dz = now.footZ[i] - aimZ[i], dy = now.footY[i] - now.lift[i] * px - aimY[i], out = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (!bears[i]) {
				if (ease <= 0 && fade <= 0) {
					fx[i] = now.footX[i];
					fy[i] = now.footY[i] - now.lift[i] * px;
					fz[i] = now.footZ[i];
				}
			} else if (out > 0.04 * px) {
				now.planted[i] = false;
				if (limping) {
					// (set down where the leg got to)
					fx[i] = now.footX[i];
					fz[i] = now.footZ[i];
				} else if (out > 1.2 * px && ease <= 0 && !swings[i] && !calm) {
					// pulled right off its spot: it goes on from where it's drawn
					step(i);
					skims[i] = true;
					fx[i] = now.footX[i];
					fy[i] = by[i] = sy[i] = now.footY[i] - now.lift[i] * px;
					fz[i] = now.footZ[i];
				}
			}
		}
		now.solve(px);
		// an arm up before the face keeps clear of it: down and out
		for (int i = 0; i < 2; i++) {
			for (int k = 0; k < 4; k++) {
				double deep = now.masking(i);
				if (deep < 0.25) {
					break;
				}
				now.elbow[i] = Math.min(0.0, now.elbow[i] + (deep - 0.1) / 6.0);
				Quat.turn((deep - 0.1) / 16.0, 0, (i == 0 ? -1.0 : 1.0) * (deep - 0.1) / 10.0, a, 0);
				Quat.mul(a, 0, now.turns, 8 + i * 4, b, 0);
				Quat.copy(b, 0, now.turns, 8 + i * 4);
				now.upper();
			}
		}
		// a hand hanging by a thigh that comes up goes out round it
		for (int i = 0; i < 2; i++) {
			for (int k = 0; k < 2; k++) {
				double deep = now.brushing(i);
				if (deep < 0.3) {
					break;
				}
				Quat.turn(0, 0, (i == 0 ? -1.0 : 1.0) * (deep - 0.1) / 6.5, a, 0);
				Quat.mul(a, 0, now.turns, 8 + i * 4, b, 0);
				Quat.copy(b, 0, now.turns, 8 + i * 4);
				now.upper();
			}
		}
		keepLegs(now);
		stance();
	}

	/** A foot less than this far off the ground (pixels) isn't seen to be off it; and how high one is carried that the body drags along. */
	private static final double SEEN = 1.25, CARRIES = 1.1;
	/** Whether each foot was drawn on the ground, or as good as, last tick. */
	private final boolean[] low = {true, true};
	/** How far off the ground the lower one was, blocks. */
	private double clears;

	/** Whether the game takes the body off faster than its feet can be picked up and put down one by one. */
	private boolean rushed() {
		double dx = toX - goX, dz = toZ - goZ;
		return !free && dx * dx + dz * dz > 9.0 * px * px;
	}

	/** How little time the game's walk leaves a limping body's feet, 0 to 1: with none to spare they're brought forward low, and as they're lifted. */
	private double hastens() {
		double dx = toX - goX, dz = toZ - goZ;
		return limping ? clamp(Math.sqrt(dx * dx + dz * dz) / px / 1.1 - 0.9, 0, 1) : 0.0;
	}

	/** Whether foot {@code i}, low over the ground, is taken over it by a body going that fast: then that leaves the ground with it. */
	private boolean lugs(int i) {
		double dx = now.footX[i] - was.footX[i], dz = now.footZ[i] - was.footZ[i];
		return (low[i] || held[i] > 0.0) && rushed() && !airborne && dx * dx + dz * dz > px * px;
	}

	/** How much of its full height a foot being set straight has by now (0 to 1): up at once, and down at the end. */
	private double rises(int i) {
		double s = through[i] / lasts[i], dx = tx[i] - was.footX[i], dz = tz[i] - was.footZ[i];
		return limping || !homing[i] || skims[i] || !swings[i] || s < 0.5 && dx * dx + dz * dz < px * px ? 0.0 : clamp(Math.min(s * 6.0, (1.0 - s) * 4.0), 0, 1);
	}

	private final double[] aimX = new double[2], aimY = new double[2], aimZ = new double[2], way = new double[3];
	private final boolean[] bears = new boolean[2];
	private final double[] to = new double[6], bent = new double[2];

	/** Draws leg {@code i} toward its foot's place, no faster than it may go. */
	private void keptBack(int i) {
		now.footX[i] = aimX[i];
		now.footZ[i] = aimZ[i];
		now.stand(i, aimY[i], liftWas[i], px);
		double rush = rushes(i);
		if (rush > 1.0 || now.knee[i] > FOLDED) {
			int o = i * 3;
			double dx = now.sole[o] - now.root[o], dy = now.sole[o + 1] - now.root[o + 1], dz = now.sole[o + 2] - now.root[o + 2], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			way[0] = dx / d;
			way[1] = dy / d;
			way[2] = dz / d;
			double bent = Math.min(now.knee[i], FOLDED), k = 1.0;
			for (int n = 0; n < 5 && (n == 0 || rush > 1.0); n++) {
				k *= n == 4 ? 0.0 : n == 0 && rush <= 1.0 ? 1.0 : Math.min(0.97, 0.995 / rush);
				hung(i, k, bent);
				rush = rushes(i);
			}
		}
		now.drawnFoot(i, px);
	}

	/** Leg {@code i} the share {@code k} of the way from how it hung last tick to the way in {@link #way}, bent by {@code bent}. */
	private void hung(int i, double k, double bent) {
		int o = i * 3;
		double x = wayWas[o] + (way[0] - wayWas[o]) * k, y = wayWas[o + 1] + (way[1] - wayWas[o + 1]) * k, z = wayWas[o + 2] + (way[2] - wayWas[o + 2]) * k;
		double l = Math.max(1.0E-6, Math.sqrt(x * x + y * y + z * z)), long_ = Figure.LEG * Quat.cos((kneeWas[i] + (bent - kneeWas[i]) * k) * 0.5) / l;
		now.sole[o] = now.root[o] + x * long_;
		now.sole[o + 1] = now.root[o + 1] + y * long_;
		now.sole[o + 2] = now.root[o + 2] + z * long_;
		now.drawnFoot(i, px);
		now.leg(i, px);
	}

	/** Moves the feet that are off the ground outward, each to its own side, by what the legs share. */
	private void part(double deep) {
		double share = bears[0] || bears[1] ? 1.15 : 0.6;
		for (int i = 0; i < 2; i++) {
			if (bears[i] && !bears[1 - i]) {
				continue;
			}
			if (bears[i]) {
				return;
			}
			// (swung out from the hip, its knee bent as it was)
			int o = i * 3;
			double dx = now.sole[o] - now.root[o], dy = now.sole[o + 1] - now.root[o + 1], dz = now.sole[o + 2] - now.root[o + 2], l = Math.sqrt(dx * dx + dy * dy + dz * dz);
			dx += (deep - 0.15) * share * (i == 0 ? -1.0 : 1.0);
			double c = l / Math.sqrt(dx * dx + dy * dy + dz * dz);
			way[0] = dx * c / l;
			way[1] = dy * c / l;
			way[2] = dz * c / l;
			double bent = now.knee[i], rush = 1.0;
			for (int n = 0; n < 3; n++) {
				hung(i, n == 0 ? 1.0 : Math.min(0.97, 1.0 / rush), bent);
				rush = rushes(i);
				if (rush <= 1.03) {
					break;
				}
			}
			now.drawnFoot(i, px);
		}
	}

	/**
	 * Giving way to the game's own walk, the picture goes to the standing pose meanwhile, so that there's no jump even for
	 * one drawing it without {@link #share}. What it's working out goes on as it was.
	 */
	private void fadeOut(double k) {
		double x = rx, y = ry, z = rz;
		rx = now.x;
		ry = now.y;
		rz = now.z;
		restful();
		rx = x;
		ry = y;
		rz = z;
		double on = 1.0 - k;
		now.hipX = now.x + (was.hipX - was.x) * on + (rest.hipX - rest.x) * k;
		now.hipY = now.y + (was.hipY - was.y) * on + (rest.hipY - rest.y) * k;
		now.hipZ = now.z + (was.hipZ - was.z) * on + (rest.hipZ - rest.z) * k;
		for (int i = 0; i < 16; i += 4) {
			Quat.lerp(was.turns, i, rest.turns, i, k, now.turns, i);
		}
		for (int i = 0; i < 2; i++) {
			now.elbow[i] = was.elbow[i] * on;
			now.footX[i] = now.x + (was.footX[i] - was.x) * on + (rest.footX[i] - rest.x) * k;
			now.footY[i] = now.y + (was.footY[i] - liftWas[i] * px - was.y) * on + 0.0 * k;
			now.footZ[i] = now.z + (was.footZ[i] - was.z) * on + (rest.footZ[i] - rest.z) * k;
			now.footYaw[i] = was.footYaw[i] + Figure.wrap(rest.footYaw[i] - was.footYaw[i]) * k;
			now.planted[i] = false;
		}
		steadyLegs();
	}

	/** Brings what is drawn the share {@code k} of the way from last tick's to rest. */
	private void easeIn(double k, double sunk) {
		now.hipX = was.hipX + (rest.hipX - was.hipX) * k;
		now.hipZ = was.hipZ + (rest.hipZ - was.hipZ) * k;
		now.hipY = was.hipY + (rest.hipY - was.hipY) * sunk;
		if (free) {
			now.x = was.x + (homeX - was.x) * k;
			now.y = was.y + (homeY - was.y) * k;
			now.z = was.z + (homeZ - was.z) * k;
		}
		for (int i = 0; i < 16; i += 4) {
			Quat.lerp(was.turns, i, rest.turns, i, k, now.turns, i);
		}
		now.elbow[0] = was.elbow[0] * (1.0 - k);
		now.elbow[1] = was.elbow[1] * (1.0 - k);
		hipX = now.hipX;
		hipY = now.hipY;
		hipZ = now.hipZ;
	}

	private void decide() {
		if (state == State.FALLING) {
			return;
		}
		if (resting) {
			state = State.STEADY;
		} else if (limping) {
			state = State.STEADY;
		} else if (leaning > 0) {
			state = State.LEANING;
		} else if (setting() && effort < 0.3) {
			state = State.BRACING;
		} else if (off > 0.0 && evenly <= 4 || reel > 0 || effort > 0.3 || (swings[0] || swings[1]) && !calm && walking < 3 && evenly <= 4) {
			state = State.CATCHING;
		} else {
			state = braced > 0 ? State.BRACING : State.STEADY;
		}
	}
}
