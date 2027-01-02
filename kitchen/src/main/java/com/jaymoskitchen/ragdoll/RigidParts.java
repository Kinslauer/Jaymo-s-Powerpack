package com.jaymoskitchen.ragdoll;

import com.jaymoskitchen.ragdoll.physics.Body;
import com.jaymoskitchen.ragdoll.physics.BoxBuffer;
import com.jaymoskitchen.ragdoll.physics.ColliderProvider;
import com.jaymoskitchen.ragdoll.physics.Island;
import com.jaymoskitchen.ragdoll.physics.Joint;
import com.jaymoskitchen.ragdoll.physics.PhysicsWorld;

/**
 * Andy (2026-12-10, of Ragdoll Deaths): "these ragdolls are so much better". A {@link RagdollBody}'s parts as solid
 * boxes (the trunk, the head, each arm and leg) joined at the shoulders, hips and neck with limits on how far each turns,
 * stepped by Ragdoll Deaths' rigid-body solver ({@link PhysicsWorld}, ported from Frostfleee Library Modules, MIT).
 * Boxes have their real thickness, so a body rests on it instead of sinking to its bones; the solver remembers its
 * pushes from step to step, so a body lies dead still, props against a wall with grip and settles on stairs.
 * <p>
 * The ragdoll's points stay what the rest of the mod reads and writes: after each step every point is put where its
 * part now holds it (its speed too, as Verlet keeps it: where it was a tick ago), and anything that moved points
 * between steps (a kick, a shove, a hand pulling, the keel-over steering, a pose restored from a save) is read back into
 * the parts it touched before the next step. Snakes (chain bodies) keep the point physics.
 */
final class RigidParts {
	/** Physics steps of 1/60 s in one game tick, as Ragdoll Deaths' server runs them. */
	private static final int STEPS_PER_TICK = 3;
	private static final double TICK = 0.05;
	/** A zombie's weight in kilograms; other sizes scale by the volume of their standing box (Ragdoll Deaths' figure). */
	private static final double ZOMBIE_MASS = 70.0, ZOMBIE_VOLUME = 0.6 * 0.6 * 1.95;
	/** Point physics' gravity is blocks a tick squared; the solver's is blocks a second squared. */
	private static final double GRAVITY_SCALE = 400.0;
	/**
	 * A person floating (Andy's Visceral pick, "bodies float face down", see RagdollBody#floating): how hard the water
	 * holds up the trunk, the head and the limbs (blocks a second squared, against gravity's 32), how much it holds back
	 * a part's motion and spin (a second), and how fast it turns the chest to face the bottom.
	 */
	private static final double FLOAT_TRUNK = 43.0, FLOAT_HEAD = 36.0, FLOAT_LIMB = 32.5, WATER_DRAG = 4.5,
		WATER_SPIN_DRAG = 3.0, FACE_DOWN_TURN = 2.5, FACE_DOWN = 0.75;
	/** Lava holds a body up nearly as much as its weight (it sinks slowly) and holds it back hard. */
	/**
	 * Topple: a trunk this upright tips over, at this many radians a second, the way it moves (faster than this, blocks a
	 * second) or leans (this far); not one moving or dropping faster than {@code TOPPLE_FREE} blocks a second.
	 */
	private static final double TOPPLE_UPRIGHT = 0.6, TOPPLE_SPIN = 1.5, TOPPLE_MOVING = 0.3, TOPPLE_LEANING = 0.05,
		TOPPLE_FREE = 1.5;
	/** A person's trunk turning over faster than this (radians a second) tips over the way it turns. */
	private static final double TOPPLE_TURNING = 0.5;
	/**
	 * A dead person who comes down on their side doesn't stay balanced on a shoulder with arms and legs held out: the joints'
	 * dead stiffness and a broad trunk's flat side would hold them there for good. With the side of the trunk this much up
	 * (the sine) and moving no faster than {@code OVER_FREE} (blocks a second), the whole body goes on over at this many
	 * radians a second, onto the belly or the back, whichever it's nearer to. It's tried for so many ticks in all (one wedged
	 * on its side stays), till it's as near flat as {@code OVER_FLAT}, and is given up for good if it lifts the trunk by more
	 * than {@code OVER_RISE} of the body's height (a child propped on its big head would be heaved up onto it).
	 */
	private static final double OVER_SIDE = 0.5, OVER_FLAT = 0.3, OVER_FREE = 1.5, OVER_SPIN = 2.2;
	private static final int OVER_TICKS = 60;
	private static final double OVER_RISE = 0.14;
	private double overFrom;
	private int overFor;
	/** Which way it goes over: 1 onto its belly, -1 onto its back, 0 not going. */
	private int over;
	private static final double LAVA_LIFT = 27.0, LAVA_DRAG = 14.0, LAVA_SPIN_DRAG = 10.0;

	final RagdollRig rig;
	final Body[] parts;
	private final Joint[] joints;
	private Island island;
	private final PhysicsWorld world = new PhysicsWorld();
	/** Each part's parent (-1 for the trunk) and where it hangs from, in the parent's own space and in its own. */
	private final int[] parent;
	private final double[] anchorPX, anchorPY, anchorPZ, anchorX, anchorY, anchorZ;
	/** The point a limb points to (its hand, foot or head), or -1 for the trunk. */
	private final int[] tip;
	/** Each point's part, and where it sits in that part's own space. */
	private final int[] owner;
	private final double[] localX, localY, localZ;
	/** The rest pose's frame of the trunk's corners (see RagdollRig#frame), and each limb's rest direction. */
	private final float[] restFrame = new float[9];
	private final double[] restDirX, restDirY, restDirZ;
	/** Where every point was put last step, and where it was a tick before that, to see what else moved them since. */
	private final double[] wroteX, wroteY, wroteZ, wrotePX, wrotePY, wrotePZ;
	private boolean wrote;
	private final double[] fullHalfX, fullHalfY, fullHalfZ, fullMass;
	private RagdollWorld tickWorld;
	private final RagdollWorld.Boxes found = new RagdollWorld.Boxes();
	/** What a current carries at a point (see RagdollWorld#current). */
	private final double[] flow = new double[3];
	/** Each part in water last tick (to hear it go in). */
	private boolean[] wet = new boolean[0];
	/** Each part's ticks till it can thud again. */
	private int[] cooldown = new int[0];
	private double[] impacts = new double[6 * 8];
	private int impactCount, splashes;
	/** Kinds of {@link #impacts}. */
	static final int THUD = 0, SPLASH = 1;
	/** A part losing more than this speed (blocks a second) against the world thuds; then not again for a while (ticks). */
	private static final double THUD_SPEED = 4.5, TAP_SPEED = 6.5;
	/** The first steps of a body, settling where it was laid, make no sound. */
	private static final int SETTLING_STEPS = 5;
	private int steps;
	private static final int THUD_COOLDOWN = 6;
	/** Going into the water faster than this (blocks a second, downward) splashes; no more than this many parts a tick. */
	private static final double SPLASH_SPEED = 2.0;
	private static final int SPLASHES_A_TICK = 2;
	/** Ragdoll Deaths' holds: a cobweb holds a part nearly still, powder snow less and holds it up part way in, a bush slows it. */
	private static final double WEB_DRAG = 40.0, POWDER_DRAG = 9.0, POWDER_LIFT = 48.0, BRAMBLE_DRAG = 6.0;
	/** How close ahead of a block a piston moves a part must be to be carried (blocks). */
	private static final double PISTON_AHEAD = 0.3;
	private boolean grounded;
	/** Some part on the ground, a block or another body, not only on its own legs. */
	private boolean landed;
	/** Some part in water last step, none in lava and none carried by a current: it can float still (see {@link #afloat}). */
	private boolean afloat;
	/** A person's trunk or head on something (not just the feet): down, the fall over. */
	private boolean trunkDown;
	/** A person's head lies on the ground or a block. */
	private boolean headDown;
	/** Being tipped over (see {@link #topple}): the speed it was given is its fall, not a knock. */
	private boolean toppling;
	/**
	 * Andy (2026-12-10, a clip): "the ragdoll arm stayed up, and didnt respond to any punches". A limb that comes to rest
	 * standing straight up from a body lying on the ground (an arm flung up as it landed) balances there: the joints' dead
	 * stiffness slows it so much that it's taken for still and the body sleeps, or it rests in the air on the end of its
	 * swing, across the body. While one is raised with nothing under its end, it's tipped over, a little more each tick
	 * (out to its own side, then the way it leans, then back: whichever way its joint lets it go), and the body isn't let sleep, until it falls
	 * or it has been at it this many ticks in all (one leant on a wall stays).
	 */
	private static final int STANDING_LIMB_TICKS = 90, STANDING_PHASE_TICKS = 30;
	/** A limb is raised when its end is this share of its length above its root. */
	private static final double STANDING_UP = 0.45;
	/** How hard it's tipped each tick (blocks a second, at its end). */
	private static final double STANDING_TIP = 0.6;
	private int standingFor;
	private boolean limbStanding;
	/** Parts the body has lost (see {@link #setLost}). */
	private final boolean[] gone;
	/**
	 * Andy's pick from Ragdoll Deaths (2026-12-10): a person's arms and legs each in two halves, an elbow or a knee between
	 * them that bends only the way a person's does, up to {@link #BEND_MOST}. Per part: the half hung below it (-1: not
	 * split), whether it's a lower half, and whether it bends as a knee (the foot goes back) or an elbow (the hand forward).
	 */
	private final int[] lowerOf;
	private final boolean[] lowerHalf, kneeBend;
	/** A split limb's halves: the upper's length from its joint to the knee, the lower's from the knee to its tip. */
	private final double[] halfLength;
	static final double BEND_MOST = Math.toRadians(89.0);
	/** A dead knee's give: how far it bends with nothing on it (radians), and how hard, a share of the shin's weight. */
	private static final double KNEE_GIVE = 0.15, KNEE_GIVE_SHARE = 0.3;
	/** Limbs shorter than this (blocks), or not clearly longer than they are thick, stay whole (Ragdoll Deaths' 6 pixels). */
	private static final double SPLIT_LEAST = 0.375;
	/** A blow on one point since the last step (see {@link #struck}): the point, and its extra speed (blocks a tick). */
	private int struckPoint = -1;
	private double struckX, struckY, struckZ;

	/**
	 * Andy's picks from Ragdoll Deaths (2026-12-10), its Reflexes ported: while a person goes over, the arms are thrown
	 * out toward the ground in a forward fall, and in a backward one the chin tucks and the arms go back and out; once
	 * down, a dead body's limbs jerk a few times, weaker each time, and it lies still. A reflex pulls a joint like a soft
	 * spring with a ceiling tied to the limb's own weight, so it can throw an arm about but never hold the body up.
	 */
	private static final double REFLEX_HERTZ = 5.0, REFLEX_DAMPING = 1.0, GRAVITY = 32.0;
	/** A trunk leaning further than this from upright (radians) is going over, and the reflexes start. */
	private static final double FALLING_LEAN = 0.45;
	/**
	 * Landed: the trunk or head on something, or past this many ticks (or lying on something) and the trunk slower than
	 * this (blocks a second, squared).
	 */
	private static final int LANDING_TICKS = 6;
	private static final double LANDED_SPEED = 1.5, LYING_LEAN = 1.2;
	/** How long after landing a dead body twitches, and when a body that never comes down stops trying (ticks). */
	private static final int TWITCH_TICKS = 30, GIVE_UP_TICKS = 120;
	/** Knocked this hard (blocks a tick) after landing, a body goes over again: the reflexes start afresh. */
	static final double FALL_AGAIN = 0.3;
	/** A dead body twitches after landing (a corpse); a downed one doesn't. */
	boolean dead;
	private long seed = 0x5EEDL;
	private java.util.Random random;
	private int age, landedAt = -1;
	private boolean reflexesDone;
	private int[] nextTwitch, twitchUntil;
	/** Each joint's weight on it: the child part's weight times how far its middle is from the joint. */
	private double[] weightTorque;

	private RigidParts(RagdollRig rig, int partCount) {
		this.rig = rig;
		this.parts = new Body[partCount];
		this.gone = new boolean[partCount];
		this.wet = new boolean[partCount];
		this.cooldown = new int[partCount];
		this.lowerOf = new int[partCount];
		java.util.Arrays.fill(lowerOf, -1);
		this.lowerHalf = new boolean[partCount];
		this.kneeBend = new boolean[partCount];
		this.halfLength = new double[partCount];
		this.joints = new Joint[partCount - 1];
		this.parent = new int[partCount];
		this.anchorPX = new double[partCount];
		this.anchorPY = new double[partCount];
		this.anchorPZ = new double[partCount];
		this.anchorX = new double[partCount];
		this.anchorY = new double[partCount];
		this.anchorZ = new double[partCount];
		this.tip = new int[partCount];
		this.restDirX = new double[partCount];
		this.restDirY = new double[partCount];
		this.restDirZ = new double[partCount];
		this.fullHalfX = new double[partCount];
		this.fullHalfY = new double[partCount];
		this.fullHalfZ = new double[partCount];
		this.fullMass = new double[partCount];
		int n = rig.count;
		this.owner = new int[n];
		this.localX = new double[n];
		this.localY = new double[n];
		this.localZ = new double[n];
		this.wroteX = new double[n];
		this.wroteY = new double[n];
		this.wroteZ = new double[n];
		this.wrotePX = new double[n];
		this.wrotePY = new double[n];
		this.wrotePZ = new double[n];
		rig.restFrame(restFrame);
	}

	/** The parts for {@code rig}, or null for a shape that keeps the point physics (a snake). */
	static RigidParts of(RagdollRig rig) {
		if (rig.measured != null) {
			return measured(rig);
		}
		return switch (rig.shape) {
			case HUMANOID -> humanoid(rig);
			case QUADRUPED -> quadruped(rig);
			case BOX -> box(rig);
			case CHAIN -> null;
		};
	}

	private static double totalMass(RagdollRig rig) {
		return Math.max(1.0, ZOMBIE_MASS * rig.width * rig.width * rig.height / ZOMBIE_VOLUME);
	}

	/**
	 * A measured body's parts ({@link MeasuredRig}): trunk, head and limbs the model's own size, each limb hanging from
	 * its joint and reaching as far past it as the model's does; weights shared as the model's sizes share them.
	 */
	private static RigidParts measured(RagdollRig rig) {
		MeasuredRig mr = rig.measured;
		boolean person = rig.shape == RagdollRig.Shape.HUMANOID;
		double m = totalMass(rig), s = rig.scale;
		float[] rx = rig.restX, ry = rig.restY, rz = rig.restZ;
		MeasuredRig.Box t = mr.trunk;
		int head = person ? RagdollRig.HEAD : RagdollRig.MUZZLE, neck = person ? RagdollRig.NECK : RagdollRig.SNOUT;
		int[][] limbs = person
			? new int[][] {{2, RagdollRig.R_SHOULDER, RagdollRig.R_HAND}, {3, RagdollRig.L_SHOULDER, RagdollRig.L_HAND},
				{4, RagdollRig.R_HIP, RagdollRig.R_FOOT}, {5, RagdollRig.L_HIP, RagdollRig.L_FOOT}}
			: new int[][] {{2, RagdollRig.FRONT_RIGHT, RagdollRig.FR_FOOT}, {3, RagdollRig.FRONT_LEFT, RagdollRig.FL_FOOT},
				{4, RagdollRig.BACK_RIGHT, RagdollRig.BR_FOOT}, {5, RagdollRig.BACK_LEFT, RagdollRig.BL_FOOT}};
		// weights: each part's measured share (arms the model doesn't hang as limbs weigh half a leg)
		double[] share = new double[6];
		share[0] = t.mass();
		share[1] = mr.head != null ? mr.head.mass() : t.mass() * 0.1;
		for (int i = 0; i < 4; i++) {
			MeasuredRig.Limb l = mr.limbs[i];
			share[2 + i] = l != null ? l.mass() : mr.limbs[2].mass() * 0.5;
		}
		double total = 0;
		for (double v : share) {
			total += v;
		}
		total = Math.max(total, 1.0E-6);
		Limb[] specs = new Limb[4];
		for (int i = 0; i < 4; i++) {
			int part = limbs[i][0], root = limbs[i][1], end = limbs[i][2];
			MeasuredRig.Limb l = mr.limbs[i];
			// the joint: where the limb hangs from (a beast's legs from the trunk's underside, not its middle where its
			// corner points are)
			double jy = l != null ? l.py() * s : ry[root];
			double reach = jy - ry[end], over = l != null ? l.over() * s : rig.radius[end];
			double hx = l != null ? l.hx() * s : rig.radius[end], hz = l != null ? l.hz() * s : rig.radius[end];
			specs[i] = new Limb(part, rx[root], jy, rz[root], end, rx[root], jy + (over - reach) * 0.5, rz[root], hx, (over + reach) * 0.5, hz,
				m * share[part] / total, 0.25);
		}
		RigidParts p = new RigidParts(rig, person && splits(specs) ? 10 : 6);
		p.trunk(0, t.cx() * s, t.cy() * s, t.cz() * s, t.hx() * s, t.hy() * s, t.hz() * s, m * share[0] / total);
		int[] trunkPoints = person
			? new int[] {RagdollRig.R_SHOULDER, RagdollRig.L_SHOULDER, RagdollRig.R_HIP, RagdollRig.L_HIP, RagdollRig.NECK, RagdollRig.CHEST}
			: new int[] {RagdollRig.FRONT_RIGHT, RagdollRig.FRONT_LEFT, RagdollRig.BACK_RIGHT, RagdollRig.BACK_LEFT, RagdollRig.SNOUT,
				RagdollRig.MIDDLE};
		for (int i : trunkPoints) {
			p.own(i, 0);
		}
		if (mr.head != null) {
			MeasuredRig.Box h = mr.head;
			p.limb(1, neck, head, 0, h.cx() * s, h.cy() * s, h.cz() * s, h.hx() * s, h.hy() * s, h.hz() * s, m * share[1] / total, 0.7);
		} else {
			double r = rig.radius[head];
			p.limb(1, neck, head, 0, rx[head], ry[head], rz[head], r, r, r, m * share[1] / total, 0.7);
		}
		for (Limb l : specs) {
			p.add(l);
		}
		double r = Math.PI / 180.0;
		if (person) {
			// a head the model holds forward of straight up (an iron golem's) may still go as far back as a person's
			double tilt = Math.atan2(Math.abs(rz[head] - rz[neck]), Math.max(1.0E-6, ry[head] - ry[neck]));
			p.joints[0].swing(-50 * r - tilt, 50 * r + tilt, -30 * r, 30 * r).twist(-70 * r, 70 * r).damping(5.0);
			p.joints[1].swing(-150 * r, 95 * r, -150 * r, 25 * r).twist(-80 * r, 80 * r).damping(3.0);
			p.joints[2].swing(-150 * r, 95 * r, -25 * r, 150 * r).twist(-80 * r, 80 * r).damping(3.0);
			p.joints[3].swing(-120 * r, 55 * r, -45 * r, 15 * r).twist(-30 * r, 30 * r).damping(3.0);
			p.joints[4].swing(-120 * r, 55 * r, -15 * r, 45 * r).twist(-30 * r, 30 * r).damping(3.0);
		} else {
			p.joints[0].swing(-50 * r, 50 * r, -30 * r, 30 * r).twist(-40 * r, 40 * r).damping(5.0);
			p.joints[1].swing(-80 * r, 80 * r, -30 * r, 10 * r).twist(-20 * r, 20 * r).damping(3.0);
			p.joints[2].swing(-80 * r, 80 * r, -10 * r, 30 * r).twist(-20 * r, 20 * r).damping(3.0);
			p.joints[3].swing(-80 * r, 80 * r, -30 * r, 10 * r).twist(-20 * r, 20 * r).damping(3.0);
			p.joints[4].swing(-80 * r, 80 * r, -10 * r, 30 * r).twist(-20 * r, 20 * r).damping(3.0);
		}
		return p.finish();
	}

	private static RigidParts humanoid(RagdollRig rig) {
		double m = totalMass(rig);
		float[] rx = rig.restX, ry = rig.restY, rz = rig.restZ;
		double half = Math.abs(rx[RagdollRig.L_SHOULDER]);
		double hipY = ry[RagdollRig.R_HIP], neckY = ry[RagdollRig.NECK];
		double limb = rig.radius[RagdollRig.R_HAND];
		double depth = Math.max(limb, 0.02);
		double head = rig.radius[RagdollRig.HEAD];
		// arms from the shoulders, legs from the hips: each box runs a limb's width past both ends, so the shoulder (or
		// hip) and the hand (or foot) sit inside it as each point's ball did; the top tucks into the trunk
		int[][] limbs = {{2, RagdollRig.R_SHOULDER, RagdollRig.R_HAND}, {3, RagdollRig.L_SHOULDER, RagdollRig.L_HAND},
			{4, RagdollRig.R_HIP, RagdollRig.R_FOOT}, {5, RagdollRig.L_HIP, RagdollRig.L_FOOT}};
		Limb[] specs = new Limb[4];
		for (int i = 0; i < 4; i++) {
			int[] l = limbs[i];
			int root = l[1], end = l[2];
			boolean arm = l[0] <= 3;
			double r = Math.max(rig.radius[root], rig.radius[end]);
			double top = ry[root] + r, bottom = ry[end] - r;
			specs[i] = new Limb(l[0], rx[root], ry[root], rz[root], end, rx[root], (top + bottom) * 0.5, rz[root], limb, (top - bottom) * 0.5, limb,
				m * (arm ? 0.05 : 0.185), 0.25);
		}
		RigidParts p = new RigidParts(rig, splits(specs) ? 10 : 6);
		// the trunk: from the hips to the neck, as wide as the shoulders, a limb's width deep
		p.trunk(0, 0, (neckY + hipY) * 0.5, 0, half, (neckY - hipY) * 0.5, depth, m * 0.45);
		for (int i : new int[] {RagdollRig.R_SHOULDER, RagdollRig.L_SHOULDER, RagdollRig.R_HIP, RagdollRig.L_HIP, RagdollRig.NECK,
			RagdollRig.CHEST}) {
			p.own(i, 0);
		}
		// the head on the neck, a cube round its middle
		p.limb(1, RagdollRig.NECK, RagdollRig.HEAD, 0, rx[RagdollRig.HEAD], ry[RagdollRig.HEAD], rz[RagdollRig.HEAD], head, head, head,
			m * 0.08, 0.7);
		for (Limb l : specs) {
			p.add(l);
		}
		double r = Math.PI / 180.0;
		p.joints[0].swing(-50 * r, 50 * r, -30 * r, 30 * r).twist(-70 * r, 70 * r).damping(5.0);
		// the body's right is -X: a part on that side swings out toward -X; arms back as far as straight out behind, as a
		// body carried across the arms hangs them (RagdollBody#held)
		p.joints[1].swing(-150 * r, 95 * r, -150 * r, 25 * r).twist(-80 * r, 80 * r).damping(3.0);
		p.joints[2].swing(-150 * r, 95 * r, -25 * r, 150 * r).twist(-80 * r, 80 * r).damping(3.0);
		// legs back further than a living hip goes: a body carried across the arms hangs its legs back that far (RagdollRig#HELD_LEG_HANG)
		p.joints[3].swing(-120 * r, 55 * r, -45 * r, 15 * r).twist(-30 * r, 30 * r).damping(3.0);
		p.joints[4].swing(-120 * r, 55 * r, -15 * r, 45 * r).twist(-30 * r, 30 * r).damping(3.0);
		return p.finish();
	}

	private static RigidParts quadruped(RagdollRig rig) {
		RigidParts p = new RigidParts(rig, 6);
		double m = totalMass(rig);
		float[] rx = rig.restX, ry = rig.restY, rz = rig.restZ;
		double thick = rig.radius[RagdollRig.FRONT_RIGHT];
		double y = ry[RagdollRig.FRONT_RIGHT];
		double halfW = Math.abs(rx[RagdollRig.FRONT_LEFT]), halfL = Math.abs(rz[RagdollRig.FRONT_LEFT]);
		p.trunk(0, 0, y, 0, Math.max(halfW + thick * 0.35, thick), thick, halfL + thick, m * 0.6);
		for (int i : new int[] {RagdollRig.FRONT_RIGHT, RagdollRig.FRONT_LEFT, RagdollRig.BACK_RIGHT, RagdollRig.BACK_LEFT,
			RagdollRig.SNOUT, RagdollRig.MIDDLE}) {
			p.own(i, 0);
		}
		// the head: a box from the back of the neck (the snout point) to past the muzzle, wide enough for both
		double head = rig.radius[RagdollRig.MUZZLE], neck = rig.radius[RagdollRig.SNOUT];
		double hx0 = rx[RagdollRig.SNOUT], hy0 = ry[RagdollRig.SNOUT], hz0 = rz[RagdollRig.SNOUT];
		double hdx = rx[RagdollRig.MUZZLE] - hx0, hdy = ry[RagdollRig.MUZZLE] - hy0, hdz = rz[RagdollRig.MUZZLE] - hz0;
		double hl = Math.sqrt(hdx * hdx + hdy * hdy + hdz * hdz);
		double from = -neck, to = hl + head;
		double mid = (from + to) * 0.5 / Math.max(hl, 1.0E-6);
		double wide = Math.max(head, neck);
		p.limb(1, RagdollRig.SNOUT, RagdollRig.MUZZLE, 0, hx0 + hdx * mid, hy0 + hdy * mid, hz0 + hdz * mid, wide, wide,
			(to - from) * 0.5, m * 0.08, 0.7);
		// legs from the trunk's underside to the ground
		double leg = rig.radius[RagdollRig.FR_FOOT];
		double legTop = Math.max(y - thick, leg * 2.0);
		int[][] legs = {{2, RagdollRig.FRONT_RIGHT, RagdollRig.FR_FOOT}, {3, RagdollRig.FRONT_LEFT, RagdollRig.FL_FOOT},
			{4, RagdollRig.BACK_RIGHT, RagdollRig.BR_FOOT}, {5, RagdollRig.BACK_LEFT, RagdollRig.BL_FOOT}};
		for (int[] l : legs) {
			int corner = l[1], foot = l[2];
			double len = legTop + leg;
			p.limbAt(l[0], rx[corner], legTop, rz[corner], foot, 0, rx[foot], legTop - len * 0.5, rz[foot], leg, len * 0.5, leg, m * 0.08,
				0.25);
		}
		double r = Math.PI / 180.0;
		p.joints[0].swing(-50 * r, 50 * r, -30 * r, 30 * r).twist(-40 * r, 40 * r).damping(5.0);
		p.joints[1].swing(-80 * r, 80 * r, -30 * r, 10 * r).twist(-20 * r, 20 * r).damping(3.0);
		p.joints[2].swing(-80 * r, 80 * r, -10 * r, 30 * r).twist(-20 * r, 20 * r).damping(3.0);
		p.joints[3].swing(-80 * r, 80 * r, -30 * r, 10 * r).twist(-20 * r, 20 * r).damping(3.0);
		p.joints[4].swing(-80 * r, 80 * r, -10 * r, 30 * r).twist(-20 * r, 20 * r).damping(3.0);
		return p.finish();
	}

	private static RigidParts box(RagdollRig rig) {
		RigidParts p = new RigidParts(rig, 1);
		float[] rx = rig.restX, ry = rig.restY, rz = rig.restZ;
		double r = rig.radius[0];
		double halfW = Math.abs(rx[1]), halfL = Math.abs(rz[0]);
		double low = ry[0], high = ry[4];
		p.trunk(0, rx[RagdollRig.BOX_MIDDLE], ry[RagdollRig.BOX_MIDDLE], rz[RagdollRig.BOX_MIDDLE], halfW + r, (high - low) * 0.5 + r,
			halfL + r, totalMass(rig));
		for (int i = 0; i < rig.count; i++) {
			p.own(i, 0);
		}
		return p.finish();
	}

	// ---------------------------------------------------------------- building

	/**
	 * How much a part bounces: Ragdoll Deaths' small bounce for a body our size, less the taller it is (a giant's limbs
	 * slam down so fast that any bounce pops the whole body into the air, Andy's "popping into the air").
	 */
	private double bounce(double restitution) {
		return restitution * Math.min(1.0, 1.8 / Math.max(rig.height, 0.1));
	}

	private void trunk(int part, double cx, double cy, double cz, double hx, double hy, double hz, double mass) {
		parts[part] = body(cx, cy, cz, hx, hy, hz, mass, 0.7, bounce(0.03));
		parent[part] = -1;
		tip[part] = -1;
		remember(part);
	}

	private void own(int point, int part) {
		Body b = parts[part];
		owner[point] = part;
		localX[point] = rig.restX[point] - b.x;
		localY[point] = rig.restY[point] - b.y;
		localZ[point] = rig.restZ[point] - b.z;
	}

	/** A limb hanging from point {@code root} of {@code from}, pointing to {@code end}, its box centred at (cx, cy, cz). */
	private void limb(int part, int root, int end, int from, double cx, double cy, double cz, double hx, double hy, double hz,
		double mass, double friction) {
		limbAt(part, rig.restX[root], rig.restY[root], rig.restZ[root], end, from, cx, cy, cz, hx, hy, hz, mass, friction);
	}

	/** An arm or a leg to build: its part, its joint on the trunk, its tip point, its box (rest body space), weight, grip. */
	private record Limb(int part, double ax, double ay, double az, int end, double cx, double cy, double cz, double hx, double hy, double hz,
		double mass, double friction) {
		/** Long enough to bend in the middle: as long as Ragdoll Deaths' least, and clearly longer than thick. */
		boolean splits() {
			double length = hy * 2.0;
			return length >= SPLIT_LEAST && length >= 1.5 * 2.0 * Math.max(hx, hz);
		}
	}

	/** Whether a person's limbs are all long enough to have knees and elbows (all of them or none). */
	private static boolean splits(Limb[] limbs) {
		for (Limb l : limbs) {
			if (!l.splits()) {
				return false;
			}
		}
		return true;
	}

	/**
	 * A limb, whole or (in a body made with room for them) in two halves: the upper hanging from the trunk, the lower
	 * from it at the middle of the limb, joined by a hinge that bends one way: a leg's foot back, an arm's hand forward.
	 */
	private void add(Limb l) {
		int low = l.part + 4;
		if (low >= parts.length) {
			limbAt(l.part, l.ax, l.ay, l.az, l.end, 0, l.cx, l.cy, l.cz, l.hx, l.hy, l.hz, l.mass, l.friction);
			return;
		}
		// the knee halfway along the line from the joint to the tip, at that height across the box
		double kx = (l.ax + rig.restX[l.end]) * 0.5, ky = (l.ay + rig.restY[l.end]) * 0.5, kz = (l.az + rig.restZ[l.end]) * 0.5;
		double top = l.cy + l.hy, bottom = l.cy - l.hy;
		// (its top tucks into the trunk no more than half its thickness above the joint: folded at the hip against a
		// step's edge, more pokes out behind the trunk into the block)
		top = Math.min(top, l.ay + 0.5 * Math.max(l.hx, l.hz));
		ky = Math.max(bottom + 0.05, Math.min(top - 0.05, ky));
		limbAt(l.part, l.ax, l.ay, l.az, l.end, 0, l.cx, (top + ky) * 0.5, l.cz, l.hx, (top - ky) * 0.5, l.hz, l.mass * 0.55, l.friction);
		limbAt(low, kx, ky, kz, l.end, l.part, l.cx, (ky + bottom) * 0.5, l.cz, l.hx, (ky - bottom) * 0.5, l.hz, l.mass * 0.45, l.friction);
		boolean knee = l.part >= 4;
		lowerOf[l.part] = low;
		lowerHalf[low] = true;
		kneeBend[l.part] = kneeBend[low] = knee;
		// the upper half points along the whole limb (its tip is the lower half's); its length is to the knee
		double dx = rig.restX[l.end] - l.ax, dy = rig.restY[l.end] - l.ay, dz = rig.restZ[l.end] - l.az;
		double whole = Math.max(1.0E-3, Math.sqrt(dx * dx + dy * dy + dz * dz));
		restDirX[l.part] = restDirX[low] = dx / whole;
		restDirY[l.part] = restDirY[low] = dy / whole;
		restDirZ[l.part] = restDirZ[low] = dz / whole;
		double ux = kx - l.ax, uy = ky - l.ay, uz = kz - l.az;
		halfLength[l.part] = Math.max(1.0E-3, Math.sqrt(ux * ux + uy * uy + uz * uz));
		double vx = rig.restX[l.end] - kx, vy = rig.restY[l.end] - ky, vz = rig.restZ[l.end] - kz;
		halfLength[low] = Math.max(1.0E-3, Math.sqrt(vx * vx + vy * vy + vz * vz));
		// the hinge turns about the body's side to side: a turn one way carries the hanging half back
		joints[low - 1] = Joint.hinge(parts[l.part], parts[low], kx, ky, kz, 1, 0, 0)
			.limits(knee ? 0.0 : -BEND_MOST, knee ? BEND_MOST : 0.0).damping(3.0);
	}

	/** A limb hanging from a place on {@code from} (rest body space), pointing to point {@code end}. */
	private void limbAt(int part, double ax, double ay, double az, int end, int from, double cx, double cy, double cz, double hx,
		double hy, double hz, double mass, double friction) {
		Body b = body(cx, cy, cz, Math.max(hx, 0.02), Math.max(hy, 0.02), Math.max(hz, 0.02), mass, friction, bounce(0.12));
		parts[part] = b;
		parent[part] = from;
		tip[part] = end;
		Body p = parts[from];
		anchorPX[part] = ax - p.x;
		anchorPY[part] = ay - p.y;
		anchorPZ[part] = az - p.z;
		anchorX[part] = ax - cx;
		anchorY[part] = ay - cy;
		anchorZ[part] = az - cz;
		double dx = rig.restX[end] - ax, dy = rig.restY[end] - ay, dz = rig.restZ[end] - az;
		double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (l < 1.0E-6) {
			dx = 0;
			dy = -1;
			dz = 0;
			l = 1;
		}
		restDirX[part] = dx / l;
		restDirY[part] = dy / l;
		restDirZ[part] = dz / l;
		own(end, part);
		joints[part - 1] = Joint.ball(p, b, ax, ay, az, restDirX[part], restDirY[part], restDirZ[part], 1, 0, 0);
		remember(part);
	}

	private static Body body(double cx, double cy, double cz, double hx, double hy, double hz, double mass, double friction,
		double restitution) {
		Body b = new Body().box(hx, hy, hz, Math.max(0.05, mass)).position(cx, cy, cz);
		b.friction = friction;
		b.restitution = restitution;
		// the game slows everything in the air by 2% a tick; the same here keeps falls looking like the game's
		b.linearDrag = 0.4;
		b.angularDrag = 0.4;
		return b;
	}

	private void remember(int part) {
		Body b = parts[part];
		fullHalfX[part] = b.hx;
		fullHalfY[part] = b.hy;
		fullHalfZ[part] = b.hz;
		fullMass[part] = b.mass;
	}

	private RigidParts finish() {
		nextTwitch = new int[joints.length];
		twitchUntil = new int[joints.length];
		weightTorque = new double[joints.length];
		for (int j = 0; j < joints.length; j++) {
			int part = j + 1;
			double lever = Math.sqrt(anchorX[part] * anchorX[part] + anchorY[part] * anchorY[part] + anchorZ[part] * anchorZ[part]);
			weightTorque[j] = fullMass[part] * GRAVITY * lever;
			int c = lowerOf[part];
			if (c >= 0) {
				// a split limb's joint carries the lower half too, its middle further out
				Body b = parts[part], l = parts[c];
				double jx = b.x + anchorX[part], jy = b.y + anchorY[part], jz = b.z + anchorZ[part];
				double far = Math.sqrt((l.x - jx) * (l.x - jx) + (l.y - jy) * (l.y - jy) + (l.z - jz) * (l.z - jz));
				weightTorque[j] += fullMass[c] * GRAVITY * far;
			}
		}
		for (int c = 0; c < parts.length; c++) {
			if (lowerHalf[c] && kneeBend[c]) {
				// a dead knee is never locked straight: it gives a little, so a leg standing straight under the hips (the
				// body face down, its seat in the air) buckles instead of propping it up
				double[] q = turn(KNEE_GIVE, 0.0);
				joints[c - 1].muscle(q[0], q[1], q[2], q[3], 2.0, 1.0, KNEE_GIVE_SHARE * weightTorque[c - 1]);
			}
		}
		island = new Island(parts, joints);
		island.ignoreOverlaps();
		world.colliders = new Colliders();
		// one body to a world: the bodies under it come in as fixed boxes (LevelRagdollWorld#bodiesUnder)
		world.bodyCollisions = false;
		world.add(island);
		return this;
	}

	/** The fixed world the parts touch: the blocks (and the bodies under this one) the ragdoll's world lists. */
	private final class Colliders implements ColliderProvider {
		@Override
		public void collect(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, BoxBuffer out) {
			if (tickWorld == null) {
				return;
			}
			found.clear();
			tickWorld.solids(minX, minY, minZ, maxX, maxY, maxZ, found);
			double[] d = found.data;
			for (int b = 0; b < found.size; b++) {
				int o = b * 9;
				out.add(d[o], d[o + 1], d[o + 2], d[o + 3], d[o + 4], d[o + 5], found.grip(b), found.bounce(b));
			}
		}
	}

	// ---------------------------------------------------------------- stepping

	/** Whether the blocks round the resting body are no longer what it last lay against (see RagdollBody#step). */
	boolean worldChanged(RagdollWorld rw) {
		tickWorld = rw;
		try {
			return world.worldChanged(island);
		} finally {
			tickWorld = null;
		}
	}

	boolean failed() {
		return island.failed;
	}

	boolean grounded() {
		return grounded;
	}

	boolean landed() {
		return landed;
	}

	/**
	 * Whether the body floats in water no current carries (last step): held up by the water as the ground would hold it,
	 * so once it stops moving it may sleep like a body lying on the ground.
	 */
	boolean afloat() {
		return afloat;
	}

	/** Parts the body has lost (see RagdollBody#setLost): their boxes shrink to nothing and weigh next to nothing. */
	void setLost(boolean[] lost) {
		for (int part = 1; part < parts.length; part++) {
			int end = tip[part];
			boolean gone = end >= 0 && lost[end];
			this.gone[part] = gone;
			Body b = parts[part];
			b.gone = gone;
			if (gone) {
				b.box(0.01, 0.01, 0.01, Math.max(0.05, fullMass[part] * 0.02));
			} else {
				b.box(fullHalfX[part], fullHalfY[part], fullHalfZ[part], fullMass[part]);
			}
		}
	}

	/**
	 * One game tick: reads back whatever moved the points since the last step, lets the fluids act, runs the solver
	 * three steps, and puts the points where the parts are.
	 */
	void step(RagdollBody body, RagdollWorld rw, float gravity) {
		// the body sleeps and wakes itself (see RagdollBody#settleCheck, and its looks now and then for ground gone):
		// stepped at all, the parts are awake
		island.wake();
		pull(body);
		if (struckPoint >= 0) {
			// (struck: a limb left standing is tipped again)
			standingFor = 0;
			// the point's own part already took its speed (read back with the points); the trunk takes the push at that point,
			// as heavy as the part struck, so a blow to the head tips the whole body over
			int part = owner[struckPoint];
			if (part != 0) {
				double k = parts[part].mass / TICK;
				parts[0].applyImpulse(struckX * k, struckY * k, struckZ * k, body.x[struckPoint], body.y[struckPoint], body.z[struckPoint]);
			} else {
				// a blow on the trunk itself (the chest, a hip): read back, it only came in as its share of the trunk's points;
				// the rest of it lands at the point struck, so a blow high on the trunk tips it and one low swings the legs
				int own = 0;
				for (int i = 0; i < rig.count; i++) {
					own += owner[i] == 0 ? 1 : 0;
				}
				double k = parts[0].mass / TICK * (own - 1.0) / Math.max(1, own);
				parts[0].applyImpulse(struckX * k, struckY * k, struckZ * k, body.x[struckPoint], body.y[struckPoint], body.z[struckPoint]);
			}
			struckPoint = -1;
		}
		if (grounded && rig.shape != RagdollRig.Shape.BOX && rig.shape != RagdollRig.Shape.CHAIN) {
			topple();
		} else {
			toppling = false;
		}
		layOver();
		reflexes();
		tipStandingLimbs(body);
		tickWorld = rw;
		world.gravity = -gravity * GRAVITY_SCALE;
		world.worldStamp++;
		impactCount = 0;
		splashes = 0;
		fluids(body, rw);
		pistons(rw);
		double[] before = new double[parts.length * 3];
		for (int i = 0; i < parts.length; i++) {
			before[i * 3] = parts[i].vx;
			before[i * 3 + 1] = parts[i].vy;
			before[i * 3 + 2] = parts[i].vz;
		}
		for (int s = 0; s < STEPS_PER_TICK; s++) {
			world.step();
		}
		tickWorld = null;
		if (island.failed) {
			return;
		}
		push(body);
		steps++;
		thuds(before);
		grounded = false;
		landed = false;
		trunkDown = false;
		headDown = false;
		for (int i = 0; i < parts.length; i++) {
			Body b = parts[i];
			boolean on = false, onWorld = false;
			for (int m = 0; m < b.heldCount(); m++) {
				// a contact under the part's middle: it's lying on something
				if (held(b, m) < -0.25 * b.halfHeight()) {
					on = true;
					onWorld |= !ours(b.heldWith(m));
				}
			}
			grounded |= on;
			landed |= onWorld;
			// (on the ground or a block, not on its own legs)
			headDown |= onWorld && i == 1 && rig.shape == RagdollRig.Shape.HUMANOID;
			trunkDown |= onWorld && (i == 0 || i == 1 && rig.shape == RagdollRig.Shape.HUMANOID);
		}
	}

	/** Each limb as {root point, end point}, for a person or a four-legged body; none for any other shape. */
	private int[][] limbEnds() {
		return switch (rig.shape) {
			case HUMANOID -> new int[][] {{RagdollRig.R_SHOULDER, RagdollRig.R_HAND}, {RagdollRig.L_SHOULDER, RagdollRig.L_HAND},
				{RagdollRig.R_HIP, RagdollRig.R_FOOT}, {RagdollRig.L_HIP, RagdollRig.L_FOOT}};
			case QUADRUPED -> new int[][] {{RagdollRig.FRONT_RIGHT, RagdollRig.FR_FOOT}, {RagdollRig.FRONT_LEFT, RagdollRig.FL_FOOT},
				{RagdollRig.BACK_RIGHT, RagdollRig.BR_FOOT}, {RagdollRig.BACK_LEFT, RagdollRig.BL_FOOT}};
			default -> new int[0][];
		};
	}

	/** See {@link #STANDING_LIMB_TICKS}: tips over a limb left standing up from a body lying on the ground. */
	private void tipStandingLimbs(RagdollBody body) {
		boolean standing = false;
		Body t = parts[0];
		double[] m = matrix(t.qx, t.qy, t.qz, t.qw);
		// the trunk lying on the ground (not standing, held up, hanging or sat against a wall)
		if (trunkDown && Math.abs(m[4]) < TOPPLE_UPRIGHT && standingFor < STANDING_LIMB_TICKS) {
			int[][] limbs = limbEnds();
			for (int l = 0; l < limbs.length; l++) {
				int root = limbs[l][0], end = limbs[l][1];
				int part = owner[end];
				if (part <= 0 || gone[part]) {
					continue;
				}
				double dx = body.x[end] - body.x[root], dy = body.y[end] - body.y[root], dz = body.z[end] - body.z[root];
				double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
				Body b = parts[part];
				if (length < 1.0E-3 || dy < STANDING_UP * length || b.heldCount() > 0) {
					// (lying flat enough, or its end resting on something: the ground, a wall, its own body)
					continue;
				}
				standing = true;
				// out to its own side, away from its pair (the other shoulder, the other hip); held there by its joint's reach,
				// the way it leans from its root (straightening a bent knee or elbow), then back the other way
				int pair = limbs[l ^ 1][0];
				double ox, oz;
				int phase = standingFor / STANDING_PHASE_TICKS % 3;
				if (phase == 0 || Math.hypot(dx, dz) < 0.02 * length) {
					ox = body.x[root] - body.x[pair];
					oz = body.z[root] - body.z[pair];
				} else {
					ox = phase == 1 ? dx : -dx;
					oz = phase == 1 ? dz : -dz;
				}
				double out = Math.hypot(ox, oz);
				if (out < 1.0E-4) {
					ox = 1.0;
					oz = 0.0;
					out = 1.0;
				}
				double k = b.mass * STANDING_TIP / out;
				b.applyImpulse(ox * k, 0.0, oz * k, body.x[end], body.y[end], body.z[end]);
			}
		}
		// (counted over the whole time it lies there, not only in a row: a limb that falls, bounces and stands again
		// doesn't keep the body awake for ever; a blow starts the count again)
		if (standing) {
			standingFor++;
		}
		limbStanding = standing && standingFor < STANDING_LIMB_TICKS;
	}

	/**
	 * The dead don't stand: a body still upright on its feet tips over, a person the way they were moving or leaning (else
	 * on their face), a four-legged body onto its side. The whole body turns as one over the edge it tips across (the feet
	 * furthest that way) until the trunk is well over, and gravity does the rest. Not a body already moving fast (knocked
	 * or thrown) or dropping: that one falls by itself.
	 */
	private void topple() {
		Body t = parts[0];
		double[] m = matrix(t.qx, t.qy, t.qz, t.qw);
		if (m[4] < TOPPLE_UPRIGHT) {
			toppling = false;
			return;
		}
		double dx, dz;
		double speed = Math.hypot(t.vx, t.vz);
		if ((speed > TOPPLE_FREE || t.vy < -TOPPLE_FREE) && !toppling) {
			// already on its way somewhere (knocked, thrown, dropping onto what's left of it): it falls by itself
			return;
		}
		boolean starting = !toppling;
		toppling = true;
		double lean = Math.hypot(m[1], m[7]);
		double spin = Math.hypot(t.wx, t.wz);
		if (rig.shape == RagdollRig.Shape.HUMANOID) {
			if (starting && spin > TOPPLE_TURNING) {
				// already turning over as it starts (the killing blow struck high or low): the way that turn carries its top
				dx = -t.wz;
				dz = t.wx;
			} else if (speed > TOPPLE_MOVING) {
				dx = t.vx;
				dz = t.vz;
			} else if (lean > TOPPLE_LEANING) {
				dx = m[1];
				dz = m[7];
			} else {
				dx = m[2];
				dz = m[8];
			}
		} else {
			// onto a side: the side it leans or moves toward, else its right (-X)
			double sx = -m[0], sz = -m[6];
			double toward = lean > TOPPLE_LEANING ? m[1] * sx + m[7] * sz : t.vx * sx + t.vz * sz;
			double sign = toward < 0.0 ? -1.0 : 1.0;
			dx = sx * sign;
			dz = sz * sign;
		}
		double n = Math.hypot(dx, dz);
		if (n < 1.0E-6) {
			return;
		}
		dx /= n;
		dz /= n;
		// turning about (dz, 0, -dx) carries the top toward (dx, 0, dz)
		double ax = dz, az = -dx;
		double have = t.wx * ax + t.wz * az;
		if (have >= TOPPLE_SPIN) {
			return;
		}
		// the whole body set turning over its edge at that rate (set, not added: turned about planted feet it would
		// otherwise only gather speed sliding along).
		// It turns about the edge it tips over: the feet (or whatever it stands on) furthest the way it falls
		// (not on a lost part: what's left of a leg hangs at the hip and holds nothing up)
		double low = Double.MAX_VALUE;
		for (int i = 0; i < parts.length; i++) {
			if (!gone[i]) {
				low = Math.min(low, parts[i].y - parts[i].halfHeight());
			}
		}
		if (headDown && parts[1].y - parts[1].halfHeight() < low + 0.05) {
			// its head lies on the same ground as its feet: it's down, its trunk only propped up between the two by a big
			// head (a copper golem's, a baby piglin's). Tipped on over its head it came past the angle where this stops
			// and dropped back, over and over, and never lay still
			toppling = false;
			return;
		}
		double edge = 0.0;
		for (int i = 0; i < parts.length; i++) {
			Body b = parts[i];
			if (!gone[i] && b.y - b.halfHeight() < low + 0.05) {
				edge = Math.max(edge, (b.x - t.x) * dx + (b.z - t.z) * dz);
			}
		}
		if ((rig.shape != RagdollRig.Shape.HUMANOID || t.hy < Math.min(t.hx, t.hz)) && Math.atan2(t.y - low, edge) - Math.acos(Math.min(1.0, m[4]))
			+ Math.acos(TOPPLE_UPRIGHT) < Math.PI * 0.5) {
			// a beast (or a frog, flat though it's built as a person) too flat to go over from here (on its belly,
			// its legs out) lies already: tipped as far as this goes,
			// its weight is still short of the edge, and it would only drop back, over and over
			toppling = false;
			return;
		}
		turnOver(dx, dz, TOPPLE_SPIN, low, edge);
	}

	/** See {@link #OVER_SIDE}. */
	private void layOver() {
		if (!dead || rig.shape != RagdollRig.Shape.HUMANOID || toppling || !landed || overFor >= OVER_TICKS) {
			over = 0;
			return;
		}
		Body t = parts[0];
		double[] m = matrix(t.qx, t.qy, t.qz, t.qw);
		double speed = Math.sqrt(t.vx * t.vx + t.vy * t.vy + t.vz * t.vz);
		// (not one still upright, or hanging head down, or flat enough already)
		if (Math.abs(m[4]) > TOPPLE_UPRIGHT || Math.abs(m[3]) < (over == 0 ? OVER_SIDE : OVER_FLAT) || speed > OVER_FREE && over == 0 || t.heldCount() == 0 && over == 0) {
			over = 0;
			return;
		}
		if (over == 0) {
			over = m[5] <= 0.0 ? 1 : -1;
			overFrom = t.y;
		} else if (t.y > overFrom + OVER_RISE * rig.height) {
			over = 0;
			overFor = OVER_TICKS;
			return;
		}
		overFor++;
		// its upper side goes the way its chest faces to lie on its belly, the other way to lie on its back
		double dx = m[2] * over, dz = m[8] * over, n = Math.hypot(dx, dz);
		if (n < 1.0E-6) {
			return;
		}
		dx /= n;
		dz /= n;
		// (over the furthest edge it lies on, of its trunk or its head: a child's head is the broader)
		double low = t.y - t.halfHeight(), edge = 0.0;
		for (int i = 0; i < 2 && !gone[i]; i++) {
			low = Math.min(low, parts[i].y - parts[i].halfHeight());
		}
		for (int i = 0; i < 2 && !gone[i]; i++) {
			Body b = parts[i];
			double[] r = i == 0 ? m : matrix(b.qx, b.qy, b.qz, b.qw);
			for (int c = 0; c < 8; c++) {
				double x = (c & 1) == 0 ? -b.hx : b.hx, y = (c & 2) == 0 ? -b.hy : b.hy, z = (c & 4) == 0 ? -b.hz : b.hz;
				if (b.y + r[3] * x + r[4] * y + r[5] * z < low + 0.05) {
					edge = Math.max(edge, (b.x - t.x + r[0] * x + r[1] * y + r[2] * z) * dx + (b.z - t.z + r[6] * x + r[7] * y + r[8] * z) * dz);
				}
			}
		}
		if (t.wx * dz - t.wz * dx < OVER_SPIN) {
			turnOver(dx, dz, OVER_SPIN, low, edge);
		}
	}

	/** The whole body set turning as one, its top toward {@code dx, dz}, over the edge that far that way of its trunk at the height {@code low}. */
	private void turnOver(double dx, double dz, double spin, double low, double edge) {
		Body t = parts[0];
		double wx = dz * spin, wz = -dx * spin;
		double ox = t.x + dx * edge, oz = t.z + dz * edge;
		double twx = t.wx, twy = t.wy, twz = t.wz;
		for (int i = 0; i < parts.length; i++) {
			Body b = parts[i];
			double rx = b.x - ox, ry = b.y - low, rz = b.z - oz;
			// a limb a reflex is moving keeps its own turn against the trunk (its arm thrown out as it goes over)
			boolean moving = i > 0 && joints[i - 1].hasMuscle();
			double sx = moving ? b.wx - twx : 0.0, sy = moving ? b.wy - twy : 0.0, sz = moving ? b.wz - twz : 0.0;
			b.wx = wx + sx;
			b.wy = sy;
			b.wz = wz + sz;
			b.vx = -wz * ry;
			b.vy = wz * rx - wx * rz;
			b.vz = wx * ry;
		}
		island.wake();
	}

	/** The seed for this body's twitches. */
	void seed(long seed) {
		this.seed = seed;
		this.random = null;
	}

	/** Knocked flying again after it came down: the reflexes start afresh for the new fall. */
	void fallAgain() {
		standingFor = 0;
		overFor = 0;
		if (landedAt >= 0 || reflexesDone) {
			age = 0;
			landedAt = -1;
			reflexesDone = false;
			java.util.Arrays.fill(nextTwitch, 0);
			java.util.Arrays.fill(twitchUntil, 0);
		}
	}

	/** Every part keeps {@code keep} of its speed and its spin (see RagdollBody#DONE_TICKS). */
	void calm(double keep) {
		for (Body b : parts) {
			b.velocity(b.vx * keep, b.vy * keep, b.vz * keep);
			b.spin(b.wx * keep, b.wy * keep, b.wz * keep);
		}
	}

	/** Whether the body still moves on its own (a reflex or a twitch to come, a limb to tip over): it isn't let fall asleep. */
	boolean stirring() {
		return limbStanding || over != 0 || RagdollBody.reflexes && !reflexesDone && joints.length > 0 && (landedAt < 0 ? age <= GIVE_UP_TICKS : dead && age - landedAt < TWITCH_TICKS);
	}

	/** Sets every joint's muscle for the coming tick (see {@link #REFLEX_HERTZ}). */
	private void reflexes() {
		if (reflexesDone || joints.length == 0 || !RagdollBody.reflexes) {
			return;
		}
		int tick = age++;
		if (random == null) {
			random = new java.util.Random(seed);
		}
		Body t = parts[0];
		double[] m = matrix(t.qx, t.qy, t.qz, t.qw);
		// how far the trunk leans from upright, and which way the chest faces: down (forward fall) or up (backward)
		double lean = Math.acos(Math.max(-1.0, Math.min(1.0, m[4])));
		double facing = m[5];
		boolean forward = facing < -0.3, backward = facing > 0.3;
		boolean slow = t.vx * t.vx + t.vy * t.vy + t.vz * t.vz < LANDED_SPEED;
		if (landedAt < 0 && tick > 0 && (trunkDown || slow && (tick > LANDING_TICKS || grounded && lean > LYING_LEAN))) {
			landedAt = tick;
		}
		boolean person = rig.shape == RagdollRig.Shape.HUMANOID;
		double reflex = person && landedAt < 0 && tick > 0 && tick <= GIVE_UP_TICKS ? Math.max(0.0, Math.min(1.0, (lean - FALLING_LEAN) / 0.5)) : 0.0;
		boolean twitching = dead && landedAt >= 0 && tick - landedAt < TWITCH_TICKS;
		boolean anyAlive = false;
		for (int j = 0; j < joints.length; j++) {
			int part = j + 1;
			if (gone[part]) {
				joints[j].relax();
				continue;
			}
			if (lowerHalf[part]) {
				// a knee or an elbow never moves on its own
				continue;
			}
			if (twitching && twitch(j, tick)) {
				anyAlive = true;
				continue;
			}
			double[] q = reflex > 0.01 ? reflexPose(part, forward, backward) : null;
			if (q == null) {
				joints[j].relax();
				continue;
			}
			anyAlive = true;
			joints[j].muscle(q[0], q[1], q[2], q[3], REFLEX_HERTZ, REFLEX_DAMPING, reflex * weightTorque[j] * reach(part));
		}
		// down and the twitches over, or it never came down: limp for good
		boolean over = landedAt >= 0 && !twitching || tick > GIVE_UP_TICKS;
		if (!anyAlive && over) {
			reflexesDone = true;
			for (Joint joint : joints) {
				joint.relax();
			}
		}
	}

	/** How much stronger than its own weight a part's reflex is: enough to throw the limb about, never to lift the body. */
	private double reach(int part) {
		return part == 1 ? 2.0 : part <= 3 && rig.shape == RagdollRig.Shape.HUMANOID ? 2.2 : 1.3;
	}

	/**
	 * A person's part's wanted turn from the trunk during a fall reflex, or null for none. Our rest pose has the arms
	 * down and the head up, the body facing +Z with its right at -X: a turn about X lifts an arm forward (negative) or
	 * back (positive) and tips the head down (positive); about Z swings the left arm out (positive), the right (negative).
	 */
	private static double[] reflexPose(int part, boolean forward, boolean backward) {
		boolean arm = part == 2 || part == 3;
		if (forward && arm) {
			// falling on its face: the arms thrown out ahead, toward the ground
			return turn(-2.0, 0.0);
		} else if (backward && part == 1) {
			// falling on its back: the chin tucks in
			return turn(0.55, 0.0);
		} else if (backward && arm) {
			// and the arms go back and out to meet the ground
			return turn(0.6 * 0.7, (part == 3 ? 0.6 : -0.6) * 0.7);
		}
		return null;
	}

	/** The turn Rz(z) * Rx(x) as a quaternion. */
	private static double[] turn(double x, double z) {
		double[] rx = {Math.sin(x * 0.5), 0.0, 0.0, Math.cos(x * 0.5)};
		double[] rz = {0.0, 0.0, Math.sin(z * 0.5), Math.cos(z * 0.5)};
		return mul(rz, rx);
	}

	/**
	 * After landing, a limb now and then jerks a little from wherever it lies, weaker each time. True while joint
	 * {@code j} is in the middle of one.
	 */
	private boolean twitch(int j, int tick) {
		if (nextTwitch[j] == 0) {
			nextTwitch[j] = landedAt + 2 + random.nextInt(8);
		}
		if (tick < nextTwitch[j]) {
			return false;
		}
		Joint joint = joints[j];
		if (tick >= twitchUntil[j]) {
			if (twitchUntil[j] > nextTwitch[j]) {
				// that jerk is over; the next comes a little later
				nextTwitch[j] = tick + 4 + random.nextInt(9);
				twitchUntil[j] = 0;
				joint.relax();
				return false;
			}
			twitchUntil[j] = tick + 2;
			// a small turn about a random axis, from the pose the limb lies in
			Body a = joint.a, b = joint.b;
			double angle = 0.25 + 0.25 * random.nextDouble();
			double ax = random.nextDouble() - 0.5, ay = random.nextDouble() - 0.5, az = random.nextDouble() - 0.5;
			double al = Math.sqrt(ax * ax + ay * ay + az * az);
			if (al < 1.0E-6) {
				ax = 1.0;
				al = 1.0;
			}
			double s = Math.sin(angle * 0.5) / al;
			double[] rel = mul(new double[] {-a.qx, -a.qy, -a.qz, a.qw}, new double[] {b.qx, b.qy, b.qz, b.qw});
			double[] q = mul(rel, new double[] {ax * s, ay * s, az * s, Math.cos(angle * 0.5)});
			double fade = 1.0 - (double) (tick - landedAt) / TWITCH_TICKS;
			joint.muscle(q[0], q[1], q[2], q[3], 7.0, 0.7, 0.9 * fade * weightTorque[j] * reach(j + 1));
		}
		return true;
	}

	/** Whether {@code b} is one of this body's own parts. */
	private boolean ours(Body b) {
		for (Body p : parts) {
			if (p == b) {
				return true;
			}
		}
		return false;
	}

	/** How far above the part's middle (blocks) its contact {@code m} of the last step was. */
	private static double held(Body b, int m) {
		return b.heldOffsetY(m);
	}

	/** Point {@code point} was struck: it moves this much faster than the rest (blocks a tick). */
	void struck(int point, double vx, double vy, double vz) {
		struckPoint = point;
		struckX = vx;
		struckY = vy;
		struckZ = vz;
	}

	/** Water and lava, part by part: a person floats with the trunk high and turns face down; anything else bobs up. */
	private void fluids(RagdollBody body, RagdollWorld rw) {
		boolean person = rig.shape == RagdollRig.Shape.HUMANOID;
		boolean trunkWet = false;
		boolean inWater = false, carried = false;
		for (int i = 0; i < parts.length; i++) {
			Body b = parts[i];
			double h = b.halfHeight();
			int mid = rw.fluid(b.x, b.y, b.z);
			boolean wasWet = wet[i];
			wet[i] = mid != RagdollWorld.AIR;
			b.flowX = b.flowY = b.flowZ = 0.0;
			if (mid == RagdollWorld.AIR && rw.fluid(b.x, b.y - h, b.z) == RagdollWorld.AIR) {
				b.lift = b.fluidDrag = b.fluidSpinDrag = 0.0;
				medium(b, rw, h);
				continue;
			}
			if (!wasWet && mid == RagdollWorld.WATER && b.vy < -SPLASH_SPEED && splashes < SPLASHES_A_TICK) {
				// came down into the water from above: a splash where it went in
				impact(SPLASH, i, b.x, b.y, b.z, -b.vy);
				splashes++;
			}
			int kind = mid != RagdollWorld.AIR ? mid : rw.fluid(b.x, b.y - h, b.z);
			double under = (rw.fluid(b.x, b.y - h, b.z) != RagdollWorld.AIR ? 1 : 0) + (mid != RagdollWorld.AIR ? 1 : 0)
				+ (rw.fluid(b.x, b.y + h, b.z) != RagdollWorld.AIR ? 1 : 0);
			under /= 3.0;
			if (kind == RagdollWorld.LAVA) {
				carried = true;
				b.lift = LAVA_LIFT * under;
				b.fluidDrag = LAVA_DRAG * under;
				b.fluidSpinDrag = LAVA_SPIN_DRAG * under;
			} else {
				double lift = !person ? FLOAT_TRUNK : i == 0 ? FLOAT_TRUNK : i == 1 ? FLOAT_HEAD : FLOAT_LIMB;
				b.lift = lift * under;
				b.fluidDrag = WATER_DRAG * under;
				b.fluidSpinDrag = WATER_SPIN_DRAG * under;
				trunkWet |= i == 0 && under > 0.0;
				inWater = true;
				// carried round by the current, up a soul sand column, down over magma
				if (rw.current(b.x, b.y, b.z, flow) || rw.current(b.x, b.y - h, b.z, flow)) {
					b.flowX = flow[0];
					b.flowY = flow[1];
					b.flowZ = flow[2];
					carried |= flow[0] != 0.0 || flow[1] != 0.0 || flow[2] != 0.0;
				}
			}
			island.wake();
		}
		afloat = inWater && !carried;
		if (person && trunkWet) {
			faceDown();
		}
	}

	/** Sinking into something soft (Ragdoll Deaths' FluidForces): held in a cobweb, part way into powder snow, slowed by a bush. */
	private void medium(Body b, RagdollWorld rw, double h) {
		int low = rw.medium(b.x, b.y - h, b.z), mid = rw.medium(b.x, b.y, b.z), high = rw.medium(b.x, b.y + h, b.z);
		int kind = Math.max(low, Math.max(mid, high));
		if (kind == RagdollWorld.CLEAR) {
			return;
		}
		double in = ((low != RagdollWorld.CLEAR ? 1 : 0) + (mid != RagdollWorld.CLEAR ? 1 : 0) + (high != RagdollWorld.CLEAR ? 1 : 0)) / 3.0;
		switch (kind) {
			case RagdollWorld.WEB -> {
				b.fluidDrag = WEB_DRAG * in;
				b.fluidSpinDrag = WEB_DRAG * 0.5 * in;
			}
			case RagdollWorld.POWDER_SNOW -> {
				b.fluidDrag = POWDER_DRAG * in;
				b.fluidSpinDrag = POWDER_DRAG * 0.5 * in;
				b.lift = POWDER_LIFT * in;
			}
			default -> b.fluidDrag = BRAMBLE_DRAG * in;
		}
	}

	/**
	 * Blocks a piston is moving carry every part they move into at the piston's speed, as they carry mobs and items
	 * (Ragdoll Deaths' Pistons, Frostfleee, MIT); without it the block only squeezed the part out slowly and the piston
	 * went through the body.
	 */
	private void pistons(RagdollWorld rw) {
		double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
		double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
		for (Body b : parts) {
			double r = reach(b);
			minX = Math.min(minX, b.x - r);
			minY = Math.min(minY, b.y - r);
			minZ = Math.min(minZ, b.z - r);
			maxX = Math.max(maxX, b.x + r);
			maxY = Math.max(maxY, b.y + r);
			maxZ = Math.max(maxZ, b.z + r);
		}
		found.clear();
		rw.pistons(minX, minY, minZ, maxX, maxY, maxZ, found);
		double[] d = found.data;
		for (int m = 0; m < found.size; m++) {
			int o = m * 9;
			double vx = d[o + 6] / TICK, vy = d[o + 7] / TICK, vz = d[o + 8] / TICK;
			double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
			if (speed < 1.0E-6) {
				continue;
			}
			double ux = vx / speed, uy = vy / speed, uz = vz / speed;
			for (Body b : parts) {
				double r = reach(b);
				// the block now, reaching a little ahead the way it moves
				double ax = PISTON_AHEAD * ux, ay = PISTON_AHEAD * uy, az = PISTON_AHEAD * uz;
				if (b.x + r < d[o] + Math.min(0, ax) || b.x - r > d[o + 3] + Math.max(0, ax) || b.y + r < d[o + 1] + Math.min(0, ay)
					|| b.y - r > d[o + 4] + Math.max(0, ay) || b.z + r < d[o + 2] + Math.min(0, az) || b.z - r > d[o + 5] + Math.max(0, az)) {
					continue;
				}
				double along = b.vx * ux + b.vy * uy + b.vz * uz;
				if (along < speed) {
					double add = speed - along;
					b.vx += ux * add;
					b.vy += uy * add;
					b.vz += uz * add;
					island.wake();
				}
			}
		}
	}

	/**
	 * Parts that struck something hard this tick (a thud: the speed lost past what gravity explains, on a part now lying
	 * on the world) or came down into the water (a splash). Kept as {kind, heavy, x, y, z, speed (blocks a second)} for
	 * {@link RagdollBody#impacts}; the sounds and dust are the game's side's.
	 */
	private void thuds(double[] before) {
		for (int i = 0; i < parts.length; i++) {
			Body b = parts[i];
			if (gone[i] || cooldown[i] > 0) {
				cooldown[i] = Math.max(0, cooldown[i] - 1);
				continue;
			}
			double lost = Math.sqrt(sq(b.vx - before[i * 3]) + sq(b.vy - before[i * 3 + 1] - world.gravity * TICK) + sq(b.vz - before[i * 3 + 2]));
			if (lost < (heavyPart(i) ? THUD_SPEED : TAP_SPEED) || steps < SETTLING_STEPS) {
				// (a body just made settles its limbs onto the ground: not a landing)
				continue;
			}
			boolean onWorld = false;
			for (int m = 0; m < b.heldCount() && !onWorld; m++) {
				onWorld = !ours(b.heldWith(m));
			}
			if (onWorld) {
				impact(THUD, i, b.x, b.y - b.halfHeight(), b.z, lost);
				cooldown[i] = THUD_COOLDOWN;
			}
		}
	}

	/** How far a part reaches from its middle, any way it's turned. */
	private static double reach(Body b) {
		return Math.sqrt(b.hx * b.hx + b.hy * b.hy + b.hz * b.hz);
	}

	private static double sq(double v) {
		return v * v;
	}

	private void impact(int kind, int part, double x, double y, double z, double speed) {
		if (impactCount * 6 + 6 > impacts.length) {
			impacts = java.util.Arrays.copyOf(impacts, impacts.length * 2);
		}
		int o = impactCount++ * 6;
		impacts[o] = kind;
		impacts[o + 1] = heavyPart(part) ? 1 : 0;
		impacts[o + 2] = x;
		impacts[o + 3] = y;
		impacts[o + 4] = z;
		impacts[o + 5] = speed;
	}

	/** This tick's thuds and splashes: {kind, heavy (1: the trunk or a person's head), x, y, z, speed} each ({@link #THUD}, {@link #SPLASH}). */
	double[] impacts() {
		return java.util.Arrays.copyOf(impacts, impactCount * 6);
	}

	/** Whether {@code part} is the trunk (or a person's head): a heavy thud, not a limb's tap. */
	boolean heavyPart(int part) {
		return part == 0 || part == 1 && rig.shape == RagdollRig.Shape.HUMANOID;
	}

	/** A person in the water rolls over about their spine until the chest faces the bottom. */
	private void faceDown() {
		Body t = parts[0];
		double[] m = matrix(t.qx, t.qy, t.qz, t.qw);
		// the trunk's own axes in the world: up the spine (+Y at rest), out of the chest (+Z), its right (-X)
		double ux = m[1], uy = m[4], uz = m[7];
		double fy = m[5];
		if (fy <= -FACE_DOWN) {
			return;
		}
		// a turn about the spine lowers the chest by the right side's height: turn the way the right is up
		double rightY = -m[3];
		double way = rightY >= 0.0 ? 1.0 : -1.0;
		double along = t.wx * ux + t.wy * uy + t.wz * uz;
		double want = FACE_DOWN_TURN * way;
		if (way > 0 ? along < want : along > want) {
			// the whole body turns as one about the trunk's middle, so the limbs' weight doesn't hold the trunk back
			double k = want - along;
			double dx = ux * k, dy = uy * k, dz = uz * k;
			for (Body b : parts) {
				double rx = b.x - t.x, ry = b.y - t.y, rz = b.z - t.z;
				b.wx += dx;
				b.wy += dy;
				b.wz += dz;
				b.vx += dy * rz - dz * ry;
				b.vy += dz * rx - dx * rz;
				b.vz += dx * ry - dy * rx;
			}
		}
	}

	// ---------------------------------------------------------------- points <-> parts

	/** Reads back into the parts whatever moved the points since this last wrote them. */
	private void pull(RagdollBody body) {
		boolean[] refit = new boolean[parts.length];
		int n = rig.count;
		for (int i = 0; i < n; i++) {
			if (!wrote || body.x[i] != wroteX[i] || body.y[i] != wroteY[i] || body.z[i] != wroteZ[i] || body.px[i] != wrotePX[i]
				|| body.py[i] != wrotePY[i] || body.pz[i] != wrotePZ[i]) {
				refit[owner[i]] = true;
			}
		}
		for (int p = 0; p < parts.length; p++) {
			if (lowerHalf[p] && refit[p]) {
				// a lower half is placed with its upper half (the bend comes from both)
				refit[parent[p]] = true;
			}
		}
		boolean any = false;
		for (int p = 0; p < parts.length; p++) {
			if (parent[p] >= 0 && refit[parent[p]]) {
				refit[p] = true;
			}
			any |= refit[p];
		}
		if (!any) {
			return;
		}
		double[] now = new double[parts.length * 7], then = new double[parts.length * 7];
		pose(body.x, body.y, body.z, now);
		pose(body.px, body.py, body.pz, then);
		for (int p = 0; p < parts.length; p++) {
			if (!refit[p]) {
				continue;
			}
			Body b = parts[p];
			int o = p * 7;
			b.position(now[o], now[o + 1], now[o + 2]);
			b.rotation(now[o + 3], now[o + 4], now[o + 5], now[o + 6]);
			b.velocity((now[o] - then[o]) / TICK, (now[o + 1] - then[o + 1]) / TICK, (now[o + 2] - then[o + 2]) / TICK);
			// the turn from then to now: q_now * conj(q_then), as an axis times its angle, a tick's worth
			double qx = now[o + 3], qy = now[o + 4], qz = now[o + 5], qw = now[o + 6];
			double cx = -then[o + 3], cy = -then[o + 4], cz = -then[o + 5], cw = then[o + 6];
			double dw = qw * cw - qx * cx - qy * cy - qz * cz;
			double dx = qw * cx + qx * cw + qy * cz - qz * cy;
			double dy = qw * cy - qx * cz + qy * cw + qz * cx;
			double dz = qw * cz + qx * cy - qy * cx + qz * cw;
			if (dw < 0) {
				dw = -dw;
				dx = -dx;
				dy = -dy;
				dz = -dz;
			}
			double s = Math.sqrt(dx * dx + dy * dy + dz * dz);
			double angle = 2.0 * Math.atan2(s, dw);
			if (s > 1.0E-9) {
				double k = angle / s / TICK;
				b.spin(dx * k, dy * k, dz * k);
			} else {
				b.spin(0, 0, 0);
			}
		}
		if (!wrote) {
			// first fitted (made, or let go after the point physics had it): parts that are inside each other in this pose
			// may stay so until they come apart, as they may in the pose they were made in
			island.ignoreOverlapsNow();
		}
		island.wake();
	}

	/** Every part's place and turn (x, y, z, qx, qy, qz, qw) fitted to the points given. */
	private void pose(double[] x, double[] y, double[] z, double[] out) {
		float[] cur = new float[9];
		RagdollRig.frame(x, y, z, cur);
		// trunk: the turn taking the rest frame to this one, M = sum of now_i (x) rest_i over its three axes
		double[] m = new double[9];
		for (int a = 0; a < 3; a++) {
			for (int r = 0; r < 3; r++) {
				for (int c = 0; c < 3; c++) {
					m[r * 3 + c] += cur[a * 3 + r] * restFrame[a * 3 + c];
				}
			}
		}
		double[] q = quaternion(m);
		// its middle: where each of its points says it is, averaged
		double sx = 0, sy = 0, sz = 0;
		int k = 0;
		for (int i = 0; i < rig.count; i++) {
			if (owner[i] != 0) {
				continue;
			}
			sx += x[i] - (m[0] * localX[i] + m[1] * localY[i] + m[2] * localZ[i]);
			sy += y[i] - (m[3] * localX[i] + m[4] * localY[i] + m[5] * localZ[i]);
			sz += z[i] - (m[6] * localX[i] + m[7] * localY[i] + m[8] * localZ[i]);
			k++;
		}
		out[0] = sx / k;
		out[1] = sy / k;
		out[2] = sz / k;
		out[3] = q[0];
		out[4] = q[1];
		out[5] = q[2];
		out[6] = q[3];
		for (int p = 1; p < parts.length; p++) {
			if (lowerHalf[p]) {
				// (placed with its upper half)
				continue;
			}
			int from = parent[p], o = p * 7, po = from * 7;
			double[] pm = matrix(out[po + 3], out[po + 4], out[po + 5], out[po + 6]);
			double ax = out[po] + pm[0] * anchorPX[p] + pm[1] * anchorPY[p] + pm[2] * anchorPZ[p];
			double ay = out[po + 1] + pm[3] * anchorPX[p] + pm[4] * anchorPY[p] + pm[5] * anchorPZ[p];
			double az = out[po + 2] + pm[6] * anchorPX[p] + pm[7] * anchorPY[p] + pm[8] * anchorPZ[p];
			if (lowerOf[p] >= 0) {
				bent(p, pm, ax, ay, az, x, y, z, out);
				continue;
			}
			// the rest direction as the parent is turned now, and where the limb points now
			double ex = pm[0] * restDirX[p] + pm[1] * restDirY[p] + pm[2] * restDirZ[p];
			double ey = pm[3] * restDirX[p] + pm[4] * restDirY[p] + pm[5] * restDirZ[p];
			double ez = pm[6] * restDirX[p] + pm[7] * restDirY[p] + pm[8] * restDirZ[p];
			int t = tip[p];
			// the tip sits off the limb's axis by its offset from the box's middle; aim the axis, not the tip
			double dx = x[t] - ax, dy = y[t] - ay, dz = z[t] - az;
			double dl = Math.sqrt(dx * dx + dy * dy + dz * dz);
			double[] swing;
			if (dl < 1.0E-6 || Double.isNaN(dl)) {
				swing = new double[] {0, 0, 0, 1};
			} else {
				swing = arc(ex, ey, ez, dx / dl, dy / dl, dz / dl);
			}
			double[] lq = mul(swing, new double[] {out[po + 3], out[po + 4], out[po + 5], out[po + 6]});
			double[] lm = matrix(lq[0], lq[1], lq[2], lq[3]);
			out[o] = ax - (lm[0] * anchorX[p] + lm[1] * anchorY[p] + lm[2] * anchorZ[p]);
			out[o + 1] = ay - (lm[3] * anchorX[p] + lm[4] * anchorY[p] + lm[5] * anchorZ[p]);
			out[o + 2] = az - (lm[6] * anchorX[p] + lm[7] * anchorY[p] + lm[8] * anchorZ[p]);
			out[o + 3] = lq[0];
			out[o + 4] = lq[1];
			out[o + 5] = lq[2];
			out[o + 6] = lq[3];
		}
	}

	/**
	 * How far the furthest point really went this tick (blocks), or -1 if the parts were refitted since the last: what
	 * says whether the body is still, as a part buzzing in place against the ground (fast, going nowhere) is.
	 */
	double moved = -1.0;

	/**
	 * A split limb's two halves fitted to its joint ({@code a}) and its tip point: the knee (or elbow) where two halves of
	 * their lengths meet, out to the front of the leg (the back of the arm), across the body's side to side as the trunk
	 * ({@code pm}) lies now; each half turned to point along its own length, the hinge's axis that side to side.
	 */
	private void bent(int p, double[] pm, double ax, double ay, double az, double[] x, double[] y, double[] z, double[] out) {
		int c = lowerOf[p], t = tip[c];
		// the rest direction as the trunk lies now, and its side to side
		double ex = pm[0] * restDirX[p] + pm[1] * restDirY[p] + pm[2] * restDirZ[p];
		double ey = pm[3] * restDirX[p] + pm[4] * restDirY[p] + pm[5] * restDirZ[p];
		double ez = pm[6] * restDirX[p] + pm[7] * restDirY[p] + pm[8] * restDirZ[p];
		double sx = pm[0], sy = pm[3], sz = pm[6];
		double dx = x[t] - ax, dy = y[t] - ay, dz = z[t] - az;
		double dl = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double ux, uy, uz;
		if (dl < 1.0E-6 || Double.isNaN(dl)) {
			ux = ex;
			uy = ey;
			uz = ez;
		} else {
			ux = dx / dl;
			uy = dy / dl;
			uz = dz / dl;
		}
		// the hinge's axis: side to side, square to the limb
		double hd = sx * ux + sy * uy + sz * uz;
		double hx = sx - hd * ux, hy = sy - hd * uy, hz = sz - hd * uz;
		double hl = Math.sqrt(hx * hx + hy * hy + hz * hz);
		if (hl < 1.0E-4) {
			// the limb along the side to side (an arm straight out): the chest's way does
			hd = pm[2] * ux + pm[5] * uy + pm[8] * uz;
			hx = pm[2] - hd * ux;
			hy = pm[5] - hd * uy;
			hz = pm[8] - hd * uz;
			hl = Math.max(1.0E-6, Math.sqrt(hx * hx + hy * hy + hz * hz));
		}
		hx /= hl;
		hy /= hl;
		hz /= hl;
		// where the bend juts: a knee forward, an elbow back
		double way = kneeBend[p] ? 1.0 : -1.0;
		double kx = (uy * hz - uz * hy) * way, ky = (uz * hx - ux * hz) * way, kz = (ux * hy - uy * hx) * way;
		double l1 = halfLength[p], l2 = halfLength[c];
		double d = Math.max(Math.abs(l1 - l2) + 1.0E-4, Math.min(l1 + l2, Double.isNaN(dl) ? l1 + l2 : dl));
		double along = (l1 * l1 - l2 * l2 + d * d) / (2.0 * d);
		double out2 = Math.sqrt(Math.max(0.0, l1 * l1 - along * along));
		double jx = ax + ux * along + kx * out2, jy = ay + uy * along + ky * out2, jz = az + uz * along + kz * out2;
		place(p, out, ax, ay, az, jx - ax, jy - ay, jz - az, hx, hy, hz);
		double lx = x[t] - jx, ly = y[t] - jy, lz = z[t] - jz;
		if (lx * lx + ly * ly + lz * lz < 1.0E-8 || Double.isNaN(lx)) {
			lx = jx - ax;
			ly = jy - ay;
			lz = jz - az;
		}
		place(c, out, jx, jy, jz, lx, ly, lz, hx, hy, hz);
	}

	/**
	 * Part {@code p} turned so its rest direction points along {@code (dx, dy, dz)} and the body's side to side (its rest
	 * x) along {@code (hx, hy, hz)}, hung from its joint at {@code (jx, jy, jz)}.
	 */
	private void place(int p, double[] out, double jx, double jy, double jz, double dx, double dy, double dz, double hx, double hy,
		double hz) {
		double[] now = basis(dx, dy, dz, hx, hy, hz), rest = basis(restDirX[p], restDirY[p], restDirZ[p], 1, 0, 0);
		// M = now * rest^T (each basis's columns its three axes)
		double[] m = new double[9];
		for (int r = 0; r < 3; r++) {
			for (int k = 0; k < 3; k++) {
				m[r * 3 + k] = now[r] * rest[k] + now[3 + r] * rest[3 + k] + now[6 + r] * rest[6 + k];
			}
		}
		double[] q = quaternion(m);
		double[] lm = matrix(q[0], q[1], q[2], q[3]);
		int o = p * 7;
		out[o] = jx - (lm[0] * anchorX[p] + lm[1] * anchorY[p] + lm[2] * anchorZ[p]);
		out[o + 1] = jy - (lm[3] * anchorX[p] + lm[4] * anchorY[p] + lm[5] * anchorZ[p]);
		out[o + 2] = jz - (lm[6] * anchorX[p] + lm[7] * anchorY[p] + lm[8] * anchorZ[p]);
		out[o + 3] = q[0];
		out[o + 4] = q[1];
		out[o + 5] = q[2];
		out[o + 6] = q[3];
	}

	/** Three square axes (x, y, z each in turn): {@code d} itself, {@code h} made square to it, and their cross. */
	private static double[] basis(double dx, double dy, double dz, double hx, double hy, double hz) {
		double dl = Math.max(1.0E-9, Math.sqrt(dx * dx + dy * dy + dz * dz));
		dx /= dl;
		dy /= dl;
		dz /= dl;
		double hd = hx * dx + hy * dy + hz * dz;
		hx -= hd * dx;
		hy -= hd * dy;
		hz -= hd * dz;
		double hl = Math.sqrt(hx * hx + hy * hy + hz * hz);
		if (hl < 1.0E-6) {
			// any square axis
			hx = Math.abs(dx) < 0.9 ? 0 : -dz;
			hy = Math.abs(dx) < 0.9 ? -dz : 0;
			hz = Math.abs(dx) < 0.9 ? dy : dx;
			hl = Math.max(1.0E-9, Math.sqrt(hx * hx + hy * hy + hz * hz));
		}
		hx /= hl;
		hy /= hl;
		hz /= hl;
		return new double[] {dx, dy, dz, hx, hy, hz, dy * hz - dz * hy, dz * hx - dx * hz, dx * hy - dy * hx};
	}

	/**
	 * How far each knee and elbow is bent (radians, as the model's parts take them: plus carries the hanging half back),
	 * right arm, left arm, right leg, left leg; null for a body without them.
	 */
	float[] bends() {
		if (lowerOf.length < 6 || lowerOf[2] < 0) {
			return null;
		}
		float[] out = new float[4];
		for (int i = 0; i < 4; i++) {
			int c = lowerOf[2 + i];
			double angle = joints[c - 1].hingeAngle();
			out[i] = (float) (kneeBend[2 + i] ? Math.max(0.0, Math.min(BEND_MOST, angle)) : Math.max(-BEND_MOST, Math.min(0.0, angle)));
		}
		return out;
	}

	/** Puts every point where its part holds it, with its speed as the part moves it there. */
	private void push(RagdollBody body) {
		boolean was = wrote;
		double most = 0.0;
		for (int i = 0; i < rig.count; i++) {
			if (was && !body.lost(i)) {
				Body b = parts[owner[i]];
				double[] m = matrix(b.qx, b.qy, b.qz, b.qw);
				double dx = b.x + m[0] * localX[i] + m[1] * localY[i] + m[2] * localZ[i] - wroteX[i];
				double dy = b.y + m[3] * localX[i] + m[4] * localY[i] + m[5] * localZ[i] - wroteY[i];
				double dz = b.z + m[6] * localX[i] + m[7] * localY[i] + m[8] * localZ[i] - wroteZ[i];
				most = Math.max(most, dx * dx + dy * dy + dz * dz);
			}
		}
		moved = was ? Math.sqrt(most) : -1.0;
		for (int i = 0; i < rig.count; i++) {
			Body b = parts[owner[i]];
			double[] m = matrix(b.qx, b.qy, b.qz, b.qw);
			double ox = m[0] * localX[i] + m[1] * localY[i] + m[2] * localZ[i];
			double oy = m[3] * localX[i] + m[4] * localY[i] + m[5] * localZ[i];
			double oz = m[6] * localX[i] + m[7] * localY[i] + m[8] * localZ[i];
			double px = b.x + ox, py = b.y + oy, pz = b.z + oz;
			double vx = b.vx + b.wy * oz - b.wz * oy, vy = b.vy + b.wz * ox - b.wx * oz, vz = b.vz + b.wx * oy - b.wy * ox;
			body.x[i] = wroteX[i] = px;
			body.y[i] = wroteY[i] = py;
			body.z[i] = wroteZ[i] = pz;
			body.px[i] = wrotePX[i] = px - vx * TICK;
			body.py[i] = wrotePY[i] = py - vy * TICK;
			body.pz[i] = wrotePZ[i] = pz - vz * TICK;
		}
		wrote = true;
	}

	/** Forget what was written: the next step reads every part back from the points (after the point physics ran). */
	void forget() {
		wrote = false;
	}

	/** The parts are where they last put the points (nothing has moved the points since). */
	private boolean current(RagdollBody body) {
		if (!wrote) {
			return false;
		}
		for (int i = 0; i < rig.count; i++) {
			if (body.x[i] != wroteX[i] || body.y[i] != wroteY[i] || body.z[i] != wroteZ[i]) {
				return false;
			}
		}
		return true;
	}

	/** The lowest any part's box reaches, or NaN when something moved the points since the parts placed them. */
	double bottom(RagdollBody body) {
		if (!current(body)) {
			return Double.NaN;
		}
		double low = Double.MAX_VALUE;
		for (int i = 0; i < parts.length; i++) {
			if (!gone[i]) {
				// (a lost part's leftover hangs wherever: it holds nothing up)
				low = Math.min(low, parts[i].y - parts[i].halfHeight());
			}
		}
		return low;
	}

	/** Every part's eight corners (x, y, z in turn), or null when something moved the points since the parts placed them. */
	double[] corners(RagdollBody body) {
		if (!current(body)) {
			return null;
		}
		double[] out = new double[parts.length * 24];
		int o = 0;
		for (Body b : parts) {
			double[] m = matrix(b.qx, b.qy, b.qz, b.qw);
			for (int c = 0; c < 8; c++) {
				double lx = (c & 1) == 0 ? -b.hx : b.hx, ly = (c & 2) == 0 ? -b.hy : b.hy, lz = (c & 4) == 0 ? -b.hz : b.hz;
				out[o++] = b.x + m[0] * lx + m[1] * ly + m[2] * lz;
				out[o++] = b.y + m[3] * lx + m[4] * ly + m[5] * lz;
				out[o++] = b.z + m[6] * lx + m[7] * ly + m[8] * lz;
			}
		}
		return out;
	}

	// ---------------------------------------------------------------- turns

	/** A unit quaternion's rotation matrix, row by row. */
	static double[] matrix(double x, double y, double z, double w) {
		double xx = x * x, yy = y * y, zz = z * z, xy = x * y, xz = x * z, yz = y * z, wx = w * x, wy = w * y, wz = w * z;
		return new double[] {1 - 2 * (yy + zz), 2 * (xy - wz), 2 * (xz + wy), 2 * (xy + wz), 1 - 2 * (xx + zz), 2 * (yz - wx),
			2 * (xz - wy), 2 * (yz + wx), 1 - 2 * (xx + yy)};
	}

	/** A rotation matrix (rows) as a unit quaternion (x, y, z, w). */
	static double[] quaternion(double[] m) {
		double t = m[0] + m[4] + m[8];
		double x, y, z, w;
		if (t > 0) {
			double s = Math.sqrt(t + 1.0) * 2;
			w = 0.25 * s;
			x = (m[7] - m[5]) / s;
			y = (m[2] - m[6]) / s;
			z = (m[3] - m[1]) / s;
		} else if (m[0] > m[4] && m[0] > m[8]) {
			double s = Math.sqrt(1.0 + m[0] - m[4] - m[8]) * 2;
			w = (m[7] - m[5]) / s;
			x = 0.25 * s;
			y = (m[1] + m[3]) / s;
			z = (m[2] + m[6]) / s;
		} else if (m[4] > m[8]) {
			double s = Math.sqrt(1.0 + m[4] - m[0] - m[8]) * 2;
			w = (m[2] - m[6]) / s;
			x = (m[1] + m[3]) / s;
			y = 0.25 * s;
			z = (m[5] + m[7]) / s;
		} else {
			double s = Math.sqrt(1.0 + m[8] - m[0] - m[4]) * 2;
			w = (m[3] - m[1]) / s;
			x = (m[2] + m[6]) / s;
			y = (m[5] + m[7]) / s;
			z = 0.25 * s;
		}
		double l = Math.sqrt(x * x + y * y + z * z + w * w);
		return new double[] {x / l, y / l, z / l, w / l};
	}

	/** The shortest turn taking unit direction a to unit direction b. */
	static double[] arc(double ax, double ay, double az, double bx, double by, double bz) {
		double d = ax * bx + ay * by + az * bz;
		if (d < -0.999999) {
			// opposite: half a turn about any square axis
			double sx = 0, sy = -az, sz = ay;
			if (sy * sy + sz * sz < 1.0E-6) {
				sx = az;
				sy = 0;
				sz = -ax;
			}
			double l = Math.sqrt(sx * sx + sy * sy + sz * sz);
			return new double[] {sx / l, sy / l, sz / l, 0};
		}
		double cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
		double w = 1 + d;
		double l = Math.sqrt(cx * cx + cy * cy + cz * cz + w * w);
		return new double[] {cx / l, cy / l, cz / l, w / l};
	}

	/** Two turns as one: b first, then a (the quaternion product a * b). */
	static double[] mul(double[] a, double[] b) {
		return new double[] {a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1], a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
			a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3], a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]};
	}
}
