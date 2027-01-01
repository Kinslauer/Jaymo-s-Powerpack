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
	private static final double SWINGS = Math.toRadians(7.5), FOLDS = Math.toRadians(3.6);
	/** Landing faster than this, legs fold, blocks a second. */
	private static final double HARD_LANDING = 9.5;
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
	/** When each foot last came down (in steps of the solver), and how far its knee was folded last step. */
	private final int[] landed = {-1, -1};
	private final double[] fold = new double[2];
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
		calm = false;
		rx = cx = hipX = x;
		ry = level = y;
		rz = cz = hipZ = z;
		this.yaw = Figure.wrap(yaw);
		hipY = y + leg;
		vx = vz = hipVy = hipVx = hipVz = rvx = rvz = ox = oz = ovx = ovz = 0.0;
		effort = off = lost = unsteady = crouch = ex = ez = 0.0;
		reel = braced = leaning = meant = 0;
		jolted = 1000;
		fade = 0;
		shoveX = shoveY = shoveZ = shiftX = shiftZ = 0.0;
		face();
		for (int i = 0; i < 2; i++) {
			swings[i] = homing[i] = hold[i] = false;
			fx[i] = homeOf(i, x, z, true);
			fz[i] = homeOf(i, x, z, false);
			fy[i] = y;
			fyaw[i] = this.yaw;
		}
		skims[0] = skims[1] = false;
		stance();
		upper.reset(turn);
		upper.walls(null);
		restful();
		now.set(rest);
		was.set(rest);
	}

	/** How badly each leg is hurt, 0 to 1. A hurt leg gives under weight, steps slower and is stood on as little as can be. */
	public void hurt(float right, float left) {
		double r = clamp(right, 0, 1), l = clamp(left, 0, 1);
		if (r != hurt[0] || l != hurt[1]) {
			hurt[0] = r;
			hurt[1] = l;
			wake();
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
			dx = Quat.sin(Math.toRadians(yaw));
			dz = -Quat.cos(Math.toRadians(yaw));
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
	 * It sees a blow coming that will push it the way given: for {@code ticks} it widens its stance along that way, sinks
	 * and leans into it. A shove that lands meanwhile moves it less.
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

	/** One tick of following the game: where it is drawn at the end of this tick, and its body yaw in degrees. */
	public State tickFollowed(Ground ground, double x, double y, double z, float yaw) {
		free = false;
		double dx = x - rx, dy = y - ry, dz = z - rz, dyaw = Figure.wrap(yaw - this.yaw);
		if (dx * dx + dy * dy + dz * dz > 9.0 * size * size) {
			place(x, y, z, yaw);
			return state;
		}
		double nvx = dx / TICK, nvz = dz / TICK;
		double was = Math.sqrt(rvx * rvx + rvz * rvz), is = Math.sqrt(nvx * nvx + nvz * nvz);
		double ax = nvx - rvx, az = nvz - rvz, change = Math.sqrt(ax * ax + az * az);
		if (jolted > 4 && change > 2.2 * size && is > was) {
			// driven off all at once: a shove nobody told it of
			jolt(ax, az, 0.6);
			jolted = 0;
		}
		// how long it will go on at this rate: a body sliding to a stop is met where it will stop, not where it is
		double keep = was > 0.3 && is > 1.0E-3 ? is / was : 0.6;
		tau = keep >= 0.97 ? 0.6 : Math.min(0.6, TICK / -StrictMath.log(Math.max(0.05, keep)));
		if (jolted < 14) {
			tau = Math.min(tau, 0.16);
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
	 * again; but a followed body that has its balance back and is simply walking gives way to the game's walk over
	 * {@value #FADE} ticks, and then rests.
	 */
	public float share(float partial) {
		if (resting) {
			return 0.0F;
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
			age = 0;
			// planted where the standing pose has them
			for (int i = 0; i < 2; i++) {
				fx[i] = rest.footX[i];
				fy[i] = rest.footY[i];
				fz[i] = rest.footZ[i];
				fyaw[i] = rest.footYaw[i];
				swings[i] = homing[i] = false;
			}
			cx = hipX = rx;
			cz = hipZ = rz;
			hipY = rest.hipY;
			level = ry;
			vx = vz = hipVy = hipVx = hipVz = ox = oz = ovx = ovz = 0.0;
			crouch = ry + leg - hipY;
			effort = 0.0;
			face();
			skims[0] = skims[1] = false;
			stance();
			rest.solve(px);
			keepLegs(rest);
			upper.reset(turn);
		}
		calm = false;
		ease = 0;
		still = walking = fade = fussed = 0;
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
		double r = Math.toRadians(yaw), c = Quat.cos(r), s = Quat.sin(r), out = (i == 0 ? -1.0 : 1.0) * Figure.HIP * px;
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
			hipVy = Math.max(hipVy, -1.5 * size);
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
		double bent = clamp(w[1], half[i] - FOLDS, half[i] + FOLDS);
		boolean far = angle > SWINGS;
		if (!swings[i] && landed[i] == clock && late[i] > 6 || !swings[i] && !far || swings[i] && !far && bent == w[1]) {
			System.arraycopy(v, 0, legAt, o, 3);
			half[i] = w[1];
			return;
		}
		if (far) {
			double n = Math.max(1.0E-9, Quat.sin(angle)), k0 = Quat.sin(angle - SWINGS) / n, k1 = Quat.sin(SWINGS) / n, l = 0.0;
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
		double r = Math.toRadians(yaw), c = Quat.cos(r), s = Quat.sin(r), out = (i == 0 ? -1.0 : 1.0) * Figure.HIP * px;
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

	private void face() {
		Quat.turn(0.0, -Math.toRadians(yaw), 0.0, turn, 0);
	}

	/** A foot's own place under a body standing at ({@code x}, {@code z}). */
	private double homeOf(int i, double x, double z, boolean wantX) {
		double s = (i == 0 ? -1.0 : 1.0) * Figure.HIP * px, r = Math.toRadians(yaw);
		// a hurt leg rests a little out in front with its knee bent
		double f = hurt[i] > 0.05 ? 1.2 * hurt[i] * px : 0.0;
		return wantX ? x + s * Quat.cos(r) - f * Quat.sin(r) : z + s * Quat.sin(r) + f * Quat.cos(r);
	}

	/** Standing at rest where it is: the vanilla pose, or one off a hurt leg. */
	private void restful() {
		rest.x = rx;
		rest.y = ry;
		rest.z = rz;
		rest.yaw = yaw;
		double lean = (hurt[1] - hurt[0]) * 0.7 * px, r = Math.toRadians(yaw);
		// (body +x is its left: off a hurt left leg it goes right)
		rest.hipX = rx - lean * Quat.cos(r);
		rest.hipZ = rz - lean * Quat.sin(r);
		rest.hipY = ry + leg - 0.25 * px * Math.max(hurt[0], hurt[1]);
		for (int i = 0; i < 16; i++) {
			rest.turns[i] = i % 4 == 3 ? 1.0 : 0.0;
		}
		if (hurt[0] != hurt[1]) {
			Quat.turn(0.06 * Math.max(hurt[0], hurt[1]), 0.0, (hurt[1] - hurt[0]) * 0.05, rest.turns, 0);
		}
		for (int i = 0; i < 2; i++) {
			rest.elbow[i] = 0.0;
			rest.footX[i] = homeOf(i, rx, rz, true);
			rest.footZ[i] = homeOf(i, rx, rz, false);
			rest.footY[i] = ry;
			rest.footYaw[i] = yaw;
			rest.planted[i] = true;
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
			if (swings[i] && !homing[i] && through[i] < 0.6 * lasts[i] && state != State.FALLING) {
				aim(i, lasts[i] - through[i]);
			}
		}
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
		nextLurch = 5 + (int) (roll() * 4.0);
		double left = Math.sqrt((double) reel / reelOf), hard = reelHard * left * (0.75 + 0.4 * roll());
		// mostly on along the way it was knocked, sometimes swaying back
		double turn = (roll() - 0.5) * 2.6 + (roll() < 0.35 ? Math.PI : 0.0), c = Quat.cos(turn), s = Quat.sin(turn);
		double dx = reelX * c - reelZ * s, dz = reelX * s + reelZ * c;
		if (free) {
			vx += dx * hard * 1.9 * size;
			vz += dz * hard * 1.9 * size;
		} else {
			// (out from its place, or back over it if it has swayed far)
			double k = (ox * dx + oz * dz) > 0.08 * size ? -1.0 : 1.0;
			dx *= k;
			dz *= k;
			ovx += dx * hard * 2.3 * size;
			ovz += dz * hard * 2.3 * size;
		}
		swayX = dx * hard * 0.32;
		swayZ = dz * hard * 0.32;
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
		// (the hips go with the weight at once, and only the counter-lean's share of it is eased in)
		shiftX += (hX - cx - shiftX) * follow;
		shiftZ += (hZ - cz - shiftZ) * follow;
		hipX = cx + shiftX;
		hipZ = cz + shiftZ;
		hipVx = (hipX - oldX) / STEP;
		hipVz = (hipZ - oldZ) / STEP;
		judge(p0, p1);
		if (state != State.FALLING && !calm) {
			choose();
		}
		for (int i = 0; i < 2; i++) {
			if (swings[i]) {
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
			fold[i] = 2.0 * StrictMath.acos(Math.min(1.0, d / leg));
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

	/** A wall stops the middle of it half its width off, as the game's own box does. */
	private void bump() {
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

	/** Works out how far off its feet the weight is going. */
	private void judge(boolean p0, boolean p1) {
		airborne = !p0 && !p1 && !skims[0] && !skims[1];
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
		if (walking > 3 && reel <= 0) {
			u *= 0.2;
		}
		effort += (u - effort) * (u > effort ? 1.0 - 1.0 / (1.0 + STEP / 0.03) : 1.0 - 1.0 / (1.0 + STEP / 0.28));
		double k = 1.0 - 1.0 / (1.0 + STEP / 0.07);
		sx += (ex - sx) * k;
		sz += (ez - sz) * k;
		if (mayFall && state != State.FALLING) {
			double past = airborne ? off - 0.1 * size : off;
			boolean clings = meant > 0 && Math.sqrt(vx * vx + vz * vz) < CLINGS * size;
			lost = past > LOST * (clings ? 2.0 : 1.0) * size ? lost + STEP : Math.max(0.0, lost - STEP * 0.5);
			v[0] = 0.0;
			v[1] = 1.0;
			v[2] = 0.0;
			Quat.rotate(upper.is, 0, v, 0);
			boolean folded = airborne && free && hipY < Math.min(level, feet.under(hipX, hipZ, hipY)) + 0.45 * leg;
			boolean thrown = airborne && free && !clings && Math.sqrt(vx * vx + vz * vz) / kappa > THROWN * size;
			if (thrown || lost > LOST_FOR || v[1] < 0.5 || folded) {
				fall();
			}
		}
	}

	private void fall() {
		state = State.FALLING;
		reel = braced = 0;
		hold[0] = hold[1] = false;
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
		boolean bracing = braced > 0 && off <= 0.0;
		if (off > bearable() && unsteady >= wait) {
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
			// one foot back along the way the blow will push
			double along = (fx[0] - fx[1]) * braceX + (fz[0] - fz[1]) * braceZ;
			if (Math.abs(along) < 0.3 * size && jolted > 6) {
				step(pick(braceX, braceZ));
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
		double r = Math.toRadians(yaw), lx = Quat.cos(r), lz = Quat.sin(r);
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
			hurry = Math.max(hurry, 0.4);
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
		boolean bracing = braced > 0 && off <= 0.0;
		if (bracing) {
			wx = braceX;
			wz = braceZ;
			d = 0.34 * size;
		} else if (off > 0.0) {
			d += PAST * size;
		}
		double reach = REACH * size * (1.0 - 0.3 * hurt[i]);
		d = Math.min(d, reach);
		double r = Math.toRadians(yaw), lx = Quat.cos(r), lz = Quat.sin(r), s = i == 0 ? -1.0 : 1.0;
		double wide = (Figure.HIP + 0.5 + 1.3 * Math.max(effort, bracing ? 0.8 : 0.0)) * px;
		double px1 = x + wx * d + lx * s * wide, pz1 = z + wz * d + lz * s * wide;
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
		if (feet.search(px1, pz1, wx, wz, from, 0.62 * size, x, z, reach + 0.04 * size, ox1, oz1, lx * s, lz * s)) {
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
		if (!free && Math.abs(ty[i] - ry) > 0.3 * size) {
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
		double turned = Math.toRadians(yaw), out = (i == 0 ? -1.0 : 1.0) * Figure.HIP * px;
		double legX = tx[i] - hipX - out * Quat.cos(turned), legZ = tz[i] - hipZ - out * Quat.sin(turned);
		double reached = hipY - ty[i], flat2 = legX * legX + legZ * legZ;
		// up early and down late, so a step's edge is cleared either way
		double up = smooth(Math.min(1.0, ty[i] > sy[i] ? s1 * 1.9 : Math.max(0.0, s1 * 1.9 - 0.9)));
		double y = sy[i] + (ty[i] - sy[i]) * up + arc[i] * 4.0 * s1 * (1.0 - s1);
		if (s1 < 1.0) {
			double floor = feet.clear(fx[i], fz[i], Math.max(sy[i], ty[i]) + 0.05);
			// (a leg folded right up under the hips looks like a hop on the spot)
			double away2 = (fx[i] - hipX) * (fx[i] - hipX) + (fz[i] - hipZ) * (fz[i] - hipZ);
			// and no knee folds all at once
			hop(i, s1);
			double least = Math.max(0.75, Quat.cos(Math.min(fold[i] + FOLD, Math.PI) * 0.5)) * leg;
			double most = hipY - Math.sqrt(Math.max(0.0, least * least - away2));
			fy[i] = Math.max(Math.min(y, most), floor);
			return;
		}
		boolean lands = ty[i] > level - 2.0 && (homing[i] || Math.sqrt(flat2 + reached * reached) <= leg * 1.01);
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

	/** Up a step too high for one leg to lift it: it springs off the other as the foot comes over the edge. */
	private void hop(int i, double s) {
		int o = 1 - i;
		if (!free || calm || swings[o] || s < 0.2 || s > 0.8 || ty[i] - fy[o] < 0.3 * size) {
			return;
		}
		double t = Math.max(0.07, lasts[i] - through[i]);
		hipVy = Math.max(hipVy, (ty[i] + 0.9 * leg - hipY) / t + 0.5 * GRAVITY * t);
		step(o);
	}

	/** Keeps foot {@code i} on its own side of the other as it goes by, {@code pixels} from it. */
	private void beside(int i, double pixels) {
		int o = 1 - i;
		double r = Math.toRadians(yaw), s = i == 0 ? -1.0 : 1.0, lx = Quat.cos(r) * s, lz = Quat.sin(r) * s;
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
		double sink = calm ? 0.35 * Math.max(0.0, 1.0 - still / 6.0) : 0.15 + 0.9 * effort;
		if (braced > 0) {
			sink += 1.1 * braceBy;
		}
		if (reel > 0) {
			sink += 0.5 * reelHard;
		}
		for (int i = 0; i < 2; i++) {
			if (!swings[i] && swings[1 - i]) {
				// a hurt leg gives when it has to bear it all
				sink += 1.6 * hurt[i];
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
			} else if (ty[i] > level - 0.7 * size) {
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
		double c = Quat.cos(Math.toRadians(yaw)), s = Quat.sin(Math.toRadians(yaw));
		// the way it's going over, in body space: x to its left, z to its front
		double bx = (sx * c + sz * s) / size, bz = (-sx * s + sz * c) / size, d = Math.sqrt(bx * bx + bz * bz);
		double k = d > 1.0E-6 ? Math.min(1.0, d / 0.3) / d : 0.0;
		bx *= k;
		bz *= k;
		double u = calm ? effort * 0.5 : effort, loose = reel > 0 ? reelHard : 0.0;
		// lean: against the fall; a wall at its back or a hand on one lets it stay up
		double lx = -bx * 0.30 * u, lz = -bz * (bz < 0.0 ? 0.42 : 0.24) * u + 0.10 * u;
		lx += (swayX * c + swayZ * s);
		lz += (-swayX * s + swayZ * c) + 0.10 * loose;
		if (braced > 0) {
			double qx = braceX * c + braceZ * s, qz = -braceX * s + braceZ * c;
			lx -= qx * 0.20 * braceBy;
			lz -= qz * 0.24 * braceBy;
		}
		for (int i = 0; i < 2; i++) {
			if (!swings[i] && hurt[i] > 0.0) {
				// over the hurt leg as it's stood on, as a limp goes
				lx += (i == 0 ? -1.0 : 1.0) * 0.10 * hurt[i] * (swings[1 - i] ? 1.0 : 0.0);
			}
		}
		double twist = swayTwist;
		for (int i = 0; i < 2; i++) {
			if (swings[i] && !homing[i]) {
				// the shoulders turn against the stepping leg
				double ahead = (-(tx[i] - hipX) * s + (tz[i] - hipZ) * c) / size;
				twist += (i == 0 ? 1.0 : -1.0) * -0.35 * ahead;
			}
		}
		twist = clamp(twist, -0.35, 0.35);
		double e = 1.0 - easing();
		// a lean toward +x is a turn about -z, one toward +z about +x
		Quat.turn(clamp(lz, -0.35, 0.6) * e, twist * e, -clamp(lx, -0.38, 0.38) * e, upper.want, 0);
		if (ease > 0 && hurt[0] != hurt[1]) {
			Quat.copy(rest.turns, 0, a, 0);
			Quat.lerp(upper.want, 0, a, 0, easing(), upper.want, 0);
		}
		upper.trunkHertz = calm ? 1.9 : 2.5 - 0.5 * loose;
		upper.armHertz = calm ? 1.7 : 2.3 - 0.5 * loose;
		// the eyes stay level: the head takes back most of what the trunk does
		Quat.vector(upper.is, 0, v, 0);
		double keep = loose > 0.0 ? 0.35 : 0.62;
		Quat.turn(clamp(-v[0] * keep + 0.16 * loose, -0.5, 0.5) * e, clamp(-v[1] * 0.7, -0.5, 0.5) * e, clamp(-v[2] * keep, -0.36, 0.36) * e, upper.want, 4);
		for (int i = 0; i < 2; i++) {
			double side = i == 0 ? -1.0 : 1.0, heavy = 1.0 / (1.0 + 0.12 * loads[i]);
			// high on the side it's falling away from, out to both, forward against a fall back and back against one forward
			double away = -bx * side;
			double l = luck[i] - 0.5, wave = Quat.sin(age * TICK * 11.0 + luck[i] * 6.3) * 0.22 * u;
			double out = (0.10 + u * (0.62 + 0.45 * away + 0.5 * l) + 0.18 * loose) * heavy + Math.abs(wave) * 0.5;
			double fwd = (u * (bz < 0.0 ? -bz * 0.95 : -bz * 0.45) + 0.12 * u + l * 0.5 * u) * heavy + wave * 0.6;
			double bent = 0.16 + u * (0.45 + 0.5 * (1.0 - luck[i])) + 0.25 * loose * luck[i];
			if (braced > 0) {
				out += 0.16 * braceBy;
				fwd += 0.55 * braceBy;
				bent += 0.75 * braceBy;
			}
			// no further than there's room for between it and a wall
			double most = StrictMath.asin(clamp((beside[i] - 2.0 * px) / (10.0 * px), 0.0, 1.0)), front = StrictMath.asin(clamp((ahead - 2.0 * px) / (10.0 * px), 0.0, 1.0));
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
		upper.walls(near ? feet : null);
		beside[0] = beside[1] = ahead = 2.0 * size;
		if (!near || state == State.FALLING) {
			hold[0] = hold[1] = false;
			return;
		}
		double faceX = -Quat.sin(Math.toRadians(yaw)), faceZ = Quat.cos(Math.toRadians(yaw));
		for (int i = 0; i < 2; i++) {
			double side = i == 0 ? -1.0 : 1.0, shX = hipX + side * 6.0 * px * faceZ, shZ = hipZ - side * 6.0 * px * faceX;
			beside[i] = feet.wall(shX, shZ, side * faceZ, -side * faceX, low, high, size);
			ahead = Math.min(ahead, feet.wall(shX, shZ, faceX, faceZ, low, high, size));
		}
		double sp = Math.sqrt(vx * vx + vz * vz), wx = nx, wz = nz;
		boolean wants = off > 0.02 * size || sp > 1.5 * size || reel > 0;
		double c = Quat.cos(Math.toRadians(yaw)), s = Quat.sin(Math.toRadians(yaw));
		double arm = (Figure.ELBOW + Figure.HAND) * px;
		if (wants && !hold[0] && !hold[1]) {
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
		boolean busy = reel > 0 || braced > 0 || leaning > 0 || jolted < 6;
		if (!free && !busy && speed > 0.35 * size && off < 0.3 * size) {
			// simply walking: the game's walk can have it back
			walking++;
			if (walking > 5 && effort < 0.25 && ++fade > FADE) {
				rested();
				return;
			}
		} else {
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
				double far = 1.0E-7;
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
					lasts[go] = (0.20 + 0.14 * Math.min(1.0, far / (0.4 * size))) * (1.0 + 0.4 * hurt[go]) * Math.sqrt(size);
					arc[go] = (0.03 + 0.10 * Math.min(1.0, far / (0.5 * size))) * size;
				} else if (++still > 3) {
					if (++ease >= EASE + 1) {
						rested();
					}
				}
			}
			return;
		}
		quiet = !busy && !swaying && off <= bearable() + 0.005 * size && !swings[0] && !swings[1] && speed < (free ? 0.35 : 0.1) * size ? quiet + 1 : 0;
		if (quiet >= 3) {
			calm = true;
			still = ease = 0;
			homeX = free ? cx : rx;
			homeZ = free ? cz : rz;
			homeY = free ? level : ry;
			if (free) {
				// stand where the game would have it stand: on the highest thing under its box
				double half = build.width() * 0.5, h = Footholds.NONE;
				for (int i = 0; i < 9; i++) {
					h = Math.max(h, feet.under(homeX + (i % 3 - 1) * half * 0.98, homeZ + (i / 3 - 1) * half * 0.98, level + 0.62 * size));
				}
				double k = Math.toRadians(yaw), ox1 = Figure.HIP * px * Quat.cos(k), oz1 = Figure.HIP * px * Quat.sin(k);
				boolean clear = feet.clear(homeX - ox1, homeZ - oz1, level + 0.62 * size) < level + 0.03
					&& feet.clear(homeX + ox1, homeZ + oz1, level + 0.62 * size) < level + 0.03 && Math.abs(fy[0] - fy[1]) < 0.03;
				// (or where its feet are, if there's room for them there)
				homeY = h == Footholds.NONE || clear ? level : h;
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
		if (ease <= 0 && state != State.FALLING) {
			steadyLegs();
			if (fade > 0) {
				fadeOut(1.0 / (FADE + 1 - fade));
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
		}
	}

	/** Each thigh's turn and knee's bend as last drawn. */
	private final double[] legWas = new double[8], kneeWas = new double[2];
	/** The most a thigh turns, and a knee bends, from one tick's picture to the next. */
	private static final double THIGH = Math.toRadians(33.0), KNEE = Math.toRadians(33.0);

	private void keepLegs(Figure f) {
		System.arraycopy(f.leg, 0, legWas, 0, 8);
		kneeWas[0] = f.knee[0];
		kneeWas[1] = f.knee[1];
	}

	/** How much too fast leg {@code i} of the picture just worked out moves: over 1 is too fast. */
	private double rushes(int i) {
		int o = i * 4;
		double dot = Math.abs(now.leg[o] * legWas[o] + now.leg[o + 1] * legWas[o + 1] + now.leg[o + 2] * legWas[o + 2] + now.leg[o + 3] * legWas[o + 3]);
		return Math.max(2.0 * StrictMath.acos(Math.min(1.0, dot)) / THIGH, Math.abs(now.knee[i] - kneeWas[i]) / KNEE);
	}

	/**
	 * The last word on how fast the legs go, taken from the picture itself (where hips come down to a planted foot and a
	 * sole stands on its edge, a knee folds more than its foot moved): a foot in the air is kept back, hung from the hips
	 * nearer to how it hung last tick.
	 */
	private void steadyLegs() {
		now.solve(px);
		double gone = Math.sqrt((now.hipX - was.hipX) * (now.hipX - was.hipX) + (now.hipZ - was.hipZ) * (now.hipZ - was.hipZ));
		// (twice over, as the hips coming down to one foot fold the other leg)
		for (int n = 0; n < 4; n++) {
			int i = n & 1;
			if (rushes(i) <= 1.0) {
				continue;
			}
			if (now.planted[i]) {
				// (folding is the hips' doing and is seen to below; only hips gone on past it pull a foot off its spot)
				if (rushes(i) < 1.15 || gone < 0.1 * leg) {
					continue;
				}
				free(i);
			}
			hang(i);
		}
		// hips gone on past a planted foot would come down to it and fold the other leg under them: the sole comes up off
		// the ground behind by what it lacks, for this tick
		for (int i = 0; i < 2; i++) {
			int o = 1 - i;
			if (now.planted[o] && !now.planted[i] && rushes(i) > 1.0) {
				double with = Math.max(rushes(i), rushes(o));
				now.planted[o] = false;
				now.solve(px);
				hang(i);
				if (Math.max(rushes(i), rushes(o)) >= with) {
					now.planted[o] = true;
					now.solve(px);
				}
			}
		}
		// a foot on the ground under hips that came down at once: they come down slower
		double had = now.hipY, worst = Math.max(rushes(0), rushes(1)), best = had;
		for (int k = 1; k <= 16 && worst > 1.0; k++) {
			now.hipY = had + 0.2 * k * px;
			now.solve(px);
			double then = Math.max(rushes(0), rushes(1));
			if (then < worst) {
				worst = then;
				best = now.hipY;
			}
		}
		now.hipY = best;
		now.solve(px);
		hipY += now.hipY - had;
		for (int i = 0; i < 2; i++) {
			if (rushes(i) > 1.15) {
				if (now.planted[i]) {
					free(i);
				}
				hang(i);
			}
		}
		keepLegs(now);
		stance();
	}

	/** Takes a planted foot off the ground after all. */
	private void free(int i) {
		step(i);
		skims[i] = true;
		now.planted[i] = false;
	}

	/** Puts foot {@code i} of the picture as near to where it was to be as it gets without rushing. */
	private void hang(int i) {
		double r = Math.toRadians(now.yaw - was.yaw), c = Quat.cos(r), s = Quat.sin(r);
		double x0 = was.footX[i] - was.hipX, z0 = was.footZ[i] - was.hipZ, y0 = now.hipY + was.footY[i] - was.hipY;
		double x1 = now.footX[i], y1 = now.footY[i], z1 = now.footZ[i], lo = 0.0, hi = 1.0;
		double hungX = now.hipX + x0 * c - z0 * s, hungZ = now.hipZ + x0 * s + z0 * c;
		// (the last go is at the furthest that was slow enough, or else at the slowest: under hips that came down, a foot
		// drawn in folds its knee more than one left out)
		double best = 1.0, least = rushes(i);
		for (int k = 0; k < 6; k++) {
			double t = k == 5 ? best : (lo + hi) * 0.5;
			now.footX[i] = hungX + (x1 - hungX) * t;
			now.footY[i] = y0 + (y1 - y0) * t;
			now.footZ[i] = hungZ + (z1 - hungZ) * t;
			double floor = feet.under(now.footX[i], now.footZ[i], now.hipY - 0.5 * leg);
			now.footY[i] = floor == Footholds.NONE ? now.footY[i] : Math.max(now.footY[i], floor);
			now.solve(px);
			double rush = rushes(i);
			if (rush > 1.0) {
				hi = t;
			} else {
				lo = t;
			}
			if (rush <= 1.0 ? least > 1.0 || t > best : rush < least) {
				best = t;
				least = rush;
			}
		}
		double x = fx[i] = now.footX[i], z = fz[i] = now.footZ[i], had = rushes(i);
		fy[i] = now.footY[i];
		beside(i, 3.9);
		now.footX[i] = fx[i];
		now.footZ[i] = fz[i];
		now.solve(px);
		if (rushes(i) > Math.max(1.1, had)) {
			// (legs brushing for a tick show less than one that jumps)
			now.footX[i] = fx[i] = x;
			now.footZ[i] = fz[i] = z;
			now.solve(px);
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
			now.footY[i] = now.y + (was.footY[i] - was.y) * on + (rest.footY[i] - rest.y) * k;
			now.footZ[i] = now.z + (was.footZ[i] - was.z) * on + (rest.footZ[i] - rest.z) * k;
			now.footYaw[i] = was.footYaw[i] + Figure.wrap(rest.footYaw[i] - was.footYaw[i]) * k;
			now.planted[i] = false;
		}
		now.solve(px);
		keepLegs(now);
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
		} else if (leaning > 0) {
			state = State.LEANING;
		} else if (off > 0.0 || reel > 0 || effort > 0.3 || (swings[0] || swings[1]) && !calm && walking < 3) {
			state = State.CATCHING;
		} else {
			state = braced > 0 ? State.BRACING : State.STEADY;
		}
	}
}
