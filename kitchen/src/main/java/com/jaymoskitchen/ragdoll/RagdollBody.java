package com.jaymoskitchen.ragdoll;

import java.util.Random;

/**
 * (0.5.1) A ragdoll: the points of a {@link RagdollRig} moved by Verlet integration (each point remembers where it
 * was, and keeps going the way it was going), the sticks between them held at length, the limbs held inside their
 * cones, and every point pushed out of the blocks around it, with friction and a little bounce. Gravity pulls, the
 * body topples and folds over whatever it lands on, and lies still once it settles (it then sleeps until something
 * moves it). Positions are in world blocks.
 * <p>
 * One body is simulated in one place: a corpse's on the server (see {@code CorpseRagdolls}), a living player's on
 * their own client (see {@code LivingRagdolls}); everyone else is sent its points.
 */
public final class RagdollBody {
	/** Blocks a tick, a tick: about vanilla's falling bodies. */
	public static final float GRAVITY = 0.08F;
	/** Of a point's speed, how much survives a tick in the air, in water, in lava. */
	private static final float AIR_DRAG = 0.985F, WATER_DRAG = 0.8F, LAVA_DRAG = 0.5F;
	/** In water, a body floats up (gravity times this, the opposite way); in lava it sinks slowly. */
	private static final float WATER_LIFT = 0.25F, LAVA_SINK = 0.15F;
	/** Sliding along what it lies on: how much of the speed along the surface is lost each time a point touches. */
	private static final float FRICTION = 0.35F;
	/** How much of the speed into a surface comes back out of it (a bounce). Slow hits don't bounce. */
	private static final float BOUNCE = 0.25F, BOUNCE_MIN = 0.12F;
	/** A body lying on something loses this much of its speed each tick besides friction (limp bodies don't roll). */
	private static final float GROUND_DAMP = 0.82F;
	/**
	 * Standing on the ground ({@link #nearGround}): the ground under its middle is no further down than this share of its
	 * height (a cow's middle stands at about 0.72 of it as it sways).
	 */
	private static final float MIDDLE_OVER_GROUND = 1.0F;
	/**
	 * Resting on something, a point sliding slower than this along it (blocks a tick) stops dead: it grips the way a
	 * body does, instead of creeping down every slope and shivering where it lies.
	 */
	private static final float STATIC_SLIP = 0.012F;
	/**
	 * How much of a limb's (or the head's) swing about its joint survives a tick: dead flesh has no spring in it, so a
	 * thrown body's arms flop and come to rest instead of windmilling like a puppet's.
	 */
	private static final float JOINT_DAMP = 0.9F;
	/** A lost part (cut off before death): it weighs next to nothing, so the body is drawn about by what it still has. */
	private static final float LOST_MASS = 0.02F;
	/**
	 * A limb's middle and its tip are kept out of the trunk (humanoids): this much of the trunk's half width, from its
	 * middle, is solid; the rest of the way out a hanging arm rests against its side.
	 */
	private static final float TRUNK_SOLID_WIDTH = 0.8F;
	/** Two limbs touch at this share of their summed thickness (a little give: cloth and flesh squash). */
	private static final float LIMB_TOUCH = 0.8F;
	/** Two limbs are only kept apart beyond this share of their lengths from their roots (hips side by side do touch). */
	private static final float LIMB_ROOT_SHARE = 0.35F;
	/** Passes over the sticks, cones and blocks each step: more is stiffer. */
	private static final int ITERATIONS = 6;
	/** The furthest a point may move in one sub-step, as a share of its size, and the most sub-steps in a tick. */
	private static final float SUBSTEP_SHARE = 0.9F;
	private static final int MAX_SUBSTEPS = 14;
	/** No point moves faster than this (blocks a tick). */
	private static final float MAX_SPEED = 2.5F;
	/** Still below this speed (blocks a tick) for this many ticks, it falls asleep; asleep, it checks every so often. */
	private static final float SLEEP_SPEED = 0.004F;
	private static final int SLEEP_TICKS = 20, PROBE_EVERY = 40, FEEL_EVERY = 4;
	/** A mover (someone walking, a cart) at least this fast kicks the points it passes through, this hard. */
	private static final float KICK_SPEED = 0.03F, KICK_SHARE = 0.45F, KICK_LIFT = 0.04F;
	/** A point pressed into a block from inside it goes out of the top if that's within this much of the nearest way out. */
	private static final float PREFER_UP = 0.35F;
	/** The most speed (blocks a tick) a point keeps from being pushed out of another body: the rigid solver's 3 blocks/s. */
	private static final double BODY_POP = 0.15;
	/** (0.5.47) A chain body (a snake) sliding slower than this along what it lies on grips it (blocks a sub-step). */
	private static final float CHAIN_GRIP = 0.03F;
	/**
	 * (0.5.47) A chain body asleep wakes only when a tick moves it further than this (blocks): it may buzz a little
	 * where it's wedged. Awake and lying on something, it sleeps if no point drifted further than
	 * {@code CHAIN_SETTLE_DRIFT} in {@code CHAIN_SETTLE_TICKS}.
	 */
	private static final float CHAIN_WAKE = 0.05F, CHAIN_SETTLE_DRIFT = 0.03F;
	private static final int CHAIN_SETTLE_TICKS = 40;
	/** Further out than this (blocks) there is no world: a body there has been thrown by a fault, not by anything real. */
	static final double WORLD_END = 3.2E7;
	/**
	 * Andy (2026-12-27, a dead horse turning round on the spot, "many corpses have and keep doing this"): a body whose
	 * middle has stayed within this far (blocks, or this share of its height if that's more) for this many ticks is done falling. Whatever its limbs are still doing
	 * (shivering wedged on a step, turning on the spot), from half way there it's slowed, keeping this share of its speed
	 * each tick, and then it's laid to rest until something moves it.
	 */
	private static final double DONE_DRIFT = 0.75, DONE_CALM = 0.85;
	private static final int DONE_TICKS = 100;
	private double doneX, doneY, doneZ;
	private int doneFor;
	/** (0.5.47) How much of a stick's pull a gripping point takes, against a free one's 1. */
	private static final double GRIP_GIVE = 0.03;
	/** (0.5.24) Pinned on a table and lying on it, a body loses this much more of its speed each tick (it settles). */
	private static final float PIN_DAMP = 0.7F;

	public final RagdollRig rig;
	/** How stiff the joints are, 0 (limp) to 1 (locked: rigor, or frozen), and while locked the distance between every two points as they lay. */
	private float stiffness;
	private float[] lockLength;
	public final double[] x, y, z, px, py, pz;
	private final float[] normalY;
	private final boolean[] touching;
	/** Each point's inverse mass (see RagdollRig#mass): a light point gives more to its sticks and joints. */
	private final double[] invMass;
	/** Points at the end of parts the body has lost ({@link #setLost}): never touch anything, weigh nothing. */
	private final boolean[] lost;
	private int lostParts;
	/** Sub-steps in the tick being stepped (contacts read speeds per sub-step). */
	private int substepsNow = 1;
	private final double[] pushOut = new double[3];
	/** (0.5.47) Chain points held where they lie by their grip this sub-step (see {@link #CHAIN_GRIP}). */
	private final boolean[] gripping;
	/** (0.5.47) Where a chain body's points were when it last began a settling check (see {@link #settleChain}). */
	private double[] settleX, settleY, settleZ;
	private int settleTicks;
	private final float[] frame = new float[9];
	private final RagdollWorld.Boxes solids = new RagdollWorld.Boxes(), movers = new RagdollWorld.Boxes(), pistons = new RagdollWorld.Boxes();
	private int quiet, sleepingFor;
	private boolean asleep, grounded;
	/** Floating in water no current carries, last step: it may sleep there as on the ground ({@link #settleCheck}). */
	private boolean afloat;
	private int ticks;
	/** (0.5.24) Pinned on a table: the torso's corners stay over this rectangle (min x, min z, max x, max z). */
	private boolean pinned;
	private double pinMinX, pinMinZ, pinMaxX, pinMaxZ;
	/** (0.5.39) Held in a hand (two at most): which point each hand has hold of (-1: none), and where the hand is. */
	private final int[] gripPoint = {-1, -1};
	/**
	 * Andy (2026-12-10, of Ragdoll Deaths): "these ragdolls are so much better". Every shape but a snake is stepped as
	 * solid parts by Ragdoll Deaths' rigid-body solver ({@link RigidParts}) while it falls, lies or is kicked about free;
	 * held in a hand, pinned on a table, stiff with rigor or steered (keeling over, sliding down a wall) it keeps the point
	 * physics, and the parts take up the points again the moment it's let go.
	 */
	public static boolean solidParts = true;
	/** Whether solid bodies move on their own at all: fall reflexes and a corpse's twitches (see RigidParts#reflexes). */
	public static boolean reflexes = true;
	private RigidParts rigid;
	private boolean rigidFailed;
	/** Dead (a corpse): its limbs twitch a few times once it's down (RigidParts#twitch); a downed body's don't. */
	private boolean dead;
	private long seed = 0x5EEDL;
	private final double[] gripX = new double[2], gripY = new double[2], gripZ = new double[2];

	public RagdollBody(RagdollRig rig) {
		this.rig = rig;
		int n = rig.count;
		x = new double[n];
		y = new double[n];
		z = new double[n];
		px = new double[n];
		py = new double[n];
		pz = new double[n];
		normalY = new float[n];
		touching = new boolean[n];
		gripping = new boolean[n];
		lost = new boolean[n];
		invMass = new double[n];
		for (int i = 0; i < n; i++) {
			invMass[i] = 1.0 / rig.mass[i];
		}
	}

	/**
	 * The parts this body has lost (CorpseEntity#missing's bits: 1 head, 2 right arm, 4 left arm, 8 right leg, 16 left
	 * leg). Their points stay in the skeleton so the drawn body keeps its shape, but they stop touching the ground or
	 * walls and weigh next to nothing: an upper body cut off at the waist lies on its stump instead of standing on the
	 * legs it hasn't got, and an armless one rolls flat.
	 */
	public void setLost(int parts) {
		if (parts == lostParts) {
			return;
		}
		lostParts = parts;
		java.util.Arrays.fill(lost, false);
		for (int bit = 1; bit <= 16; bit <<= 1) {
			int p = rig.partPoint(bit);
			if (p >= 0 && (parts & bit) != 0) {
				lost[p] = true;
			}
		}
		for (int i = 0; i < rig.count; i++) {
			invMass[i] = 1.0 / (lost[i] ? LOST_MASS : rig.mass[i]);
		}
		if (rigid != null) {
			rigid.setLost(lost);
		}
		wake();
	}

	/** Whether this tick is stepped as solid parts (see {@link #solidParts}). */
	private boolean solid(float gravity) {
		if (!solidParts || rigidFailed || gravity <= 0.0F || pinned || gripPoint[0] >= 0 || gripPoint[1] >= 0 || lockLength != null
			|| rig.chain()) {
			return false;
		}
		return parts() != null;
	}

	/** The solid parts, made the first time they're wanted; null for a snake, or once the solver has failed. */
	private RigidParts parts() {
		if (rigid == null && solidParts && !rigidFailed) {
			rigid = RigidParts.of(rig);
			if (rigid == null) {
				rigidFailed = true;
			} else {
				rigid.setLost(lost);
				rigid.dead = dead;
				rigid.seed(seed);
			}
		}
		return rigidFailed ? null : rigid;
	}

	/** Stepped as solid parts last tick (its knees and elbows are where {@link #bends} says). */
	private boolean steppedSolid;

	/**
	 * How far each knee and elbow is bent (radians, plus carrying the hanging half back: a knee 0 to 89 degrees, an
	 * elbow 0 to minus that), right arm, left arm, right leg, left leg; null when the limbs are drawn straight (not a
	 * person, too small to bend, or not run as solid parts last tick).
	 */
	public float[] bends() {
		return steppedSolid && rigid != null && !rigidFailed ? rigid.bends() : null;
	}

	/** This body is dead (a corpse's): once it's down its limbs twitch a few times, weaker each time, then it lies still. */
	public void setDead(boolean dead, long seed) {
		this.dead = dead;
		this.seed = seed;
		if (rigid != null) {
			rigid.dead = dead;
			rigid.seed(seed);
		}
	}

	public int lostParts() {
		return lostParts;
	}

	/** Whether point {@code i} is the end of a lost part (see {@link #setLost}). */
	public boolean lost(int i) {
		return lost[i];
	}

	// ---------------------------------------------------------------- building

	/**
	 * Standing as the living body stood: feet at the given spot, facing {@code yaw} (degrees, as Minecraft's). Its
	 * feet rest on the ground there, not sunk into it to their middles: pushed out of the ground on the first step, they
	 * would throw the whole body up into the air.
	 */
	public static RagdollBody standing(RagdollRig rig, double fx, double fy, double fz, float yaw) {
		RagdollBody body = new RagdollBody(rig);
		float s = (float) Math.sin(Math.toRadians(yaw)), c = (float) Math.cos(Math.toRadians(yaw));
		float lift = 0.0F;
		for (int i = 0; i < rig.count; i++) {
			lift = Math.max(lift, rig.radius[i] - rig.restY[i]);
		}
		for (int i = 0; i < rig.count; i++) {
			float bx = rig.restX[i], bz = rig.restZ[i];
			body.x[i] = body.px[i] = fx + bx * c - bz * s;
			body.y[i] = body.py[i] = fy + rig.restY[i] + lift;
			body.z[i] = body.pz[i] = fz + bx * s + bz * c;
		}
		return body;
	}

	/**
	 * (0.5.53) Held as a carried body is drawn (client CorpseRenderer), so a body let go of, dropped or thrown falls from
	 * the pose it was seen in rather than snapping into a lying one first. Andy: "thrown mobs should stop snapping to a
	 * pose, and instead keep the ragdoll, so they fall how they fall". {@code (hx, hy, hz)} is where it's held (the
	 * corpse's spot), {@code carrierYaw} the way the carrier faces.
	 * <ul>
	 * <li>In one hand ({@code inHand}): standing facing the carrier's way, turned head up about its neck, which is at the
	 * hand ({@code neckFront} of its length forward, {@code neckUp} of its height up), the rest hanging below.</li>
	 * <li>Across the arms, a tall body (a humanoid): on its back, head to the carrier's right, arms hanging straight down
	 * and legs as far down as they go, its spine at the carry height.</li>
	 * <li>Across the arms, anything else: belly down, facing the carrier's right, let down by a little over half its
	 * height, legs hanging straight down and the head drooping.</li>
	 * </ul>
	 */
	public static RagdollBody held(RagdollRig rig, double hx, double hy, double hz, float carrierYaw, boolean inHand,
		float neckFront, float neckUp) {
		RagdollBody body = new RagdollBody(rig);
		int n = rig.count;
		float[] bx = rig.restX.clone(), by = rig.restY.clone(), bz = rig.restZ.clone();
		double s = Math.sin(Math.toRadians(carrierYaw)), c = Math.cos(Math.toRadians(carrierYaw));
		// the carrier's forward and right in the world
		double fX = -s, fZ = c, rX = -c, rZ = -s;
		float h = rig.height;
		boolean humanoid = rig.shape == RagdollRig.Shape.HUMANOID;
		boolean tall = humanoid || rig.shape != RagdollRig.Shape.QUADRUPED && h > rig.width * 1.1F;
		// the body's own left (+x), up (+y) and front (+z) as directions in the world, and where its feet go
		double[] left, up, front;
		double ox, oy, oz;
		if (inHand) {
			left = new double[] {c, 0.0, s};
			up = new double[] {-fX, 0.0, -fZ};
			front = new double[] {0.0, 1.0, 0.0};
			double neckY = h * neckUp, neckZ = Math.max(rig.width, 0.2F) * neckFront;
			ox = hx - neckY * up[0];
			oy = hy - neckZ;
			oz = hz - neckY * up[2];
		} else if (tall) {
			if (humanoid) {
				// limp on its back: arms straight down behind it, legs back as far as they go, head thrown back
				hangBack(bx, by, bz, RagdollRig.R_SHOULDER, RagdollRig.R_HAND, Math.PI / 2.0);
				hangBack(bx, by, bz, RagdollRig.L_SHOULDER, RagdollRig.L_HAND, Math.PI / 2.0);
				hangBack(bx, by, bz, RagdollRig.R_HIP, RagdollRig.R_FOOT, RagdollRig.HELD_LEG_HANG);
				hangBack(bx, by, bz, RagdollRig.L_HIP, RagdollRig.L_FOOT, RagdollRig.HELD_LEG_HANG);
				hangBack(bx, by, bz, RagdollRig.NECK, RagdollRig.HEAD, Math.PI - RagdollRig.HELD_HEAD_BACK);
			}
			left = new double[] {-fX, 0.0, -fZ};
			up = new double[] {rX, 0.0, rZ};
			front = new double[] {0.0, 1.0, 0.0};
			ox = hx - rX * h * 0.5;
			oy = hy;
			oz = hz - rZ * h * 0.5;
		} else {
			if (rig.shape == RagdollRig.Shape.QUADRUPED) {
				// the head droops over the arms
				float dy = by[RagdollRig.MUZZLE] - by[RagdollRig.SNOUT], dz = bz[RagdollRig.MUZZLE] - bz[RagdollRig.SNOUT];
				float length = (float) Math.sqrt(dy * dy + dz * dz);
				by[RagdollRig.MUZZLE] = by[RagdollRig.SNOUT] - length * (float) Math.sin(HELD_HEAD_DROOP);
				bz[RagdollRig.MUZZLE] = bz[RagdollRig.SNOUT] + length * (float) Math.cos(HELD_HEAD_DROOP);
			}
			left = new double[] {fX, 0.0, fZ};
			up = new double[] {0.0, 1.0, 0.0};
			front = new double[] {rX, 0.0, rZ};
			ox = hx;
			oy = hy - h * 0.55;
			oz = hz;
		}
		for (int i = 0; i < n; i++) {
			body.x[i] = body.px[i] = ox + bx[i] * left[0] + by[i] * up[0] + bz[i] * front[0];
			body.y[i] = body.py[i] = oy + bx[i] * left[1] + by[i] * up[1] + bz[i] * front[1];
			body.z[i] = body.pz[i] = oz + bx[i] * left[2] + by[i] * up[2] + bz[i] * front[2];
		}
		return body;
	}

	/** (0.5.53) How far a carried animal's head droops below level (radians): inside the muzzle's cone. */
	private static final double HELD_HEAD_DROOP = 0.6;

	/**
	 * (0.5.53) Turns a limb (or the head) about its root, in the body's own up-front plane, to {@code angle} (radians)
	 * from straight down along the body toward its back (so pi / 2 is straight out behind it, pi straight up).
	 */
	private static void hangBack(float[] bx, float[] by, float[] bz, int root, int tip, double angle) {
		float dx = bx[tip] - bx[root], dy = by[tip] - by[root], dz = bz[tip] - bz[root];
		float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		bx[tip] = bx[root];
		by[tip] = by[root] - length * (float) Math.cos(angle);
		bz[tip] = bz[root] - length * (float) Math.sin(angle);
	}

	/**
	 * Lying on the ground at the given spot (its middle there, the ground at {@code fy}), along {@code yaw} (the way its
	 * head points), face up or down, limbs splayed a little: how a body lies after it's been set down or carried.
	 */
	public static RagdollBody lying(RagdollRig rig, double fx, double fy, double fz, float yaw, boolean faceUp, long seed) {
		return lying(rig, fx, fy, fz, yaw, faceUp, seed, null);
	}

	/**
	 * As above; a four-legged body lies with its right side up ({@code rightUp} true) or its left, not whichever its seed
	 * picks (null): Andy (2026-12-01), an animal rolled over from the body menu ends on its other side.
	 */
	public static RagdollBody lying(RagdollRig rig, double fx, double fy, double fz, float yaw, boolean faceUp, long seed,
		Boolean rightUp) {
		RagdollBody body = new RagdollBody(rig);
		Random random = new Random(seed);
		int n = rig.count;
		float[] bx = new float[n], by = new float[n], bz = new float[n];
		for (int i = 0; i < n; i++) {
			bx[i] = rig.restX[i];
			by[i] = rig.restY[i];
			bz[i] = rig.restZ[i];
		}
		if (rig.shape == RagdollRig.Shape.HUMANOID) {
			// arms and legs out to the sides, each its own way (in the body's own plane, before it's laid down)
			splay(bx, by, RagdollRig.R_SHOULDER, RagdollRig.R_HAND, -(0.2F + random.nextFloat() * 1.3F));
			splay(bx, by, RagdollRig.L_SHOULDER, RagdollRig.L_HAND, 0.2F + random.nextFloat() * 1.3F);
			splay(bx, by, RagdollRig.R_HIP, RagdollRig.R_FOOT, -(0.05F + random.nextFloat() * 0.4F));
			splay(bx, by, RagdollRig.L_HIP, RagdollRig.L_FOOT, 0.05F + random.nextFloat() * 0.4F);
			// head lolled to one side
			splay(bx, by, RagdollRig.NECK, RagdollRig.HEAD, (random.nextFloat() - 0.5F) * 1.2F);
		} else if (rig.chain()) {
			// (0.5.47) a snake laid down in a lazy S, each joint turned a little from the last
			float heading = 0.0F, turn = (random.nextFloat() - 0.5F) * 0.8F;
			float px0 = (bx[RagdollRig.BOTTOM_RIGHT] + bx[RagdollRig.BOTTOM_LEFT]) * 0.5F;
			float pz0 = (bz[RagdollRig.BOTTOM_RIGHT] + bz[RagdollRig.BOTTOM_LEFT]) * 0.5F;
			for (int i = RagdollRig.CHAIN_FIRST; i < n; i++) {
				// rest joints lie in a straight line back along -Z
				float seg = rig.restZ[i == RagdollRig.CHAIN_FIRST ? RagdollRig.BOTTOM_RIGHT : i - 1] - rig.restZ[i];
				heading += turn;
				if (Math.abs(heading) > 0.9F || random.nextFloat() < 0.25F) {
					turn = -Math.signum(heading) * (0.2F + random.nextFloat() * 0.35F);
				}
				px0 += (float) Math.sin(heading) * seg;
				pz0 -= (float) Math.cos(heading) * seg;
				bx[i] = px0;
				bz[i] = pz0;
			}
		}
		// a humanoid lies down (its up turns to the yaw, its front to the sky or the ground); a four-legged body rolls
		// onto its side; either way it's then turned to face along the yaw
		float minY = Float.MAX_VALUE;
		float[] wx = new float[n], wy = new float[n], wz = new float[n];
		boolean humanoid = rig.shape == RagdollRig.Shape.HUMANOID;
		boolean side = random.nextBoolean();
		if (rightUp != null) {
			side = rightUp;
		}
		for (int i = 0; i < n; i++) {
			float lx, ly, lz;
			if (humanoid) {
				// tipped onto its back or front: up (y) becomes the yaw direction (z), forward (z) up or down (a
				// quarter turn about x, and face up also a half turn about the new length)
				lx = faceUp ? -bx[i] : bx[i];
				ly = faceUp ? bz[i] : -bz[i];
				lz = by[i] - rig.height * 0.5F;
			} else if (rig.shape == RagdollRig.Shape.QUADRUPED) {
				// on its side: up (y) becomes sideways (x), right (-x) becomes up or down
				lx = side ? by[i] - rig.height * 0.3F : -(by[i] - rig.height * 0.3F);
				ly = side ? -bx[i] : bx[i];
				lz = bz[i];
			} else {
				lx = bx[i];
				ly = by[i];
				lz = bz[i];
			}
			wx[i] = lx;
			wy[i] = ly;
			wz[i] = lz;
			minY = Math.min(minY, ly - rig.radius[i]);
		}
		float s = (float) Math.sin(Math.toRadians(yaw)), c = (float) Math.cos(Math.toRadians(yaw));
		for (int i = 0; i < n; i++) {
			body.x[i] = body.px[i] = fx + wx[i] * c - wz[i] * s;
			body.y[i] = body.py[i] = fy + wy[i] - minY;
			body.z[i] = body.pz[i] = fz + wx[i] * s + wz[i] * c;
		}
		return body;
	}

	/**
	 * A body laid out {@link #lying} where something died lying ({@link #slump}): each limb (and the head) is raised off the
	 * ground between these angles (radians) about where it joins the trunk, and swung this far either way round it, then
	 * let fall; the whole body is lifted this share of its height.
	 */
	private static final double SLUMP_RAISE_LEAST = 0.35, SLUMP_RAISE_MOST = 1.1, SLUMP_SWING = 0.6, SLUMP_LIFT = 0.03;

	/**
	 * Andy (2026-12-26: "most corpses sit flat where they died unless acted upon otherwise"): someone downed and finished
	 * where they lay, or dying crawling or asleep, started laid out in {@link #lying}'s stiff pose, still, and stayed exactly
	 * so: nothing moved it, so the physics never had it. Now each limb and the head (an animal's legs and head) is lifted off
	 * the ground its own way and let go, so the body goes limp there: its arms and legs drop and land however they fall, as
	 * a body falling does. Before it's stepped; a box or a snake is only lifted.
	 */
	public RagdollBody slump(long seed) {
		int[][] limbs = switch (rig.shape) {
			case HUMANOID -> new int[][] {{RagdollRig.R_SHOULDER, RagdollRig.R_HAND}, {RagdollRig.L_SHOULDER, RagdollRig.L_HAND},
				{RagdollRig.R_HIP, RagdollRig.R_FOOT}, {RagdollRig.L_HIP, RagdollRig.L_FOOT}, {RagdollRig.NECK, RagdollRig.HEAD}};
			case QUADRUPED -> new int[][] {{RagdollRig.FRONT_RIGHT, RagdollRig.FR_FOOT}, {RagdollRig.FRONT_LEFT, RagdollRig.FL_FOOT},
				{RagdollRig.BACK_RIGHT, RagdollRig.BR_FOOT}, {RagdollRig.BACK_LEFT, RagdollRig.BL_FOOT}, {RagdollRig.SNOUT, RagdollRig.MUZZLE}};
			case BOX, CHAIN -> new int[0][];
		};
		double lift = SLUMP_LIFT * rig.height;
		for (int i = 0; i < rig.count; i++) {
			y[i] += lift;
			py[i] += lift;
		}
		Random random = new Random(seed ^ 0x51D4L);
		for (int[] limb : limbs) {
			int root = limb[0], tip = limb[1];
			if (lost[tip]) {
				continue;
			}
			double dx = x[tip] - x[root], dy = y[tip] - y[root], dz = z[tip] - z[root];
			double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
			double flat = Math.sqrt(dx * dx + dz * dz);
			if (length < 1.0E-4 || flat < 1.0E-4) {
				continue;
			}
			// its way along the ground, swung round a little, then tipped up off it
			double turn = (random.nextDouble() * 2.0 - 1.0) * SLUMP_SWING;
			double c = Math.cos(turn), s = Math.sin(turn);
			double hx = (dx * c - dz * s) / flat, hz = (dx * s + dz * c) / flat;
			double raise = Math.max(Math.asin(Math.clamp(dy / length, -1.0, 1.0)),
				SLUMP_RAISE_LEAST + random.nextDouble() * (SLUMP_RAISE_MOST - SLUMP_RAISE_LEAST));
			x[tip] = px[tip] = x[root] + hx * Math.cos(raise) * length;
			y[tip] = py[tip] = y[root] + Math.sin(raise) * length;
			z[tip] = pz[tip] = z[root] + hz * Math.cos(raise) * length;
		}
		wake();
		return this;
	}

	/** Swings a limb's tip round its root in the body's own plane (about its forward axis) by {@code angle}. */
	private static void splay(float[] bx, float[] by, int root, int tip, float angle) {
		float dx = bx[tip] - bx[root], dy = by[tip] - by[root];
		float s = (float) Math.sin(angle), c = (float) Math.cos(angle);
		bx[tip] = bx[root] + dx * c - dy * s;
		by[tip] = by[root] + dx * s + dy * c;
	}

	/** A copy of these points (same rig), as they are now, moving as they were. */
	public RagdollBody copy() {
		RagdollBody body = new RagdollBody(rig);
		System.arraycopy(x, 0, body.x, 0, x.length);
		System.arraycopy(y, 0, body.y, 0, y.length);
		System.arraycopy(z, 0, body.z, 0, z.length);
		System.arraycopy(px, 0, body.px, 0, px.length);
		System.arraycopy(py, 0, body.py, 0, py.length);
		System.arraycopy(pz, 0, body.pz, 0, pz.length);
		body.setLost(lostParts);
		return body;
	}

	// ---------------------------------------------------------------- pushing it about

	/** Locks the joints: 0 limp, 1 as stiff as they go (limbs held near where they lie, a blow moving the whole body). */
	public void setStiffness(float stiffness) {
		this.stiffness = Math.max(0.0F, Math.min(1.0F, stiffness));
		if (this.stiffness < 0.5F) {
			lockLength = null;
		} else if (lockLength == null) {
			// set as it lies: every point held where it is against every other
			int n = rig.count;
			lockLength = new float[n * n];
			for (int i = 0; i < n; i++) {
				for (int j = i + 1; j < n; j++) {
					double dx = x[i] - x[j], dy = y[i] - y[j], dz = z[i] - z[j];
					lockLength[i * n + j] = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
				}
			}
		}
	}

	/** Holds every pair of points at the distance they were locked at (a stiff body moves as one piece). */
	private void lock() {
		int n = rig.count;
		for (int i = 0; i < n; i++) {
			for (int j = i + 1; j < n; j++) {
				double dx = x[j] - x[i], dy = y[j] - y[i], dz = z[j] - z[i];
				double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (length < 1.0E-6) {
					continue;
				}
				double k = (length - lockLength[i * n + j]) / length * 0.5;
				x[i] += dx * k;
				y[i] += dy * k;
				z[i] += dz * k;
				x[j] -= dx * k;
				y[j] -= dy * k;
				z[j] -= dz * k;
			}
		}
	}

	public float stiffness() {
		return stiffness;
	}

	/** Adds a speed (blocks a tick) to the whole body. */
	public void shove(double vx, double vy, double vz) {
		for (int i = 0; i < rig.count; i++) {
			px[i] -= vx;
			py[i] -= vy;
			pz[i] -= vz;
		}
		if (rigid != null && vx * vx + vy * vy + vz * vz > RigidParts.FALL_AGAIN * RigidParts.FALL_AGAIN) {
			// knocked flying again: thrown arms and all
			rigid.fallAgain();
		}
		wake();
	}

	/**
	 * Takes this speed along the ground (blocks a tick) from the whole body: something holds it back. Unlike a {@link #shove}, that
	 * doesn't wake it: what only ever slows a body lets it come to rest.
	 */
	public void brake(double vx, double vz) {
		for (int i = 0; i < rig.count; i++) {
			px[i] += vx;
			pz[i] += vz;
		}
	}

	/**
	 * Adds a speed (blocks a tick) to one point (a blast throwing each part its own way, harder the nearer it is, which
	 * tumbles the body).
	 */
	public void shovePoint(int i, double vx, double vy, double vz) {
		if (i < 0 || i >= rig.count || Double.isNaN(x[i])) {
			return;
		}
		px[i] -= vx;
		py[i] -= vy;
		pz[i] -= vz;
		if (rigid != null && vx * vx + vy * vy + vz * vz > RigidParts.FALL_AGAIN * RigidParts.FALL_AGAIN) {
			rigid.fallAgain();
		}
		wake();
	}

	/**
	 * What the body struck last tick: {kind (0 a thud on the world, 1 a splash into water), heavy (1: the trunk or a
	 * person's head), x, y, z, speed (blocks a second)} each; empty unless it moved as solid parts.
	 */
	public double[] impacts() {
		return steppedSolid && rigid != null && !rigidFailed ? rigid.impacts() : NO_IMPACTS;
	}

	private static final double[] NO_IMPACTS = new double[0];

	/** Sets the whole body's speed (blocks a tick), keeping how its parts move against each other. */
	public void setSpeed(double vx, double vy, double vz) {
		double[] v = speed();
		shove(vx - v[0], vy - v[1], vz - v[2]);
	}

	/**
	 * A blow at a point: the nearest part takes it all, the rest of the body some of it, so the body turns as it goes
	 * (a punch to the head snaps it back, a hit low sweeps the legs out).
	 */
	public void hit(double hx, double hy, double hz, double vx, double vy, double vz, float share) {
		int nearest = nearest(hx, hy, hz);
		double rest = share + (1.0 - share) * stiffness;
		for (int i = 0; i < rig.count; i++) {
			double k = i == nearest ? 1.0 : rest;
			px[i] -= vx * k;
			py[i] -= vy * k;
			pz[i] -= vz * k;
		}
		if (parts() != null) {
			// solid parts: the part struck takes the blow, and turns the trunk it hangs from as a stick would have
			rigid.struck(nearest, vx * (1.0 - rest), vy * (1.0 - rest), vz * (1.0 - rest));
		}
		wake();
	}

	/** Moves the whole body, as it lies, without changing its speed. */
	public void translate(double dx, double dy, double dz) {
		for (int i = 0; i < rig.count; i++) {
			x[i] += dx;
			y[i] += dy;
			z[i] += dz;
			px[i] += dx;
			py[i] += dy;
			pz[i] += dz;
		}
	}

	/** Every point at rest where it is now (no speed). */
	public void stop() {
		System.arraycopy(x, 0, px, 0, x.length);
		System.arraycopy(y, 0, py, 0, y.length);
		System.arraycopy(z, 0, pz, 0, z.length);
	}

	/**
	 * (0.5.24) Pins the body on a table top (min x, min z, max x, max z): its torso can't leave the top, so it can't
	 * roll or be knocked off, though its limbs and head still hang and flop over the edges.
	 */
	public void pin(double minX, double minZ, double maxX, double maxZ) {
		pinned = true;
		pinMinX = minX;
		pinMinZ = minZ;
		pinMaxX = maxX;
		pinMaxZ = maxZ;
		wake();
	}

	public void unpin() {
		pinned = false;
	}

	public boolean pinned() {
		return pinned;
	}

	/**
	 * (0.5.39) {@code hand} (0 or 1) has hold of {@code point}, at {@code (hx, hy, hz)}: the point goes where the hand is
	 * and the rest of the body hangs and drags from it over whatever it lies on. Taken hold of just now, it's put in the
	 * hand at once, not flung there.
	 */
	public void grip(int hand, int point, double hx, double hy, double hz) {
		if (gripPoint[hand] != point) {
			gripPoint[hand] = point;
			x[point] = px[point] = hx;
			y[point] = py[point] = hy;
			z[point] = pz[point] = hz;
		}
		gripX[hand] = hx;
		gripY[hand] = hy;
		gripZ[hand] = hz;
		wake();
	}

	/**
	 * Andy (2026-12-26, a wolf's body he held out in front of him and let go of landing on a roof, and a villager he dragged
	 * flying off across the yard: "ragdolls fly all over unrealistically sometimes"): a hand holding a body (dragging it, or
	 * holding it out in front) moves its point at most this fast (blocks a tick, about a hard swing of the arm). The hand
	 * itself went wherever the view put it: turning on the spot with a body held out two blocks ahead swept it round faster
	 * than anyone can swing anything, and it flew on with that speed when let go.
	 */
	public static final double HAND_SPEED = 0.45;
	/**
	 * Let go of from a hand, no part keeps more than this speed (blocks a tick) against the body as a whole: the swing it
	 * hung in is let go of with it, not flung on (it still moves on as a whole, as it was moving or as it was thrown).
	 */
	public static final double LET_GO_SWING = 0.15;

	/**
	 * {@code hand} holding {@code point} (dragging the body, or holding it out), the hand at {@code (hx, hy, hz)}: as
	 * {@link #grip}, but once held the point follows the hand no faster than {@link #HAND_SPEED}.
	 */
	public void swing(int hand, int point, double hx, double hy, double hz) {
		if (gripPoint[hand] == point) {
			double dx = hx - gripX[hand], dy = hy - gripY[hand], dz = hz - gripZ[hand];
			double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (d > HAND_SPEED) {
				double k = HAND_SPEED / d;
				hx = gripX[hand] + dx * k;
				hy = gripY[hand] + dy * k;
				hz = gripZ[hand] + dz * k;
			}
		}
		grip(hand, point, hx, hy, hz);
	}

	/** A kick to one point (blocks a tick): a hand or foot thrashing, the rest only dragged after it. */
	public void kick(int point, double vx, double vy, double vz) {
		px[point] -= vx;
		py[point] -= vy;
		pz[point] -= vz;
		wake();
	}

	/** Held in one hand only: the second hand lets go of whatever it had. */
	public void gripOne() {
		gripPoint[1] = -1;
	}

	/**
	 * (0.5.39) Let go of with both hands: it falls and slides as it was moving, but its parts keep no more than
	 * {@link #LET_GO_SWING} of the swing they hung in against the whole body.
	 */
	public void release() {
		boolean held = gripped();
		gripPoint[0] = gripPoint[1] = -1;
		if (held) {
			calmSwing(LET_GO_SWING);
		}
	}

	/** Each point's speed against the whole body's held to {@code most} (blocks a tick), the body's own speed kept. */
	public void calmSwing(double most) {
		double[] v = speed();
		for (int i = 0; i < rig.count; i++) {
			double rx = x[i] - px[i] - v[0], ry = y[i] - py[i] - v[1], rz = z[i] - pz[i] - v[2];
			double r = Math.sqrt(rx * rx + ry * ry + rz * rz);
			if (r > most) {
				double k = most / r;
				px[i] = x[i] - v[0] - rx * k;
				py[i] = y[i] - v[1] - ry * k;
				pz[i] = z[i] - v[2] - rz * k;
			}
		}
	}

	public boolean gripped() {
		return gripPoint[0] >= 0 || gripPoint[1] >= 0;
	}

	/** (0.5.39) Held points stay in their hands, whatever the sticks and blocks say. */
	private void hold() {
		for (int h = 0; h < 2; h++) {
			int p = gripPoint[h];
			if (p >= 0) {
				x[p] = gripX[h];
				y[p] = gripY[h];
				z[p] = gripZ[h];
			}
		}
	}

	public void wake() {
		asleep = false;
		quiet = 0;
		doneFor = 0;
	}

	/** Still and asleep where it is now: a body put somewhere to rest that the physics wouldn't settle (see WallSlump). */
	public void settle() {
		stop();
		asleep = true;
		sleepingFor = 0;
	}

	public boolean asleep() {
		return asleep;
	}

	/** Something of it touched the ground (anything it could lie on) last tick. */
	public boolean grounded() {
		return grounded;
	}

	/** As {@link #grounded}, but a body crumpled onto its own legs in mid-air doesn't count: something else is under it. */
	public boolean landed() {
		return grounded && (!steppedSolid || rigid == null || rigid.landed());
	}

	/**
	 * It stands on the ground: some part of it is on the top of a block (one it was near last step), or above it by no
	 * more than {@code share} of its own radius, and its middle is over the ground too, not out over a drop with only
	 * a foot left on the edge. A body steered without gravity (KeelOver) stands right on the ground without ever
	 * pressing into it, so it never counts as {@link #grounded}.
	 */
	public boolean nearGround(float share) {
		double[] d = solids.data;
		double[] m = middle();
		boolean over = false;
		for (int b = 0; b < solids.size && !over; b++) {
			int o = b * 9;
			over = m[0] >= d[o] && m[0] <= d[o + 3] && m[2] >= d[o + 2] && m[2] <= d[o + 5] && d[o + 4] <= m[1]
				&& d[o + 4] >= m[1] - rig.height * MIDDLE_OVER_GROUND;
		}
		if (!over) {
			return false;
		}
		for (int i = 0; i < rig.count; i++) {
			if (lost[i]) {
				continue;
			}
			float r = rig.radius[i];
			double under = y[i] - r;
			for (int b = 0; b < solids.size; b++) {
				int o = b * 9;
				if (x[i] >= d[o] && x[i] <= d[o + 3] && z[i] >= d[o + 2] && z[i] <= d[o + 5] && under >= d[o + 4] - r
					&& under <= d[o + 4] + r * share) {
					return true;
				}
			}
		}
		return false;
	}

	public int nearest(double hx, double hy, double hz) {
		int best = 0;
		double bestD = Double.MAX_VALUE;
		for (int i = 0; i < rig.count; i++) {
			if (lost[i]) {
				continue;
			}
			double dx = x[i] - hx, dy = y[i] - hy, dz = z[i] - hz;
			double d = dx * dx + dy * dy + dz * dz;
			if (d < bestD) {
				bestD = d;
				best = i;
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- reading it

	/** The middle of the torso (the average of its four corners). */
	/** A person floating: the trunk lifts this much more than the rest, the head this much, hands and feet this much (they hang). */
	private static final double FLOAT_TRUNK = 1.4, FLOAT_HEAD = 0.5, FLOAT_ENDS = 0.15;
	/** And the side that turns them over lifts this much more, until the chest faces down past {@link #FACE_DOWN}. */
	private static final double FLOAT_ROLL = 0.9, FACE_DOWN = 0.75;

	/**
	 * Andy's Visceral pick (2026-12-01): "bodies float face down". A person's body in water: how much each point floats
	 * (times {@link #WATER_LIFT}). The trunk floats high and the arms, legs and head hang under it, and one side lifts more
	 * than the other, rolling the body over until its chest faces the bottom. Null (all alike) for any other shape, or a
	 * body with its trunk out of the water.
	 */
	private double[] floating(int[] fluid) {
		if (rig.shape != RagdollRig.Shape.HUMANOID || x.length <= RagdollRig.CHEST) {
			return null;
		}
		boolean wet = false;
		for (int i : new int[] {RagdollRig.CHEST, RagdollRig.R_SHOULDER, RagdollRig.L_SHOULDER, RagdollRig.R_HIP, RagdollRig.L_HIP}) {
			wet |= fluid[i] == RagdollWorld.WATER;
		}
		if (!wet) {
			return null;
		}
		double[] lift = new double[x.length];
		java.util.Arrays.fill(lift, FLOAT_TRUNK);
		lift[RagdollRig.HEAD] = FLOAT_HEAD;
		lift[RagdollRig.R_HAND] = lift[RagdollRig.L_HAND] = lift[RagdollRig.R_FOOT] = lift[RagdollRig.L_FOOT] = FLOAT_ENDS;
		// the spine (hips to neck) and across (left shoulder to right); the chest faces spine x across
		double sx = x[RagdollRig.NECK] - (x[RagdollRig.R_HIP] + x[RagdollRig.L_HIP]) * 0.5;
		double sy = y[RagdollRig.NECK] - (y[RagdollRig.R_HIP] + y[RagdollRig.L_HIP]) * 0.5;
		double sz = z[RagdollRig.NECK] - (z[RagdollRig.R_HIP] + z[RagdollRig.L_HIP]) * 0.5;
		double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
		if (sl < 1.0E-4) {
			return lift;
		}
		sx /= sl;
		sy /= sl;
		sz /= sl;
		double ax = x[RagdollRig.R_SHOULDER] - x[RagdollRig.L_SHOULDER], ay = y[RagdollRig.R_SHOULDER] - y[RagdollRig.L_SHOULDER];
		double az = z[RagdollRig.R_SHOULDER] - z[RagdollRig.L_SHOULDER];
		double cx = sy * az - sz * ay, cy = sz * ax - sx * az, cz = sx * ay - sy * ax;
		double cl = Math.sqrt(cx * cx + cy * cy + cz * cz);
		if (cl < 1.0E-4 || cy / cl <= -FACE_DOWN) {
			return lift;
		}
		cx /= cl;
		cy /= cl;
		cz /= cl;
		// turning about the spine: how the chest's height and the right side's height change for a turn one way
		double chestTurn = sz * cx - sx * cz;
		double rightTurn = sz * ax - sx * az;
		double way = Math.abs(chestTurn) < 1.0E-3 ? 1.0 : -Math.signum(chestTurn);
		boolean liftRight = way * rightTurn > 0.0;
		// one side lifts and the other is drawn under (at the surface the lifted side comes out of the water and stops lifting)
		int shoulder = liftRight ? RagdollRig.R_SHOULDER : RagdollRig.L_SHOULDER, hip = liftRight ? RagdollRig.R_HIP : RagdollRig.L_HIP;
		int under = liftRight ? RagdollRig.L_SHOULDER : RagdollRig.R_SHOULDER, underHip = liftRight ? RagdollRig.L_HIP : RagdollRig.R_HIP;
		lift[shoulder] += FLOAT_ROLL;
		lift[hip] += FLOAT_ROLL;
		lift[under] -= FLOAT_ROLL * 4.0;
		lift[underHip] -= FLOAT_ROLL * 4.0;
		return lift;
	}

	public double[] middle() {
		double mx = 0, my = 0, mz = 0;
		for (int i = 0; i < 4; i++) {
			mx += x[i];
			my += y[i];
			mz += z[i];
		}
		return new double[] {mx / 4, my / 4, mz / 4};
	}

	/** The whole body's speed (blocks a tick): the average of its points'. */
	public double[] speed() {
		double vx = 0, vy = 0, vz = 0;
		for (int i = 0; i < rig.count; i++) {
			vx += x[i] - px[i];
			vy += y[i] - py[i];
			vz += z[i] - pz[i];
		}
		int n = rig.count;
		return new double[] {vx / n, vy / n, vz / n};
	}

	/** The box the whole body fills: min x y z, max x y z. */
	public double[] bounds() {
		double[] out = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE,
			-Double.MAX_VALUE};
		for (int i = 0; i < rig.count; i++) {
			if (lost[i]) {
				continue;
			}
			float r = rig.radius[i];
			out[0] = Math.min(out[0], x[i] - r);
			out[1] = Math.min(out[1], y[i] - r);
			out[2] = Math.min(out[2], z[i] - r);
			out[3] = Math.max(out[3], x[i] + r);
			out[4] = Math.max(out[4], y[i] + r);
			out[5] = Math.max(out[5], z[i] + r);
		}
		return out;
	}

	/** The lowest any part reaches (its underside). */
	public double bottom() {
		if (rigid != null && !rigidFailed) {
			// lying as solid parts: the lowest box corner (the points' spheres are rounder and bigger than the boxes)
			double solid = rigid.bottom(this);
			if (!Double.isNaN(solid)) {
				return solid;
			}
		}
		double low = Double.MAX_VALUE;
		for (int i = 0; i < rig.count; i++) {
			if (!lost[i]) {
				low = Math.min(low, y[i] - rig.radius[i]);
			}
		}
		return low;
	}

	/**
	 * The lowest the torso reaches (the undersides of its shoulders and hips, never below {@link #bottom}): what the body
	 * rests its weight on. Draped over a ledge, the legs hang down its side while the torso lies on top, so this is the
	 * ledge's top where {@link #bottom} is the foot of it.
	 */
	public double torsoBottom() {
		double low = Double.MAX_VALUE;
		for (int i = 0; i < 4; i++) {
			if (!lost[i]) {
				low = Math.min(low, y[i] - rig.radius[i]);
			}
		}
		double whole = bottom();
		return low == Double.MAX_VALUE ? whole : Math.max(low, whole);
	}

	/**
	 * The corners of the solid parts as they lie now (x, y, z of eight corners a part), or null when the body isn't lying
	 * as solid parts or something has moved its points since.
	 */
	public double[] solidCorners() {
		return rigid != null && !rigidFailed ? rigid.corners(this) : null;
	}

	/** The torso's frame now (rows: right, up toward the head, forward), see {@link RagdollRig#frame}. */
	public float[] frame() {
		RagdollRig.frame(x, y, z, frame);
		return frame;
	}

	/** The way the body faces, as a Minecraft yaw (degrees): where its head points, lying, or its front, standing. */
	public float yaw() {
		float[] f = frame();
		// lying, the head shows the way; upright, the chest does
		double hx = f[3], hz = f[5];
		if (hx * hx + hz * hz < 0.25) {
			hx = f[6];
			hz = f[8];
		}
		return (float) Math.toDegrees(Math.atan2(-hx, hz));
	}

	/** True if every number is a number (a body that blew up is rebuilt by its owner). */
	public boolean sane() {
		for (int i = 0; i < rig.count; i++) {
			// (written so that NaN fails too)
			if (!(Math.abs(x[i]) < WORLD_END) || !(Math.abs(y[i]) < WORLD_END) || !(Math.abs(z[i]) < WORLD_END)
				|| !Double.isFinite(px[i]) || !Double.isFinite(py[i]) || !Double.isFinite(pz[i])) {
				return false;
			}
		}
		return true;
	}

	// ---------------------------------------------------------------- simulating

	/** One game tick. */
	public void step(RagdollWorld world) {
		step(world, GRAVITY);
	}

	public void step(RagdollWorld world, float gravity) {
		ticks++;
		int n = rig.count;
		boolean kicked = false;
		if (asleep && solidParts) {
			// a piston moving a block into it wakes it at once (its push lasts two ticks)
			double[] box = bounds();
			pistons.clear();
			world.pistons(box[0], box[1], box[2], box[3], box[4], box[5], pistons);
			if (pistons.size() > 0) {
				wake();
			}
		}
		if (asleep) {
			// asleep: wake if someone walks into it, and look again now and then in case the ground went (a block
			// broken under it)
			sleepingFor++;
			boolean probe = sleepingFor % PROBE_EVERY == 0;
			if (!probe && sleepingFor % FEEL_EVERY != 0) {
				return;
			}
			if (!probe) {
				double[] box = bounds();
				movers.clear();
				world.movers(box[0], box[1], box[2], box[3], box[4], box[5], movers);
				kick();
				kicked = true;
				if (asleep) {
					return;
				}
			} else if (grounded && !afloat && rigid != null && solid(gravity)) {
				// Lying on the ground, it only looks whether the blocks round it changed (one broken under it, one placed
				// into it) and isn't stepped. A step every look let it settle a hair more each time, often enough to wake
				// it: a lone body crept along the ground for minutes after it landed (Andy, 2026-12-21: "corpses still
				// drift after hitting the ground and fly off").
				if (!rigid.worldChanged(world)) {
					return;
				}
				wake();
			}
		}
		// how far anything goes this tick, to size the sub-steps and the search for blocks
		double fastest = 0;
		double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
		double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
		float smallest = Float.MAX_VALUE, biggest = 0;
		for (int i = 0; i < n; i++) {
			double vx = x[i] - px[i], vy = y[i] - py[i], vz = z[i] - pz[i];
			double v2 = vx * vx + vy * vy + vz * vz;
			if (v2 > MAX_SPEED * MAX_SPEED) {
				double k = MAX_SPEED / Math.sqrt(v2);
				px[i] = x[i] - vx * k;
				py[i] = y[i] - vy * k;
				pz[i] = z[i] - vz * k;
				v2 = MAX_SPEED * MAX_SPEED;
			}
			fastest = Math.max(fastest, v2);
			minX = Math.min(minX, x[i]);
			minY = Math.min(minY, y[i]);
			minZ = Math.min(minZ, z[i]);
			maxX = Math.max(maxX, x[i]);
			maxY = Math.max(maxY, y[i]);
			maxZ = Math.max(maxZ, z[i]);
			smallest = Math.min(smallest, rig.radius[i]);
			biggest = Math.max(biggest, rig.radius[i]);
		}
		fastest = Math.sqrt(fastest) + gravity;
		double reach = fastest + biggest + 0.1;
		boolean solid = solid(gravity);
		solids.clear();
		// (solid parts look up their own blocks, box by box, but nearGround reads these)
		world.solids(minX - reach, minY - reach, minZ - reach, maxX + reach, maxY + reach, maxZ + reach, solids);
		if (!kicked) {
			// (just woken by a kick, it isn't kicked again this tick)
			movers.clear();
			world.movers(minX - biggest, minY - biggest, minZ - biggest, maxX + biggest, maxY + biggest, maxZ + biggest,
				movers);
			kick();
		}

		if (solid) {
			if (gravity > 0.0F) {
				unseat();
			}
			rigid.step(this, world, gravity);
			steppedSolid = !rigid.failed();
			if (rigid.failed()) {
				// the solver blew up (it never should): the point physics carries on from where the points were
				rigidFailed = true;
			} else {
				grounded = rigid.grounded();
				afloat = rigid.afloat();
				settleCheck(rigid.moved);
				return;
			}
		} else if (rigid != null) {
			rigid.forget();
		}
		steppedSolid = false;
		int substeps = (int) Math.min(MAX_SUBSTEPS, Math.max(1, Math.ceil(fastest / (smallest * 2 * SUBSTEP_SHARE))));
		substepsNow = substeps;
		double g = gravity / ((double) substeps * substeps);
		// between ticks, where a point was is a tick behind; inside the tick, a sub-step behind
		rescale(1.0 / substeps);
		float drag = (float) Math.pow(AIR_DRAG, 1.0 / substeps);
		// fluids are checked once a tick per point
		int[] fluid = new int[n];
		boolean water = false, lava = false;
		for (int i = 0; i < n; i++) {
			fluid[i] = world.fluid(x[i], y[i], z[i]);
			water |= fluid[i] == RagdollWorld.WATER;
			lava |= fluid[i] == RagdollWorld.LAVA;
		}
		// (the points feel no current: water still or not, it floats where it is)
		afloat = water && !lava;
		java.util.Arrays.fill(touching, false);
		double[] floats = floating(fluid);
		for (int s = 0; s < substeps; s++) {
			for (int i = 0; i < n; i++) {
				double keep = drag;
				double pull = -g;
				if (fluid[i] == RagdollWorld.WATER) {
					keep = Math.pow(WATER_DRAG, 1.0 / substeps);
					pull = g * WATER_LIFT * (floats == null ? 1.0 : floats[i]);
				} else if (fluid[i] == RagdollWorld.LAVA) {
					keep = Math.pow(LAVA_DRAG, 1.0 / substeps);
					pull = -g * LAVA_SINK;
				}
				double vx = (x[i] - px[i]) * keep, vy = (y[i] - py[i]) * keep, vz = (z[i] - pz[i]) * keep;
				px[i] = x[i];
				py[i] = y[i];
				pz[i] = z[i];
				x[i] += vx;
				y[i] += vy + pull;
				z[i] += vz;
			}
			for (int k = 0; k < ITERATIONS; k++) {
				sticks();
				if (lockLength != null) {
					lock();
				}
				cones();
				if (gravity > 0.0F) {
					// (steered with no gravity, keeling over or sliding down a wall, it's posed: the pose isn't fought)
					limbs();
				}
				collide(k == ITERATIONS - 1);
				edges();
				if (pinned) {
					pen();
				}
				if (gripPoint[0] >= 0 || gripPoint[1] >= 0) {
					hold();
				}
			}
		}
		rescale(substeps);
		joints();
		grounded = false;
		for (int i = 0; i < n; i++) {
			grounded |= touching[i] && normalY[i] > 0.5F;
		}
		if (grounded) {
			rescale(pinned ? GROUND_DAMP * PIN_DAMP : GROUND_DAMP);
		}
		settleCheck(-1.0);
	}

	/**
	 * A limp horse (or its like: see HORSES) that comes down on its rump can stand there, balanced on that and its hind legs, for
	 * seconds. Nothing in it holds it up: once it has hardly moved (blocks a tick) for some ticks with its shoulders so far over
	 * its rump (the sine), they go over to the side they already lean to, this much faster each tick (blocks a tick).
	 */
	private static final double UNSEAT_UP = 0.3, UNSEAT_SLOW = 0.16, UNSEAT = 0.1;
	private static final int UNSEAT_TICKS = 4;
	private static final java.util.Set<String> HORSES = java.util.Set.of("minecraft:horse", "minecraft:donkey", "minecraft:mule",
		"minecraft:skeleton_horse", "minecraft:zombie_horse");
	private int seated;

	private void unseat() {
		if (rig.measure == null || !HORSES.contains(rig.measure) || gripped() || pinned) {
			return;
		}
		float[] f = frame();
		double[] v = speed();
		boolean sits = grounded && f[4] > UNSEAT_UP && Math.abs(f[1]) < 0.5F && v[0] * v[0] + v[1] * v[1] + v[2] * v[2] < UNSEAT_SLOW * UNSEAT_SLOW;
		seated = sits ? seated + 1 : 0;
		if (seated <= UNSEAT_TICKS) {
			return;
		}
		// (right side up: it lies over on its left; dead upright, the same way every time for a body facing so)
		double by = (Math.abs(f[1]) > 0.02F ? -Math.signum(f[1]) : f[0] >= 0.0F ? 1.0 : -1.0) * UNSEAT;
		// (one of its shoulders: the trunk takes it there, high up, and turns over its rump)
		int high = y[RagdollRig.FRONT_RIGHT] > y[RagdollRig.FRONT_LEFT] ? RagdollRig.FRONT_RIGHT : RagdollRig.FRONT_LEFT;
		rigid.struck(high, f[0] * by, 0.0, f[2] * by);
	}

	/** Asleep or not, after a tick's step. */
	/** Asleep or not: {@code went} is how far the furthest point really went this tick, or -1 to judge by its speed. */
	private void settleCheck(double went) {
		int n = rig.count;
		double moved = 0;
		for (int i = 0; i < n; i++) {
			if (lost[i]) {
				continue;
			}
			double vx = x[i] - px[i], vy = y[i] - py[i], vz = z[i] - pz[i];
			moved = Math.max(moved, vx * vx + vy * vy + vz * vz);
		}
		moved = Math.sqrt(moved);
		if (went >= 0.0) {
			// (solid parts: a part buzzing in place against the ground is fast but goes nowhere)
			moved = Math.min(moved, went);
		}
		if (asleep) {
			if (moved > (rig.chain() ? CHAIN_WAKE : SLEEP_SPEED * 3)) {
				wake();
			} else {
				stop();
			}
		} else if (moved < SLEEP_SPEED && (grounded || afloat) && !gripped() && (rigid == null || !rigid.stirring())) {
			if (++quiet >= SLEEP_TICKS) {
				asleep = true;
				sleepingFor = 0;
				stop();
			}
		} else {
			quiet = 0;
			if (rig.chain() || went >= 0.0 && !rigid.stirring()) {
				// (solid parts too: a limb wedged between the ground, the other limbs and its joint's stop can buzz in
				// place for ever)
				settleChain();
			}
			if (!asleep && doneMoving()) {
				settle();
				// (it rests on whatever holds it there, wedged by its sides too: it looks for that block gone, as any does)
				grounded = true;
			}
		}
	}

	/** See {@link #DONE_TICKS}. Never for a snake ({@link #settleChain}), while it's held, or still jerking as it dies. */
	private boolean doneMoving() {
		if (gripped() || rig.chain()) {
			doneFor = 0;
			return false;
		}
		double[] m = middle();
		double dx = m[0] - doneX, dy = m[1] - doneY, dz = m[2] - doneZ, near = DONE_DRIFT * Math.max(1.0, rig.height);
		if (doneFor == 0 || dx * dx + dy * dy + dz * dz > near * near) {
			doneX = m[0];
			doneY = m[1];
			doneZ = m[2];
			doneFor = 1;
			return false;
		}
		if (rigid != null && rigid.stirring()) {
			return false;
		}
		if (++doneFor > DONE_TICKS / 2 && steppedSolid) {
			rigid.calm(DONE_CALM);
		}
		return doneFor >= DONE_TICKS;
	}

	/**
	 * (0.5.47) A snake wedged among blocks can buzz on the spot for ever (its bends pushing against the blocks): lying
	 * on something and gone nowhere in {@link #CHAIN_SETTLE_TICKS}, it falls asleep where it is. So can a body of solid
	 * parts with a limb wedged in place.
	 */
	private void settleChain() {
		if (!grounded || gripped()) {
			settleTicks = 0;
			return;
		}
		if (settleX == null) {
			settleX = new double[rig.count];
			settleY = new double[rig.count];
			settleZ = new double[rig.count];
		}
		if (settleTicks++ == 0) {
			System.arraycopy(x, 0, settleX, 0, rig.count);
			System.arraycopy(y, 0, settleY, 0, rig.count);
			System.arraycopy(z, 0, settleZ, 0, rig.count);
			return;
		}
		if (settleTicks < CHAIN_SETTLE_TICKS) {
			return;
		}
		settleTicks = 0;
		for (int i = 0; i < rig.count; i++) {
			double dx = x[i] - settleX[i], dy = y[i] - settleY[i], dz = z[i] - settleZ[i];
			if (dx * dx + dy * dy + dz * dz > CHAIN_SETTLE_DRIFT * CHAIN_SETTLE_DRIFT) {
				return;
			}
		}
		asleep = true;
		sleepingFor = 0;
		stop();
	}

	/** Scales every point's speed (how far behind it its last place is). */
	private void rescale(double k) {
		for (int i = 0; i < rig.count; i++) {
			px[i] = x[i] - (x[i] - px[i]) * k;
			py[i] = y[i] - (y[i] - py[i]) * k;
			pz[i] = z[i] - (z[i] - pz[i]) * k;
		}
	}

	/** Things moving through the body kick the parts they pass through (once a tick). */
	private void kick() {
		if (movers.size == 0) {
			return;
		}
		double[] d = movers.data;
		for (int m = 0; m < movers.size; m++) {
			int o = m * 9;
			double vx = d[o + 6], vy = d[o + 7], vz = d[o + 8];
			if (vx * vx + vy * vy + vz * vz < KICK_SPEED * KICK_SPEED) {
				continue;
			}
			for (int i = 0; i < rig.count; i++) {
				float r = rig.radius[i];
				if (x[i] + r < d[o] || x[i] - r > d[o + 3] || y[i] + r < d[o + 1] || y[i] - r > d[o + 4]
					|| z[i] + r < d[o + 2] || z[i] - r > d[o + 5]) {
					continue;
				}
				double ox = x[i] - px[i], oz = z[i] - pz[i];
				px[i] -= (vx - ox) * KICK_SHARE;
				pz[i] -= (vz - oz) * KICK_SHARE;
				py[i] -= KICK_LIFT;
				wake();
			}
		}
	}

	/** (0.5.24) Pinned: the torso's corners are held over the table top, their speed outward stopped. */
	private void pen() {
		for (int i = 0; i < 4; i++) {
			if (x[i] < pinMinX) {
				x[i] = px[i] = pinMinX;
			} else if (x[i] > pinMaxX) {
				x[i] = px[i] = pinMaxX;
			}
			if (z[i] < pinMinZ) {
				z[i] = pz[i] = pinMinZ;
			} else if (z[i] > pinMaxZ) {
				z[i] = pz[i] = pinMaxZ;
			}
		}
	}

	private void sticks() {
		int[] a = rig.stickA, b = rig.stickB;
		float[] len = rig.stickLength;
		for (int s = 0; s < a.length; s++) {
			int i = a[s], j = b[s];
			double dx = x[j] - x[i], dy = y[j] - y[i], dz = z[j] - z[i];
			double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (d < 1.0E-9) {
				continue;
			}
			double k = (d - len[s]) / d;
			// (0.5.47) a gripping point (a snake's belly on the ground) barely gives: the rest of the stick moves
			// a light point (a hand) gives more than a heavy one (the trunk)
			double wi = invMass[i] * (gripping[i] ? GRIP_GIVE : 1.0), wj = invMass[j] * (gripping[j] ? GRIP_GIVE : 1.0);
			double ki = k * wi / (wi + wj), kj = k * wj / (wi + wj);
			x[i] += dx * ki;
			y[i] += dy * ki;
			z[i] += dz * ki;
			x[j] -= dx * kj;
			y[j] -= dy * kj;
			z[j] -= dz * kj;
		}
		// (0.5.47) struts only push apart (how far a chain's joints bend)
		int[] sa = rig.strutA, sb = rig.strutB;
		float[] min = rig.strutMin;
		for (int s = 0; s < sa.length; s++) {
			int i = sa[s], j = sb[s];
			double dx = x[j] - x[i], dy = y[j] - y[i], dz = z[j] - z[i];
			double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (d >= min[s] || d < 1.0E-9) {
				continue;
			}
			double k = (d - min[s]) / d * 0.5;
			x[i] += dx * k;
			y[i] += dy * k;
			z[i] += dz * k;
			x[j] -= dx * k;
			y[j] -= dy * k;
			z[j] -= dz * k;
		}
	}

	private void cones() {
		if (rig.coneRoot.length == 0) {
			return;
		}
		float[] f = frame();
		for (int c = 0; c < rig.coneRoot.length; c++) {
			int root = rig.coneRoot[c], tip = rig.coneTip[c];
			float axX = rig.coneAxisX[c], axY = rig.coneAxisY[c], axZ = rig.coneAxisZ[c];
			// the cone's axis in the world: the torso's right, up and forward, mixed
			double ax = axX * f[0] + axY * f[3] + axZ * f[6];
			double ay = axX * f[1] + axY * f[4] + axZ * f[7];
			double az = axX * f[2] + axY * f[5] + axZ * f[8];
			double dx = x[tip] - x[root], dy = y[tip] - y[root], dz = z[tip] - z[root];
			double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (len < 1.0E-9) {
				continue;
			}
			dx /= len;
			dy /= len;
			dz /= len;
			double cos = dx * ax + dy * ay + dz * az;
			double limit = Math.cos(rig.coneAngle[c]);
			if (cos >= limit) {
				continue;
			}
			// swing it back to the cone's edge, the short way round
			double ox = dx - ax * cos, oy = dy - ay * cos, oz = dz - az * cos;
			double ol = Math.sqrt(ox * ox + oy * oy + oz * oz);
			if (ol < 1.0E-6) {
				// straight against the axis: any side will do (the torso's right)
				ox = f[0];
				oy = f[1];
				oz = f[2];
				ol = 1;
			}
			ox /= ol;
			oy /= ol;
			oz /= ol;
			double sin = Math.sqrt(1 - limit * limit);
			double nx = ax * limit + ox * sin, ny = ay * limit + oy * sin, nz = az * limit + oz * sin;
			double cx = x[root] + nx * len - x[tip], cy = y[root] + ny * len - y[tip], cz = z[root] + nz * len - z[tip];
			// the tip swings back and the root (the trunk) recoils, each as much as it's light (so the body never creeps along)
			double give = invMass[tip] / (invMass[tip] + invMass[root]);
			x[tip] += cx * give;
			y[tip] += cy * give;
			z[tip] += cz * give;
			x[root] -= cx * (1 - give);
			y[root] -= cy * (1 - give);
			z[root] -= cz * (1 - give);
		}
	}

	/** Pushes every point out of the blocks it's in; on the last pass, also friction and bounce. */
	private void collide(boolean last) {
		double[] d = solids.data;
		int boxes = solids.size;
		for (int i = 0; i < rig.count; i++) {
			if (lost[i]) {
				// a part it hasn't got goes where its skeleton puts it, through anything
				gripping[i] = false;
				continue;
			}
			float r = rig.radius[i];
			double nxSum = 0, nySum = 0, nzSum = 0;
			boolean hit = false;
			gripping[i] = false;
			for (int b = 0; b < boxes; b++) {
				int o = b * 9;
				double minX = d[o], minY = d[o + 1], minZ = d[o + 2], maxX = d[o + 3], maxY = d[o + 4], maxZ = d[o + 5];
				if (x[i] + r <= minX || x[i] - r >= maxX || y[i] + r <= minY || y[i] - r >= maxY || z[i] + r <= minZ
					|| z[i] - r >= maxZ) {
					continue;
				}
				double cx = clamp(x[i], minX, maxX), cy = clamp(y[i], minY, maxY), cz = clamp(z[i], minZ, maxZ);
				double ex = x[i] - cx, ey = y[i] - cy, ez = z[i] - cz;
				double dist2 = ex * ex + ey * ey + ez * ez;
				double nx, ny, nz, push;
				if (dist2 > 1.0E-12) {
					double dist = Math.sqrt(dist2);
					if (dist >= r) {
						continue;
					}
					nx = ex / dist;
					ny = ey / dist;
					nz = ez / dist;
					push = r - dist;
				} else {
					// the middle is inside the box: out by the nearest face, but rather the top if it's nearly as near
					double up = maxY - y[i], down = y[i] - minY;
					double east = maxX - x[i], west = x[i] - minX, south = maxZ - z[i], north = z[i] - minZ;
					double side = Math.min(Math.min(east, west), Math.min(south, north));
					double best = Math.min(side, Math.min(up, down));
					nx = ny = nz = 0;
					if (up <= best + PREFER_UP) {
						ny = 1;
						push = up + r;
					} else if (best == down) {
						ny = -1;
						push = down + r;
					} else if (best == east) {
						nx = 1;
						push = east + r;
					} else if (best == west) {
						nx = -1;
						push = west + r;
					} else if (best == south) {
						nz = 1;
						push = south + r;
					} else {
						nz = -1;
						push = north + r;
					}
				}
				x[i] += nx * push;
				y[i] += ny * push;
				z[i] += nz * push;
				if (solids.body(b)) {
					// Andy (2026-12-12, husk bodies "flying around"): out of another body it's in, it moves out but keeps only a
					// little of that as speed (as the rigid solver's push-out does), or a body keeling over or dragged into a
					// heap is flung off it as fast as it was buried deep
					double spare = push - BODY_POP / substepsNow;
					if (spare > 0) {
						px[i] += nx * spare;
						py[i] += ny * spare;
						pz[i] += nz * spare;
					}
				}
				nxSum += nx;
				nySum += ny;
				nzSum += nz;
				hit = true;
			}
			if (!hit) {
				continue;
			}
			double nl = Math.sqrt(nxSum * nxSum + nySum * nySum + nzSum * nzSum);
			if (nl < 1.0E-9) {
				continue;
			}
			double nx = nxSum / nl, ny = nySum / nl, nz = nzSum / nl;
			touching[i] = true;
			normalY[i] = (float) ny;
			if (rig.chain() && ny > 0.5) {
				// (0.5.47) a snake's belly grips what it lies on: moving slowly along it, it's heavy to the sticks (the
				// rest of the body gives instead) and loses all its slide, so it stays draped over an edge
				double gx = x[i] - px[i], gy = y[i] - py[i], gz = z[i] - pz[i];
				double gn = gx * nx + gy * ny + gz * nz;
				gx -= gn * nx;
				gy -= gn * ny;
				gz -= gn * nz;
				gripping[i] = gx * gx + gy * gy + gz * gz < CHAIN_GRIP * CHAIN_GRIP;
			}
			if (!last) {
				continue;
			}
			// friction and bounce: split the speed into along the surface and into it
			double vx = x[i] - px[i], vy = y[i] - py[i], vz = z[i] - pz[i];
			double vn = vx * nx + vy * ny + vz * nz;
			double tx = vx - vn * nx, ty = vy - vn * ny, tz = vz - vn * nz;
			double keep = gripping[i] ? 0.0 : 1 - FRICTION;
			double slip = STATIC_SLIP / substepsNow;
			if (ny > 0.5 && tx * tx + ty * ty + tz * tz < slip * slip) {
				// resting on it and barely sliding: it grips
				keep = 0.0;
			}
			double out = vn < -BOUNCE_MIN ? -vn * BOUNCE : Math.max(vn, 0);
			vx = tx * keep + nx * out;
			vy = ty * keep + ny * out;
			vz = tz * keep + nz * out;
			px[i] = x[i] - vx;
			py[i] = y[i] - vy;
			pz[i] = z[i] - vz;
		}
	}

	/**
	 * Once a tick: each limb's (and the head's) swing about its joint is damped (see {@link #JOINT_DAMP}), keeping how
	 * the joint itself moves with the body.
	 */
	private void joints() {
		int[] roots = rig.coneRoot, tips = rig.coneTip;
		for (int c = 0; c < roots.length; c++) {
			int root = roots[c], tip = tips[c];
			if (tip == gripPoint[0] || tip == gripPoint[1]) {
				continue;
			}
			double rx = x[root] - px[root], ry = y[root] - py[root], rz = z[root] - pz[root];
			double tx = x[tip] - px[tip], ty = y[tip] - py[tip], tz = z[tip] - pz[tip];
			px[tip] = x[tip] - (rx + (tx - rx) * JOINT_DAMP);
			py[tip] = y[tip] - (ry + (ty - ry) * JOINT_DAMP);
			pz[tip] = z[tip] - (rz + (tz - rz) * JOINT_DAMP);
		}
	}

	/** A humanoid's limbs, by root and tip. */
	private static final int[][] HUMAN_LIMBS = {{RagdollRig.R_SHOULDER, RagdollRig.R_HAND},
		{RagdollRig.L_SHOULDER, RagdollRig.L_HAND}, {RagdollRig.R_HIP, RagdollRig.R_FOOT}, {RagdollRig.L_HIP, RagdollRig.L_FOOT}};
	/** Where along a limb it's kept out of the trunk: its middle and its tip. */
	private static final double[] TRUNK_SAMPLES = {0.6, 1.0};
	/** The trunk's points (corners and chest), which take the trunk's share of a limb pushed out of it. */
	private static final int[] TRUNK = {RagdollRig.R_SHOULDER, RagdollRig.L_SHOULDER, RagdollRig.R_HIP, RagdollRig.L_HIP,
		RagdollRig.CHEST};

	/**
	 * A humanoid's limbs can't pass through its trunk or through each other: a body that lands on its back lies with
	 * its arms at its sides or across its chest, not sunk through its belly, and its legs don't scissor through one
	 * another. (Every point used to be solid only against blocks, and a body lying flat had its arms swung in through
	 * its hips three falls in four: tools/ragdoll_sim RagdollRealismCheck.)
	 */
	private void limbs() {
		if (rig.shape != RagdollRig.Shape.HUMANOID) {
			return;
		}
		float[] f = frame();
		double[] m = middle();
		double hx = Math.abs(rig.restX[RagdollRig.R_SHOULDER] - rig.restX[RagdollRig.L_SHOULDER]) * 0.5 * TRUNK_SOLID_WIDTH;
		double hy = (rig.restY[RagdollRig.R_SHOULDER] - rig.restY[RagdollRig.R_HIP]) * 0.5;
		double hz = rig.radius[RagdollRig.CHEST];
		double trunkInv = 0;
		for (int t : TRUNK) {
			trunkInv += rig.mass[t];
		}
		trunkInv = 1.0 / trunkInv;
		// out of the trunk
		for (int[] limb : HUMAN_LIMBS) {
			int root = limb[0], tip = limb[1];
			if (lost[tip]) {
				continue;
			}
			double r = rig.radius[tip] * LIMB_TOUCH;
			for (double t : TRUNK_SAMPLES) {
				double sx = x[root] + (x[tip] - x[root]) * t - m[0], sy = y[root] + (y[tip] - y[root]) * t - m[1],
					sz = z[root] + (z[tip] - z[root]) * t - m[2];
				double lx = sx * f[0] + sy * f[1] + sz * f[2];
				double ly = sx * f[3] + sy * f[4] + sz * f[5];
				double lz = sx * f[6] + sy * f[7] + sz * f[8];
				if (Math.abs(lx) >= hx || Math.abs(ly) >= hy || Math.abs(lz) >= hz + r) {
					continue;
				}
				// out by the nearer way: off the trunk's side, or onto its front or back (the side it was on, else up)
				double byX = hx - Math.abs(lx), byZ = hz + r - Math.abs(lz);
				double zSide = Math.abs(lz) > 0.01 ? Math.signum(lz) : 0;
				if (zSide == 0) {
					// in the trunk's plane: back to the side it came from, else whichever faces the sky
					double qx = px[tip] - m[0], qy = py[tip] - m[1], qz = pz[tip] - m[2];
					double was = qx * f[6] + qy * f[7] + qz * f[8];
					zSide = Math.abs(was) > 0.01 ? Math.signum(was) : f[7] >= 0 ? 1 : -1;
				}
				// a limb hanging down its own side goes off that side; one reaching across the trunk can't, so it lies over
				// it (never pushed under a body lying on the ground: over its back instead)
				double rootX = (x[root] - m[0]) * f[0] + (y[root] - m[1]) * f[1] + (z[root] - m[2]) * f[2];
				boolean ownSide = lx * rootX > 0;
				if (grounded && f[7] * zSide < -0.5 && !(ownSide && byX < byZ * 2)) {
					zSide = -zSide;
					byZ = hz + r + Math.abs(lz);
				}
				double ox, oy, oz;
				if (ownSide && byX < byZ) {
					double side = lx >= 0 ? 1 : -1;
					ox = f[0] * side * byX;
					oy = f[1] * side * byX;
					oz = f[2] * side * byX;
				} else {
					double side = zSide;
					ox = f[6] * side * byZ;
					oy = f[7] * side * byZ;
					oz = f[8] * side * byZ;
				}
				// the tip swings out (the sample is t of the way along), the trunk gives its share the other way
				double give = invMass[tip] / (invMass[tip] + trunkInv);
				double k = give / t;
				x[tip] += ox * k;
				y[tip] += oy * k;
				z[tip] += oz * k;
				double back = (1 - give) / TRUNK.length;
				for (int p : TRUNK) {
					x[p] -= ox * back;
					y[p] -= oy * back;
					z[p] -= oz * back;
				}
			}
		}
		// apart from each other
		for (int a = 0; a < HUMAN_LIMBS.length; a++) {
			for (int b = a + 1; b < HUMAN_LIMBS.length; b++) {
				separate(HUMAN_LIMBS[a][0], HUMAN_LIMBS[a][1], HUMAN_LIMBS[b][0], HUMAN_LIMBS[b][1], f);
			}
		}
	}

	/** Two limbs (root to tip each) pushed apart where they're nearest, if they're closer than their thickness. */
	private void separate(int a0, int a1, int b0, int b1, float[] f) {
		if (lost[a1] || lost[b1]) {
			return;
		}
		double ux = x[a1] - x[a0], uy = y[a1] - y[a0], uz = z[a1] - z[a0];
		double vx = x[b1] - x[b0], vy = y[b1] - y[b0], vz = z[b1] - z[b0];
		double wx = x[a0] - x[b0], wy = y[a0] - y[b0], wz = z[a0] - z[b0];
		double aa = ux * ux + uy * uy + uz * uz, bb = vx * vx + vy * vy + vz * vz, ab = ux * vx + uy * vy + uz * vz;
		double ad = ux * wx + uy * wy + uz * wz, bd = vx * wx + vy * wy + vz * wz;
		if (aa < 1.0E-9 || bb < 1.0E-9) {
			return;
		}
		// the nearest points of the two segments, s along the first, t along the second
		double den = aa * bb - ab * ab;
		double s = den > 1.0E-9 ? clamp((ab * bd - bb * ad) / den, 0, 1) : 0;
		double t = clamp((ab * s + bd) / bb, 0, 1);
		s = clamp((ab * t - ad) / aa, 0, 1);
		if (s < LIMB_ROOT_SHARE && t < LIMB_ROOT_SHARE) {
			return;
		}
		double dx = (x[a0] + ux * s) - (x[b0] + vx * t), dy = (y[a0] + uy * s) - (y[b0] + vy * t),
			dz = (z[a0] + uz * s) - (z[b0] + vz * t);
		double touch = (rig.radius[a1] + rig.radius[b1]) * LIMB_TOUCH;
		double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (d >= touch) {
			return;
		}
		if (d < 1.0E-6) {
			// crossed right through each other: apart along the trunk's right
			dx = f[0];
			dy = f[1];
			dz = f[2];
			d = 1;
		}
		double depth = (touch - Math.max(d, 1.0E-6)) / d;
		double wa = invMass[a1], wb = invMass[b1];
		double ka = depth * wa / (wa + wb) / Math.max(s, LIMB_ROOT_SHARE), kb = depth * wb / (wa + wb) / Math.max(t, LIMB_ROOT_SHARE);
		x[a1] += dx * ka;
		y[a1] += dy * ka;
		z[a1] += dz * ka;
		x[b1] -= dx * kb;
		y[b1] -= dy * kb;
		z[b1] -= dz * kb;
	}

	/**
	 * The middles of the rig's edges (limbs, neck, the torso's rim) are kept out of blocks as well as their ends:
	 * points along each edge are pushed out as the joints are, and the push shared between the edge's two ends by where
	 * along it the point is and how heavy each end is.
	 */
	private void edges() {
		int[] ea = rig.edgeA, eb = rig.edgeB;
		for (int e = 0; e < ea.length; e++) {
			int a = ea[e], b = eb[e];
			if (lost[a] || lost[b]) {
				continue;
			}
			float r = Math.min(rig.radius[a], rig.radius[b]);
			double lx = x[b] - x[a], ly = y[b] - y[a], lz = z[b] - z[a];
			double length = Math.sqrt(lx * lx + ly * ly + lz * lz);
			// as many points as it takes to cover the edge with their spheres (its ends are already covered)
			int samples = (int) Math.min(3, Math.floor(length / (r * 1.6)));
			for (int k = 1; k <= samples; k++) {
				double t = (double) k / (samples + 1);
				double sx = x[a] + lx * t, sy = y[a] + ly * t, sz = z[a] + lz * t;
				if (!out(sx, sy, sz, r)) {
					continue;
				}
				double wa = invMass[a], wb = invMass[b];
				double den = (1 - t) * (1 - t) * wa + t * t * wb;
				double ka = (1 - t) * wa / den, kb = t * wb / den;
				x[a] += pushOut[0] * ka;
				y[a] += pushOut[1] * ka;
				z[a] += pushOut[2] * ka;
				x[b] += pushOut[0] * kb;
				y[b] += pushOut[1] * kb;
				z[b] += pushOut[2] * kb;
				// the move changed the edge: carry on along it from where it now lies
				lx = x[b] - x[a];
				ly = y[b] - y[a];
				lz = z[b] - z[a];
			}
		}
	}

	/** How far a sphere at (sx, sy, sz) must move to be clear of the blocks, into {@link #pushOut}; false if it's clear. */
	private boolean out(double sx, double sy, double sz, float r) {
		double[] d = solids.data;
		double ox = sx, oy = sy, oz = sz;
		boolean hit = false;
		for (int bIndex = 0; bIndex < solids.size; bIndex++) {
			int o = bIndex * 9;
			double minX = d[o], minY = d[o + 1], minZ = d[o + 2], maxX = d[o + 3], maxY = d[o + 4], maxZ = d[o + 5];
			if (sx + r <= minX || sx - r >= maxX || sy + r <= minY || sy - r >= maxY || sz + r <= minZ || sz - r >= maxZ) {
				continue;
			}
			double cx = clamp(sx, minX, maxX), cy = clamp(sy, minY, maxY), cz = clamp(sz, minZ, maxZ);
			double ex = sx - cx, ey = sy - cy, ez = sz - cz;
			double dist2 = ex * ex + ey * ey + ez * ez;
			if (dist2 > 1.0E-12) {
				double dist = Math.sqrt(dist2);
				if (dist >= r) {
					continue;
				}
				double push = (r - dist) / dist;
				sx += ex * push;
				sy += ey * push;
				sz += ez * push;
			} else {
				// the middle inside the block: out by the nearest face, rather the top if it's nearly as near
				double up = maxY - sy, down = sy - minY, east = maxX - sx, west = sx - minX, south = maxZ - sz, north = sz - minZ;
				double best = Math.min(Math.min(Math.min(east, west), Math.min(south, north)), Math.min(up, down));
				if (up <= best + PREFER_UP) {
					sy += up + r;
				} else if (best == down) {
					sy -= down + r;
				} else if (best == east) {
					sx += east + r;
				} else if (best == west) {
					sx -= west + r;
				} else if (best == south) {
					sz += south + r;
				} else {
					sz -= north + r;
				}
			}
			hit = true;
		}
		pushOut[0] = sx - ox;
		pushOut[1] = sy - oy;
		pushOut[2] = sz - oz;
		return hit;
	}

	private static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : Math.min(v, hi);
	}

	// ---------------------------------------------------------------- saving and sending

	/** The points, relative to {@code (ox, oy, oz)}, three numbers each. */
	public float[] relative(double ox, double oy, double oz) {
		float[] out = new float[rig.count * 3];
		for (int i = 0; i < rig.count; i++) {
			out[i * 3] = (float) (x[i] - ox);
			out[i * 3 + 1] = (float) (y[i] - oy);
			out[i * 3 + 2] = (float) (z[i] - oz);
		}
		return out;
	}

	/**
	 * Puts the points back from {@link #relative}, at rest but awake (a body saved mid-fall falls on; a settled one
	 * settles again in {@code SLEEP_TICKS}); false if they don't fit this rig.
	 */
	public boolean restore(float[] points, double ox, double oy, double oz) {
		if (points == null || points.length != rig.count * 3) {
			return false;
		}
		for (int i = 0; i < rig.count; i++) {
			x[i] = px[i] = ox + points[i * 3];
			y[i] = py[i] = oy + points[i * 3 + 1];
			z[i] = pz[i] = oz + points[i * 3 + 2];
		}
		if (!sane()) {
			return false;
		}
		wake();
		return true;
	}

	public int ticks() {
		return ticks;
	}
}
