package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.ragdoll.RagdollRig;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * (0.5.1) A ragdoll worked out for one frame, ready to draw: where the whole body goes ({@link #body}, from the
 * standing model's place to the ragdoll's torso) and how each limb turns from there. Put on the body's render state by
 * whoever draws it (a corpse's renderer, or the player renderer for a limp player) and applied, by part name, right
 * after the model animates (see {@code ModelFeatureRendererMixin}), last of all poses.
 * <p>
 * The game draws a model standing at its feet, facing south once its renderer has turned it (bodyRot 0). Here,
 * world = T(torso now) * R * T(-torso standing), R turning the standing torso's frame into the ragdoll's.
 */
public final class RagdollPose {
	public static final RenderStateDataKey<RagdollPose> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:ragdoll_pose");

	/** The limbs each shape drives: model part, the points it runs between, and which way the part points at rest. */
	private record Limb(String part, int root, int tip, float restX, float restY, float restZ) {
	}

	private static final Limb[] HUMANOID = {
		new Limb("head", RagdollRig.NECK, RagdollRig.HEAD, 0, -1, 0),
		new Limb("right_arm", RagdollRig.R_SHOULDER, RagdollRig.R_HAND, 0, 1, 0),
		new Limb("left_arm", RagdollRig.L_SHOULDER, RagdollRig.L_HAND, 0, 1, 0),
		new Limb("right_leg", RagdollRig.R_HIP, RagdollRig.R_FOOT, 0, 1, 0),
		new Limb("left_leg", RagdollRig.L_HIP, RagdollRig.L_FOOT, 0, 1, 0)
	};
	private static final Limb[] QUADRUPED = {
		new Limb("head", RagdollRig.SNOUT, RagdollRig.MUZZLE, 0, 0, -1),
		new Limb("right_front_leg", RagdollRig.FRONT_RIGHT, RagdollRig.FR_FOOT, 0, 1, 0),
		new Limb("left_front_leg", RagdollRig.FRONT_LEFT, RagdollRig.FL_FOOT, 0, 1, 0),
		new Limb("right_hind_leg", RagdollRig.BACK_RIGHT, RagdollRig.BR_FOOT, 0, 1, 0),
		new Limb("left_hind_leg", RagdollRig.BACK_LEFT, RagdollRig.BL_FOOT, 0, 1, 0)
	};
	private static final Limb[] NONE = {};
	/**
	 * (0.5.16) A four-legged corpse lying on its side: its limbs as a dead animal's lie (x, y, z per limb, as
	 * {@link #QUADRUPED}): head stretched back a little, front legs reaching forward, hind legs back.
	 */
	private static final float[] QUADRUPED_SIDE = {-0.25F, 0, 0, -0.55F, 0, 0.05F, -0.45F, 0, -0.05F, 0.45F, 0, 0.05F,
		0.55F, 0, -0.05F};
	/** On its side, the torso's middle lies this far (as a share of the torso's thickness) above its lowest part. */
	private static final float SIDE_LIFT = 0.95F;
	/** On its back, the middle rests this share of the way its back stood above it. */
	private static final float BACK_LIFT = 0.85F;
	/**
	 * (0.5.19) A dead spider's legs, curled up over its belly: each tipped this far down from the body (radians, as
	 * zRot, its own side's way), and drawn this much closer together front to back (a share of its yRot).
	 */
	private static final float CURL_DOWN = 1.35F, CURL_GATHER = 0.5F;
	public static final String[] SPIDER_LEGS = {"right_hind_leg", "left_hind_leg", "right_middle_hind_leg",
		"left_middle_hind_leg", "right_middle_front_leg", "left_middle_front_leg", "right_front_leg", "left_front_leg"};
	/** Overlay parts some models keep beside (not inside) the part they cover: they turn with it. */
	private static final String[][] OVERLAYS = {{"hat", "head"}, {"right_sleeve", "right_arm"}, {"left_sleeve", "left_arm"},
		{"right_pants", "right_leg"}, {"left_pants", "left_leg"}, {"jacket", "body"}};

	/** World transform from the standing model to the ragdoll, about the entity's drawn spot (blocks). */
	public final Matrix4f body;
	private final Limb[] limbs;
	/** Per limb: x, y, z rotation (radians, as ModelPart takes them). */
	private final float[] angles;
	public final RagdollRig.Shape shape;
	/** (0.5.19) How far its legs are curled up as a dead spider's (0 to 1), see {@link #curl}. */
	private final float curl;
	/** (0.5.40) A corpse's parts the ragdoll doesn't drive, hung loose (see {@link LooseParts}); null for none. */
	private LooseParts.Motion loose;
	/** (0.5.47) A chain body's line from the head's tip to the tail's tip (x, y, z each, drawn-relative); null if not one. */
	private float[] chain;
	private float looseTime, looseScale = 1.0F;
	/** Each limb's way as the physics has it (see {@link #limbDirection}), and how far it's drawn on its side ({@link #lying}). */
	private float[] dirs = new float[0];
	/** Per limb: how far its knee or elbow is bent (radians, as the lower half's xRot), or null for straight limbs. */
	private float[] bends;
	/** The limbs' turns before {@link #bend}: pointing straight at the hand or foot, for a limb that can't bend. */
	private float[] straight;
	private float lying;
	private boolean looseGrounded;
	/** What is {@link #left} (1 to 0) of the balance a body on four legs fell out of, besides where its points are; null for none. */
	BeastDraw.Leaves leaves;
	float left;

	private RagdollPose(Matrix4f body, Limb[] limbs, float[] angles, RagdollRig.Shape shape, float curl) {
		this.body = body;
		this.limbs = limbs;
		this.angles = angles;
		this.shape = shape;
		this.curl = curl;
	}

	/**
	 * Works the pose out from a body's points this frame ({@code points}: x, y, z each, in the world), drawn about
	 * {@code (ox, oy, oz)} (where the renderer stands the entity this frame).
	 */
	public static RagdollPose of(RagdollRig rig, double[] points, double ox, double oy, double oz) {
		return of(rig, points, ox, oy, oz, 0.0F, 1, false);
	}

	/**
	 * (0.5.16) As above, a four-legged body drawn {@code side} of the way (0 to 1) from where the physics has it to
	 * lying flat on its side ({@code sideUp} 1: its right side up, -1 its left), level along the way its head points:
	 * the physics alone props a dead animal belly down on its legs, or sitting up. (0.5.19) {@code onBack}: rolled onto
	 * its back instead, belly to the sky and legs curled up over it (a dead spider), whatever its shape.
	 */
	public static RagdollPose of(RagdollRig rig, double[] points, double ox, double oy, double oz, float side, int sideUp,
		boolean onBack) {
		return of(rig, points, ox, oy, oz, side, sideUp, onBack, false);
	}

	/**
	 * As above; {@code bird}: a body with a box's physics lies down flat on its side too, about its middle, instead of
	 * sitting upright on its belly as a box comes to rest.
	 */
	public static RagdollPose of(RagdollRig rig, double[] points, double ox, double oy, double oz, float side, int sideUp,
		boolean onBack, boolean bird) {
		return of(rig, points, ox, oy, oz, side, sideUp, onBack, bird, 0.0F);
	}

	/**
	 * As above; {@code spin}: (Andy 2026-12-01) a body drawn on its side being rolled over from the body menu, turned this
	 * far (radians) about the way it lies from lying with {@code sideUp} up (ClientRagdolls.Track#spin).
	 */
	public static RagdollPose of(RagdollRig rig, double[] points, double ox, double oy, double oz, float side, int sideUp,
		boolean onBack, boolean bird, float spin) {
		return of(rig, points, ox, oy, oz, side, sideUp, onBack, bird, spin, 0.0F);
	}

	/**
	 * As above; {@code loose}: how far (0 to 1) a four-legged body drawn on its side keeps its legs and head as the physics
	 * has them instead of the laid-out pose every dead animal shared (ClientRagdolls.Track#loose: its physics lies on its
	 * side too).
	 */
	public static RagdollPose of(RagdollRig rig, double[] points, double ox, double oy, double oz, float side, int sideUp,
		boolean onBack, boolean bird, float spin, float loose) {
		return of(rig, points, ox, oy, oz, side, sideUp, onBack, bird, spin, loose, 0.0F);
	}

	/** The ground under a beast as its points have it: {@code high} (blocks) at the placement's middle, rising {@code x} and {@code z} a block. */
	record Floor(float high, float x, float z) {
		float at(float x, float z) {
			return high + this.x * x + this.z * z;
		}
	}

	/** How much steeper than this the ground can't be (a rise a block along the body). */
	private static final float STEEPEST = 1.2F;

	/**
	 * How steeply the ground a four-legged body lies on rises toward its head (a rise a block along it), by the lowest of its
	 * shoulders and front feet and of its hips and hind feet: on stairs it lies along them.
	 */
	static float slope(RagdollRig rig, double[] p) {
		if (rig.shape != RagdollRig.Shape.QUADRUPED) {
			return 0.0F;
		}
		double lx = 0.0, lz = 0.0;
		for (int i = 0; i < 2; i++) {
			lx += (p[i * 3] - p[i * 3 + 6]) * 0.5;
			lz += (p[i * 3 + 2] - p[i * 3 + 8]) * 0.5;
		}
		double ly = (p[1] + p[4] - p[7] - p[10]) * 0.5, flat = Math.sqrt(lx * lx + lz * lz), whole = Math.sqrt(flat * flat + ly * ly);
		if (flat < 0.35 * whole || whole < 1.0E-4) {
			// stood on end
			return 0.0F;
		}
		double[] low = {Double.MAX_VALUE, Double.MAX_VALUE}, at = new double[2];
		for (int i = 0; i < 8; i++) {
			int k = i < 4 ? i : RagdollRig.FR_FOOT + i - 4, end = i % 4 / 2;
			double y = p[k * 3 + 1] - rig.radius[k];
			if (y < low[end]) {
				low[end] = y;
				at[end] = (p[k * 3] * lx + p[k * 3 + 2] * lz) / flat;
			}
		}
		double rise = (low[0] - low[1]) / Math.max(at[0] - at[1], flat * 0.7);
		// (no more than it lies so itself: a front held up is no hill)
		double own = ly / flat, most = Math.min(STEEPEST, Math.max(0.0, Math.abs(own)));
		return own * rise <= 0.0 ? 0.0F : (float) Math.copySign(Math.min(most, Math.max(0.0, Math.abs(rise) - LEVEL) / (1.0 - LEVEL)), rise);
	}

	/** A head's ball may be so much (a share of its radius) higher than the head is drawn. */
	private static final float HEAD_BALL = 0.8F;
	/** And this share of the middle's ball is as thick as the trunk lies. */
	private static final float MIDDLE_BALL = 0.77F;
	/** Ground that rises less than this (a block along the body) is taken for level. */
	private static final double LEVEL = 0.1;

	/**
	 * Which way a body drawn on its side lies, from tick to tick. The way its head points says nothing once it stands on end, and
	 * can turn right round there in one tick: it then goes on lying the way it did, and comes round no faster than {@link #TURNS}.
	 * And the turn from how its physics has it onto its side goes on round the way it went, or a body that has rolled over
	 * meanwhile would be drawn flipping over when the other way becomes the shorter.
	 */
	static final class Lay {
		/** The most it comes round in a tick (radians), and a head less level than this says less and less of its way. */
		private static final float TURNS = 0.2F, LEVEL_HEAD = 0.35F;
		private float before, now;
		private Quaternionf off;

		/** A tick on, its torso's {@code frame} (RagdollRig#frame). {@code drawn}: it's drawn on its side at all. */
		void tick(float[] frame, boolean drawn) {
			float level = (float) Math.sqrt(frame[3] * frame[3] + frame[5] * frame[5]);
			// (stood on end, it will come down on its belly for all anyone knows)
			float belly = Math.max(0.0F, LEVEL_HEAD - level) * Math.signum(frame[4]);
			float way = (float) Math.atan2(frame[5] + belly * frame[8], frame[3] + belly * frame[6]);
			before = now;
			if (!drawn) {
				before = now = way;
				off = null;
				return;
			}
			float turns = way - now;
			turns -= (float) (Math.PI * 2.0) * Math.round(turns / (float) (Math.PI * 2.0));
			now += Math.max(-TURNS, Math.min(TURNS, turns));
		}

		private float way(float partialTicks) {
			return before + (now - before) * partialTicks;
		}

		/** {@code side} of the way from rotation {@code a} to {@code b} (rows of 3x3 matrices), on round the way it went. */
		private float[] blend(float[] a, float[] b, float side) {
			Quaternionf from = matrix(a).getNormalizedRotation(Scratch.turn());
			Quaternionf turn = matrix(b).getNormalizedRotation(Scratch.turn()).mul(Scratch.turn(from).conjugate());
			if (off == null || side >= 1.0F ? turn.w < 0.0F : turn.dot(off) < 0.0F) {
				turn.mul(-1.0F);
			}
			if (off == null) {
				off = new Quaternionf();
			}
			off.set(turn);
			float sin = (float) Math.sqrt(turn.x * turn.x + turn.y * turn.y + turn.z * turn.z);
			if (sin > 1.0E-5F) {
				float half = (float) Math.atan2(sin, turn.w) * side, k = (float) Math.sin(half) / sin;
				turn.set(turn.x * k, turn.y * k, turn.z * k, (float) Math.cos(half));
			}
			return rows(turn.mul(from));
		}
	}

	/** As above; {@code slope}: how the ground rises toward its head ({@link #slope}), which a body drawn on its side lies along. */
	public static RagdollPose of(RagdollRig rig, double[] points, double ox, double oy, double oz, float side, int sideUp,
		boolean onBack, boolean bird, float spin, float loose, float slope) {
		return of(rig, points, ox, oy, oz, side, sideUp, onBack, bird, spin, loose, slope, null, 1.0F);
	}

	/** As above; {@code way}: how it has been drawn lying up to now ({@code partialTicks} into this tick), null if it's drawn once. */
	static RagdollPose of(RagdollRig rig, double[] points, double ox, double oy, double oz, float side, int sideUp,
		boolean onBack, boolean bird, float spin, float loose, float slope, Lay way, float partialTicks) {
		int used = Scratch.open();
		try {
			return made(rig, points, ox, oy, oz, side, sideUp, onBack, bird, spin, loose, slope, way, partialTicks);
		} finally {
			Scratch.close(used);
		}
	}

	private static RagdollPose made(RagdollRig rig, double[] points, double ox, double oy, double oz, float side, int sideUp,
		boolean onBack, boolean bird, float spin, float loose, float slope, Lay way, float partialTicks) {
		int n = rig.count;
		float[] x = Scratch.floats(n), y = Scratch.floats(n), z = Scratch.floats(n);
		for (int i = 0; i < n; i++) {
			x[i] = (float) (points[i * 3] - ox);
			y[i] = (float) (points[i * 3 + 1] - oy);
			z[i] = (float) (points[i * 3 + 2] - oz);
		}
		float[] now = Scratch.floats(9), rest = Scratch.floats(9);
		RagdollRig.frame(x, y, z, now);
		rig.restFrame(rest);
		float[] r = rotation(now, rest);
		boolean box = bird && !onBack && rig.shape == RagdollRig.Shape.BOX;
		float hx = 0.0F, hz = 0.0F, sinks = 0.0F;
		boolean onSide = side > 0.0F && (onBack || box || rig.shape == RagdollRig.Shape.QUADRUPED);
		float[] physical = r;
		if (onSide) {
			// level along where the head points (or the belly, sat bolt upright), one side to the sky
			float lx = now[3], lz = now[5];
			if (way != null) {
				lx = (float) Math.cos(way.way(partialTicks));
				lz = (float) Math.sin(way.way(partialTicks));
			} else if (lx * lx + lz * lz < 0.04F) {
				lx = now[6];
				lz = now[8];
			}
			float ll = (float) Math.sqrt(lx * lx + lz * lz);
			if (ll < 1.0E-4F) {
				lx = 0.0F;
				lz = 1.0F;
				ll = 1.0F;
			}
			lx /= ll;
			lz /= ll;
			float up = sideUp >= 0 ? 1.0F : -1.0F;
			hx = lx;
			hz = lz;
			float c = 1.0F / (float) Math.sqrt(1.0F + slope * slope), s = slope * c;
			// rows: right (to the sky or the ground), up (the head's way), forward = up x right; on its back, right
			// lies flat and forward (out of the belly) points at the sky
			float[] lying = onBack ? new float[] {lz, 0, -lx, lx, 0, lz, 0, 1, 0}
				: new float[] {-lx * s * up, c * up, -lz * s * up, lx * c, s, lz * c, -lz * up, 0, lx * up};
			if (spin != 0.0F && !onBack) {
				// rolled over: each of its axes turned about the way it lies (its head's), its back to the ground halfway
				spin(lying, lx, lz, spin);
			}
			r = way != null && spin == 0.0F ? way.blend(r, rotation(lying, rest), side) : blend(r, rotation(lying, rest), side);
		}
		// the torso's middle now and standing
		float mx = (x[0] + x[1] + x[2] + x[3]) * 0.25F, my = (y[0] + y[1] + y[2] + y[3]) * 0.25F,
			mz = (z[0] + z[1] + z[2] + z[3]) * 0.25F;
		float sx = (rig.restX[0] + rig.restX[1] + rig.restX[2] + rig.restX[3]) * 0.25F;
		float sy = (rig.restY[0] + rig.restY[1] + rig.restY[2] + rig.restY[3]) * 0.25F;
		float sz = (rig.restZ[0] + rig.restZ[1] + rig.restZ[2] + rig.restZ[3]) * 0.25F;
		if (box) {
			// a box's first four corners are its underside: a bird turns about its middle, not its belly
			mx = x[RagdollRig.BOX_MIDDLE];
			my = y[RagdollRig.BOX_MIDDLE];
			mz = z[RagdollRig.BOX_MIDDLE];
			sx = rig.restX[RagdollRig.BOX_MIDDLE];
			sy = rig.restY[RagdollRig.BOX_MIDDLE];
			sz = rig.restZ[RagdollRig.BOX_MIDDLE];
		}
		if (onSide) {
			// on its side, its middle rests a torso's thickness above the ground (its lowest part); on its back, as far
			// as its back stood above that middle
			float bottom = Float.MAX_VALUE;
			for (int i = 0; i < n; i++) {
				bottom = Math.min(bottom, y[i] - rig.radius[i] - slope * ((x[i] - mx) * hx + (z[i] - mz) * hz));
			}
			float lift = onBack ? (rig.height - sy) * BACK_LIFT : box ? rig.width * 0.5F * SIDE_LIFT
				: rig.radius[RagdollRig.FRONT_RIGHT] * SIDE_LIFT;
			sinks = Math.max(0.0F, my - (bottom + lift)) * side;
			my += (bottom + lift - my) * side;
		}
		Matrix4f body = new Matrix4f();
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 3; col++) {
				body.setRowColumn(row, col, r[row * 3 + col]);
			}
		}
		// translation: m - R * s
		body.setRowColumn(0, 3, mx - (r[0] * sx + r[1] * sy + r[2] * sz));
		body.setRowColumn(1, 3, my - (r[3] * sx + r[4] * sy + r[5] * sz));
		body.setRowColumn(2, 3, mz - (r[6] * sx + r[7] * sy + r[8] * sz));

		Limb[] limbs = switch (rig.shape) {
			case HUMANOID -> HUMANOID;
			case QUADRUPED -> QUADRUPED;
			case BOX, CHAIN -> NONE;
		};
		float[] angles = new float[limbs.length * 3];
		float[] dirs = new float[limbs.length * 3];
		float[] out = Scratch.floats(3);
		// (a beast's leg points the way it does in the world, however its trunk is laid: by the trunk's own frame it went into the ground)
		float[] from = limbs == QUADRUPED && spin == 0.0F && !onBack ? r : physical;
		float laidOut = side * (1.0F - Math.max(0.0F, Math.min(1.0F, loose)));
		for (int l = 0; l < limbs.length; l++) {
			Limb limb = limbs[l];
			float ux = x[limb.tip] - x[limb.root], uy = y[limb.tip] - y[limb.root], uz = z[limb.tip] - z[limb.root];
			// back into the standing body's frame (R transposed), then into the model's (y and z flipped)
			float rx = from[0] * ux + from[3] * uy + from[6] * uz;
			float ry = from[1] * ux + from[4] * uy + from[7] * uz;
			float rz = from[2] * ux + from[5] * uy + from[8] * uz;
			float rl = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
			if (rl > 1.0E-6F) {
				dirs[l * 3] = rx / rl;
				dirs[l * 3 + 1] = ry / rl;
				dirs[l * 3 + 2] = rz / rl;
			}
			if (limbs == HUMANOID && (l == 1 || l == 2) && rl > 1.0E-6F) {
				Vector3f turned = armTo(l == 1 ? -1.0F : 1.0F, rx, -ry, -rz).getEulerAnglesZYX(Scratch.vec());
				out[0] = turned.x;
				out[1] = turned.y;
				out[2] = turned.z;
			} else {
				eulerTo(limb.restX, limb.restY, limb.restZ, rx, -ry, -rz, out);
			}
			for (int k = 0; k < 3; k++) {
				angles[l * 3 + k] = onSide && !onBack ? out[k] + (QUADRUPED_SIDE[l * 3 + k] - out[k]) * laidOut : out[k];
			}
		}
		RagdollPose pose = new RagdollPose(body, onBack ? NONE : limbs, angles, rig.shape, onBack ? side : 0.0F);
		pose.dirs = onBack ? new float[0] : dirs;
		if (rig.shape == RagdollRig.Shape.HUMANOID || rig.shape == RagdollRig.Shape.QUADRUPED) {
			pose.lows = new float[limbs.length];
			for (int l = 0; l < limbs.length; l++) {
				pose.lows[l] = Math.min(y[limbs[l].root] - rig.radius[limbs[l].root], y[limbs[l].tip] - rig.radius[limbs[l].tip]);
			}
		}
		pose.lying = onSide && !onBack ? side : 0.0F;
		if (rig.shape == RagdollRig.Shape.QUADRUPED && !onBack) {
			float high = Float.MAX_VALUE, rx = slope * side * hx, rz = slope * side * hz;
			for (int i = RagdollRig.FR_FOOT; i <= RagdollRig.MIDDLE; i++) {
				// (the balls at the trunk's corners are bigger than the box the physics lies on, and go into the ground)
				high = Math.min(high, y[i] - rig.radius[i] * (i == RagdollRig.MIDDLE ? MIDDLE_BALL : 1.0F) - rx * x[i] - rz * z[i]);
			}
			pose.floor = new Floor(high, rx, rz);
			for (int l = 0; l < limbs.length; l++) {
				// (drawn lying lower than the physics has it, its legs and head go down with it, but not into the ground)
				int tip = limbs[l].tip;
				pose.lows[l] = Math.min(pose.lows[l], Math.max(pose.lows[l] - sinks - (l == 0 ? HEAD_BALL * rig.radius[tip] : 0.0F), pose.floor.at(x[tip], z[tip])));
			}
		}
		if (rig.chain() && !onBack) {
			// (0.5.47) the snout, the back of the head, then every joint back to the tail's tip
			int joints = n - RagdollRig.CHAIN_FIRST;
			float[] line = new float[(joints + 2) * 3];
			line[0] = (x[RagdollRig.TOP_RIGHT] + x[RagdollRig.TOP_LEFT]) * 0.5F;
			line[1] = (y[RagdollRig.TOP_RIGHT] + y[RagdollRig.TOP_LEFT]) * 0.5F;
			line[2] = (z[RagdollRig.TOP_RIGHT] + z[RagdollRig.TOP_LEFT]) * 0.5F;
			line[3] = (x[RagdollRig.BOTTOM_RIGHT] + x[RagdollRig.BOTTOM_LEFT]) * 0.5F;
			line[4] = (y[RagdollRig.BOTTOM_RIGHT] + y[RagdollRig.BOTTOM_LEFT]) * 0.5F;
			line[5] = (z[RagdollRig.BOTTOM_RIGHT] + z[RagdollRig.BOTTOM_LEFT]) * 0.5F;
			for (int j = 0; j < joints; j++) {
				line[6 + j * 3] = x[RagdollRig.CHAIN_FIRST + j];
				line[7 + j * 3] = y[RagdollRig.CHAIN_FIRST + j];
				line[8 + j * 3] = z[RagdollRig.CHAIN_FIRST + j];
			}
			pose.chain = line;
		}
		return pose;
	}

	/**
	 * Andy's pick from Ragdoll Deaths (2026-12-10): a person's knees and elbows bent as the physics has them ({@code
	 * radians}: right arm, left arm, right leg, left leg, as RagdollBody#bends; null for straight). Each limb's upper half
	 * points from its joint to the knee (or elbow) instead of straight at its hand or foot, and its lower half is drawn
	 * bent that far (see {@link LimbSplitter}).
	 */
	public RagdollPose bend(float[] radians) {
		int used = Scratch.open();
		try {
			return bent(radians);
		} finally {
			Scratch.close(used);
		}
	}

	private RagdollPose bent(float[] radians) {
		if (radians == null || radians.length < 4 || limbs != HUMANOID) {
			return this;
		}
		bends = new float[limbs.length];
		straight = angles.clone();
		for (int i = 0; i < 4; i++) {
			int l = i + 1;
			float bend = radians[i];
			Vector3f along = Scratch.vec(dirs[l * 3], dirs[l * 3 + 1], dirs[l * 3 + 2]);
			if (bend == 0.0F || along.lengthSquared() == 0.0F) {
				continue;
			}
			// pointing straight at the hand or foot, turned about its own length so that the elbow or knee juts out partly to the
			// side (one hardly bent less so, or the limb would spin as it begins to bend)
			float side = l % 2 == 1 ? -1.0F : 1.0F, much = Math.min(1.0F, Math.abs(bend) / BENT);
			Quaternionf way = turn(l).rotateY(side * (l >= 3 ? -KNEE_OUT : ELBOW_OUT) * much * much * (3.0F - 2.0F * much));
			bend = Math.copySign(Math.min(Math.abs(bend), most(along, way.transform(Scratch.vec(0.0F, 0.0F, l >= 3 ? -1.0F : 1.0F)).mul(1.0F, -1.0F, -1.0F))), bend);
			bends[l] = bend;
			// two equal halves: the upper turns half the bend toward the knee or elbow, and the hand or foot stays where it is
			turned(l, way.rotateX(-bend * 0.5F));
		}
		return this;
	}

	/** Limb {@code l}'s turn set. */
	private void turned(int l, Quaternionf turn) {
		Vector3f turned = turn.getEulerAnglesZYX(Scratch.vec());
		angles[l * 3] = turned.x;
		angles[l * 3 + 1] = turned.y;
		angles[l * 3 + 2] = turned.z;
	}

	/**
	 * A person's arm ({@code side} -1 the right, 1 the left) turned to point along ({@code dx}, {@code dy}, {@code dz}), a way
	 * in the model's own space: the shortest turn from pointing out to its side. Hanging, up over the head and ahead its elbow
	 * then folds as an elbow does, and no small move of the arm spins it about its own length, except where it can't be: pointing
	 * straight in through the chest. (By the shortest turn from hanging, that was straight up over the head, where an arm often lies.)
	 */
	private static Quaternionf armTo(float side, float dx, float dy, float dz) {
		return Scratch.turn().rotationTo(side, 0.0F, 0.0F, dx, dy, dz).rotateZ(-side * (float) Math.PI * 0.5F);
	}

	/** A limb bent less than this (radians) isn't wholly turned to fold its own way yet: a straight one has none. */
	private static final float FOLDS_WHOLE = 0.4F;
	/** How far (radians) an elbow juts out to its side from straight back, and a knee from straight ahead. */
	private static final float ELBOW_OUT = 1.0F, KNEE_OUT = 0.4F;
	/** Those are for a limb bent this far (radians) or more. */
	private static final float BENT = 1.0F;
	/** How much lower than the lower end of its limb a knee or elbow may be (a share of half the limb). */
	private static final float SAGS = 0.2F;

	/**
	 * The most a limb bends (radians) that points along {@code along} and whose knee or elbow juts out along {@code juts}. Of the
	 * physics only how far it's bent is known, and the elbow of a body lying on its back would be in the ground. So it's
	 * straighter where it lies on its elbow or knee, which is then hardly lower than the lower of the limb's two ends.
	 */
	private float most(Vector3f along, Vector3f juts) {
		Vector3f up = Scratch.vec(body.m01(), body.m11(), body.m21());
		float rises = Math.abs(up.dot(along)), down = -up.dot(juts), whole = (float) Math.sqrt(rises * rises + down * down);
		return whole <= SAGS ? (float) Math.PI : 2.0F * (float) (Math.atan2(rises, down) + Math.asin(SAGS / whole));
	}

	/**
	 * (0.5.40) Hangs every part of the body the ragdoll doesn't drive (wings, tails, necks, a modded mob's legs) loose,
	 * swinging with {@code motion} ({@link LooseParts#motion}); {@code time} in ticks, {@code grounded} lying on the
	 * ground, {@code scale} the body's drawn size. Not on humanoids whose limbs it all drives.
	 */
	public RagdollPose loosen(LooseParts.Motion motion, float time, boolean grounded, float scale) {
		this.loose = motion;
		this.looseTime = time;
		this.looseGrounded = grounded;
		this.looseScale = scale;
		return this;
	}

	/** Turns each row of {@code rows} (a frame's axes) by {@code angle} about the level direction {@code (lx, 0, lz)}. */
	private static void spin(float[] rows, float lx, float lz, float angle) {
		float s = (float) Math.sin(angle), c = (float) Math.cos(angle);
		for (int row = 0; row < 3; row++) {
			float vx = rows[row * 3], vy = rows[row * 3 + 1], vz = rows[row * 3 + 2];
			// Rodrigues: v cos + (a x v) sin + a (a . v)(1 - cos), a = (lx, 0, lz)
			float dot = lx * vx + lz * vz;
			float kx = -lz * vy, ky = lz * vx - lx * vz, kz = lx * vy;
			rows[row * 3] = vx * c + kx * s + lx * dot * (1.0F - c);
			rows[row * 3 + 1] = vy * c + ky * s;
			rows[row * 3 + 2] = vz * c + kz * s + lz * dot * (1.0F - c);
		}
	}

	/** The limbs {@link #limbDirection} knows, in {@link RagdollRig.Shape#QUADRUPED}'s order: its head, then its legs. */
	public static final int HEAD = 0, RIGHT_FRONT = 1, LEFT_FRONT = 2, RIGHT_HIND = 3, LEFT_HIND = 4;

	/**
	 * (Andy 2026-12-01: "the dinos have across the board right now, of no ragdoll") Which way limb {@code limb} points as
	 * the physics has it (a unit vector into {@code out}), in the standing body's own space: y up, +z toward the head, its
	 * right toward -x. For a model that isn't the game's (Jaymo's Powers' dinosaurs) to pose its own bones by. False if
	 * the body has no such limb.
	 */
	public boolean limbDirection(int limb, float[] out) {
		if (limb < 0 || limb * 3 + 2 >= dirs.length) {
			return false;
		}
		out[0] = dirs[limb * 3];
		out[1] = dirs[limb * 3 + 1];
		out[2] = dirs[limb * 3 + 2];
		return out[0] != 0.0F || out[1] != 0.0F || out[2] != 0.0F;
	}

	/**
	 * Which way limb {@code limb} points as it's drawn (a unit vector into {@code out}), in the standing body's own space as
	 * {@link #limbDirection}: the physics' way, or the laid-out pose's while it's drawn settled on its side. For a model that
	 * isn't the mob's own (a butchered animal's bare skeleton, AnimalFrame) to pose its bones as the body would be. False if
	 * the body has no such limb.
	 */
	public boolean drawnDirection(int limb, float[] out) {
		if (limb < 0 || limb >= limbs.length) {
			return false;
		}
		Limb part = limbs[limb];
		org.joml.Vector3f way = Scratch.vec(part.restX(), part.restY(), part.restZ());
		Scratch.turn().rotationZYX(angles[limb * 3 + 2], angles[limb * 3 + 1], angles[limb * 3]).transform(way);
		// the model's space to the standing body's (y and z flipped)
		out[0] = way.x;
		out[1] = -way.y;
		out[2] = -way.z;
		return true;
	}

	/** How far it's drawn lying still on its side (0 as the physics has it, 1 settled on its side), as its limbs should lie. */
	public float lying() {
		return lying;
	}

	/** R = now^T * rest (frames as rows): rest-world vectors to world vectors. Rows of a 3x3 matrix. */
	private static float[] rotation(float[] now, float[] rest) {
		float[] r = Scratch.floats(9);
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 3; col++) {
				float sum = 0;
				for (int k = 0; k < 3; k++) {
					sum += now[k * 3 + row] * rest[k * 3 + col];
				}
				r[row * 3 + col] = sum;
			}
		}
		return r;
	}

	/** (0.5.16) The turn {@code t} of the way from rotation {@code a} to {@code b} (rows of 3x3 matrices), the short way. */
	private static float[] blend(float[] a, float[] b, float t) {
		Quaternionf qa = matrix(a).getNormalizedRotation(Scratch.turn());
		Quaternionf qb = matrix(b).getNormalizedRotation(Scratch.turn());
		return rows(qa.slerp(qb, t));
	}

	private static float[] rows(Quaternionf turn) {
		Matrix3f m = new Matrix3f().set(turn);
		float[] out = Scratch.floats(9);
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 3; col++) {
				out[row * 3 + col] = m.get(col, row);
			}
		}
		return out;
	}

	private static Matrix3f matrix(float[] rows) {
		// JOML takes columns
		return new Matrix3f(rows[0], rows[3], rows[6], rows[1], rows[4], rows[7], rows[2], rows[5], rows[8]);
	}

	/**
	 * The ModelPart rotation (x, y, z: applied z then y then x outermost first, as {@code rotationZYX}) that turns
	 * direction {@code a} into direction {@code d}, the shortest way.
	 */
	static void eulerTo(float ax, float ay, float az, float dx, float dy, float dz, float[] out) {
		float dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (dl < 1.0E-6F) {
			out[0] = out[1] = out[2] = 0;
			return;
		}
		dx /= dl;
		dy /= dl;
		dz /= dl;
		// quaternion from a to d: (a x d, 1 + a.d), normalised
		float cx = ay * dz - az * dy, cy = az * dx - ax * dz, cz = ax * dy - ay * dx;
		float w = 1 + ax * dx + ay * dy + az * dz;
		if (w < 1.0E-5F) {
			// opposite: half a turn about any axis square to a
			if (Math.abs(ax) < 0.9F) {
				cx = 0;
				cy = -az;
				cz = ay;
			} else {
				cx = az;
				cy = 0;
				cz = -ax;
			}
			w = 0;
		}
		float ql = (float) Math.sqrt(cx * cx + cy * cy + cz * cz + w * w);
		float qx = cx / ql, qy = cy / ql, qz = cz / ql, qw = w / ql;
		// rotation matrix rows we need: M = Rz * Ry * Rx gives m20 = -sin y, m21 = cos y sin x, m22 = cos y cos x,
		// m10 = sin z cos y, m00 = cos z cos y
		float m00 = 1 - 2 * (qy * qy + qz * qz);
		float m10 = 2 * (qx * qy + qz * qw);
		float m20 = 2 * (qx * qz - qy * qw);
		float m21 = 2 * (qy * qz + qx * qw);
		float m22 = 1 - 2 * (qx * qx + qy * qy);
		out[1] = (float) Math.asin(Math.max(-1.0F, Math.min(1.0F, -m20)));
		out[0] = (float) Math.atan2(m21, m22);
		out[2] = (float) Math.atan2(m10, m00);
	}

	/** On a just-animated model (see {@code ModelFeatureRendererMixin}): turns each limb to the ragdoll's. */
	public static void apply(Model<?> model, Object state) {
		if (com.jaymoskitchen.client.ragdoll.PackRig.of(model)) {
			// a resource pack's own rig (Fresh Animations' wolf, golem...): its parts aren't vanilla's (see PackRig)
			return;
		}
		if (!(state instanceof EntityRenderState renderState)) {
			return;
		}
		RagdollPose pose = renderState.getData(KEY);
		if (pose != null) {
			pose.pose(pose.top(model.root()));
		} else {
			// (a model whose limbs were split for a bending body is drawn whole again for anything else)
			LimbSplitter.rest(RiseFloor.top(model.root()));
			LooseParts.apply(model, renderState);
		}
	}

	/** The names a GeckoLib body's bones go by for each humanoid limb ({@link #HUMANOID}). */
	static final String[][] GEO_BONES = {{"head", "Head"}, {"right_arm", "rightArm", "RightArm"}, {"left_arm", "leftArm", "LeftArm"},
		{"right_leg", "rightLeg", "RightLeg"}, {"left_leg", "leftLeg", "LeftLeg"}};

	/** The names a four-legged GeckoLib body's bones go by, in {@link #QUADRUPED}'s order (a bone-burrower's front legs are its arms). */
	private static final String[][] GEO_QUADRUPED_BONES = {{"head", "Head"}, {"right_front_leg", "right_arm", "rightArm", "RightArm"},
		{"left_front_leg", "left_arm", "leftArm", "LeftArm"}, {"right_hind_leg", "right_leg", "rightLeg", "RightLeg"},
		{"left_hind_leg", "left_leg", "leftLeg", "LeftLeg"}};

	/**
	 * A GeckoLib body's limbs follow the physics too, if it's built like a person (or on four legs) and has bones by these
	 * names (they turn the other way about x and y from the game's parts). Its animation goes no further.
	 * <p>
	 * Andy (2026-12-02, a grave-gnawer's clip): "Grave gnawers dont ragdoll correctly". GeckoLib adds what we set to the
	 * turn a bone is modelled with, and a hunched body (a gnawer is bent double: hips, chest and neck each tipped forward,
	 * arms swung out ahead) kept that hunch on the ground: chest and head sat up off it, arms reared into the air. So the
	 * limbs are set outright, the hunch is taken out of everything they hang from, and the straightened body is laid with
	 * its spine where the ragdoll's runs.
	 */
	public static void geo(com.geckolib.renderer.base.RenderPassInfo<?> info) {
		RagdollPose pose = (Object) info.renderState() instanceof EntityRenderState state ? state.getData(KEY) : null;
		if (pose == null || pose.limbs.length == 0
			|| pose.shape != RagdollRig.Shape.HUMANOID && pose.shape != RagdollRig.Shape.QUADRUPED) {
			return;
		}
		String[][] names = pose.shape == RagdollRig.Shape.HUMANOID ? GEO_BONES : GEO_QUADRUPED_BONES;
		info.addBoneUpdater((pass, bones) -> {
			try {
				com.geckolib.animation.state.BoneSnapshot[] found = new com.geckolib.animation.state.BoneSnapshot[names.length];
				for (int l = 0; l < found.length; l++) {
					for (String name : names[l]) {
						found[l] = bones.get(name).orElse(null);
						if (found[l] != null) {
							break;
						}
					}
				}
				if (pose.shape == RagdollRig.Shape.QUADRUPED && (found[1] == null || found[2] == null || found[3] == null || found[4] == null)) {
					// not four legs by these names: a modded beast lies as it stood, as before
					return;
				}
				GeoStraighten.spine(bones, found, pose.shape == RagdollRig.Shape.HUMANOID);
				// (a GeckoLib bone isn't cut at the knee: its limbs point straight at the hand or foot)
				float[] turns = pose.straight != null ? pose.straight : pose.angles;
				for (int l = 0; l < pose.limbs.length && l < found.length; l++) {
					if (found[l] != null) {
						GeoStraighten.set(found[l], -turns[l * 3], -turns[l * 3 + 1], turns[l * 3 + 2]);
					}
				}
			} catch (RuntimeException | LinkageError e) {
				PoseGuard.failed(e, pass.renderState());
			}
		});
	}

	/**
	 * Lays the limbs of a model already posed {@code share} of the way from there to how they lie here (a body getting up
	 * from it, {@link RisePose}).
	 */
	void lay(ModelPart root, float share) {
		settle(root);
		for (int l = 0; l < limbs.length; l++) {
			ModelPart part = find(root, limbs[l].part);
			if (part != null) {
				BalanceDraw.turn(part, BalanceDraw.turn(part).slerp(turn(l), share));
			}
		}
	}

	/** How each part of the model that hangs loose here hangs ({@link LooseParts}), none for a person. The model is left as it was. */
	java.util.Map<ModelPart, Quaternionf> hung(ModelPart root) {
		if (loose == null || shape == RagdollRig.Shape.HUMANOID || chain != null) {
			return java.util.Map.of();
		}
		java.util.Set<String> skip = new java.util.HashSet<>();
		for (Limb limb : limbs) {
			skip.add(limb.part);
		}
		return LooseParts.hung(root, body, looseScale, loose, looseTime, skip);
	}

	/** What its limbs hang from: see {@link RiseFloor#top}. */
	private ModelPart top(ModelPart root) {
		return shape == RagdollRig.Shape.HUMANOID ? RiseFloor.top(root) : root;
	}

	/** The turn of limb {@code l} ({@link #HUMANOID}'s order for a person). */
	Quaternionf turn(int l) {
		return Scratch.turn().rotationZYX(angles[l * 3 + 2], angles[l * 3 + 1], angles[l * 3]);
	}

	/** As above, of a limb that's drawn in one piece: straight at the hand or foot. */
	Quaternionf whole(int l) {
		float[] turns = straight != null ? straight : angles;
		return Scratch.turn().rotationZYX(turns[l * 3 + 2], turns[l * 3 + 1], turns[l * 3]);
	}

	/** How far the arm is folded that's drawn in two halves, the right one or the left (radians): what its hand holds goes with it. */
	float elbow(boolean right) {
		return shape == RagdollRig.Shape.HUMANOID && !stiff[right ? 0 : 1] ? drawn(right ? 1 : 2) : 0.0F;
	}

	/** Arms the model it was last drawn on couldn't be cut at. */
	private final boolean[] stiff = new boolean[2];

	/** How much of arms folded on the chest is still in it as it goes limp (1 to 0), and that on the model it was last drawn on. */
	float tucked;
	private float tucks;

	/** How far the head was off the neck in the pose it fell out of (pixels), null for not at all. */
	org.joml.@org.jspecify.annotations.Nullable Vector3f headWas;
	/** The limbs (by their place in {@link #limbs}, null for none) as the pose it fell out of had them, how far the first ones here were from that, and how much of it is left: see {@link ClientRagdolls.Track#armsWere}. */
	Quaternionf[] armsWere, armsOff;
	float rolls;

	private Tuck tuck() {
		return steady == null ? null : steady.tuck;
	}

	/** As {@link #fold}, with what's left of {@link #tucked} in it. */
	private float drawn(int l) {
		return l < 3 ? fold(l) + (BalanceDraw.TUCKED - fold(l)) * tucks : fold(l);
	}

	/** How far limb {@code l} is folded (radians). */
	float fold(int l) {
		return bends == null ? 0.0F : bends[l];
	}

	/**
	 * A person who folds its arms on its chest as one part (an illager that isn't fighting) has two others, not drawn then:
	 * those are drawn while it catches its balance, lies or gets up, as they have hands to put out. Its own animation sets which
	 * each frame. True if it had them folded. If it hadn't, both are left as they are: one that lost an arm has the pair hidden
	 * already, and only the arm it kept is shown.
	 */
	static boolean unfoldArms(ModelPart root) {
		ModelPart pair = pair(root);
		if (pair == null || !pair.visible) {
			return false;
		}
		pair.visible = false;
		root.getChild("right_arm").visible = root.getChild("left_arm").visible = true;
		return true;
	}

	/** The two arms folded on the chest as one part, of a model that has two others too: its own, or its trunk's (a player born an illager, in Jaymo's Kingdoms). */
	static ModelPart pair(ModelPart root) {
		return root.hasChild("right_arm") && root.hasChild("left_arm") ? find(root, "arms") : null;
	}

	/** A model pixel as it's drawn (blocks), 0 if that isn't known; and how low each limb's own points are (blocks, as {@link #body}). */
	private float pixel;
	private float[] lows;
	/** The ground a body on four legs lies on (as {@link #body}), null for any other. */
	private Floor floor;
	private boolean settled;
	private float settles;
	/** No limb is raised further than this (radians) to settle it. */
	private static final float SETTLES = 0.6F;

	/** What a body being drawn from tick to tick was set right by before, and when this is (ticks); null for one drawn once. */
	SteadyLimbs steady;
	double time;
	/** Who it is and what it wears, null if that isn't known. */
	private java.util.UUID who;
	private WornBulk.Body worn;

	/** What {@link #settle} needs to know: {@code pixel}, a model pixel as it's drawn (blocks), and how much of it is to be done (0 to 1). */
	public RagdollPose sized(double pixel, float share) {
		this.pixel = (float) pixel;
		this.settles = share;
		return this;
	}

	private boolean whole;

	/** Some models are made bigger than they're drawn up (a horse, a husk): a pixel of what hangs on {@code root} is that much bigger too. */
	private void sized(ModelPart root) {
		if (!whole) {
			whole = true;
			pixel *= root.getInitialPose().yScale();
		}
	}

	/** It's a frame of {@code track}'s body: see {@link SteadyLimbs#right}. */
	public RagdollPose steadied(ClientRagdolls.Track track, float partialTicks) {
		track.steadies(this, partialTicks);
		who = track.who;
		return this;
	}

	/**
	 * Before a person's limbs are read, for the model they're drawn on: its head on its cheek ({@link #cheek}), each limb
	 * out of the trunk, the head and the limb beside it ({@link Apart}), and raised until no corner of it is lower than the physics has that limb, which knows it as a few balls: a square hand or
	 * elbow would be in the ground. To be called before {@link #body} is used too, as that is set right as well.
	 */
	public void settle(ModelPart root) {
		int used = Scratch.open();
		try {
			settled(root);
		} finally {
			Scratch.close(used);
		}
	}

	private void settled(ModelPart root) {
		sized(root);
		if (settles <= 0.0F) {
			return;
		}
		if (settled || !(shape == RagdollRig.Shape.HUMANOID || floor != null && pixel > 0.0F)) {
			return;
		}
		settled = true;
		for (int l = 1; l < 5 && bends != null && straight != null; l++) {
			ModelPart limb = bends[l] == 0.0F ? null : find(root, limbs[l].part);
			if (limb != null && RiseFloor.boxesOf(root)[l].length > 0 && LimbSplitter.split(root, limb) == null) {
				// (one this model can't cut, too short or built some other way, points straight at its hand or foot)
				System.arraycopy(straight, l * 3, angles, l * 3, 3);
				bends[l] = 0.0F;
				if (l < 3) {
					stiff[l - 1] = true;
				}
			}
		}
		if (steady != null && floor == null && pixel > 0.0F) {
			worn = WornBulk.of(steady, who, time, stands(), root);
		}
		if (steady != null && steady.still(lies(), time)) {
			still = true;
			for (int l = 0; l < 5 && (floor == null || limbs == QUADRUPED); l++) {
				turned(l, steady.answer[l]);
			}
			body.m31(body.m31() + steady.lifted);
			System.arraycopy(steady.outs, 0, outs, 0, 4);
			// (while the arms still come from where the balance had them, they go on moving)
			outsKnown = armsWere == null || rolls <= 0.0F;
			return;
		}
		float high = body.m31();
		if (floor != null && pixel > 0.0F) {
			beast(root);
		} else {
			RiseFloor.worn = worn;
			try {
				person(root);
			} finally {
				RiseFloor.worn = null;
			}
		}
		if (steady != null) {
			for (int l = 0; l < 5 && l < limbs.length; l++) {
				steady.answers(l, turn(l));
			}
			steady.lifted = body.m31() - high;
		}
	}

	/** How far each arm's shoulder is drawn out to its side, and each leg's hip down (pixels): {@link Apart#out}, {@link Apart#down}. */
	private final float[] outs = new float[4];
	private boolean outsKnown;

	/** Draws limb {@code l}'s shoulder or hip out of the trunk, as it's turned at last: from the first frame, or one the balance had out would snap in and come out again. */
	private void out(ModelPart root, int l, ModelPart limb) {
		if (!outsKnown && pixel > 0.0F) {
			outs[l - 1] = l < 3 ? Apart.out(root, l, BalanceDraw.turn(limb), null, find(root, "head") != null ? turn(0) : null) : Apart.down(root, l, BalanceDraw.turn(limb));
			if (steady != null) {
				steady.outs[l - 1] = outs[l - 1];
			}
			outsKnown = l == 4;
		}
		if (l < 3) {
			limb.x += l == 1 ? -outs[0] : outs[1];
		} else {
			limb.y += outs[l - 1];
		}
	}

	/** It's drawn as it was the last time: see {@link SteadyLimbs#still}. */
	private boolean still;

	/** All that says how it lies, before it's settled. */
	private float[] lies() {
		float[] out = Scratch.floats(angles.length + 27);
		System.arraycopy(angles, 0, out, 0, angles.length);
		int n = angles.length;
		for (int i = 0; i < 4 && bends != null && i < bends.length - 1; i++) {
			out[n + i] = bends[i + 1];
		}
		for (int i = 0; i < 5 && lows != null && i < lows.length; i++) {
			out[n + 4 + i] = lows[i] - body.m31();
		}
		for (int c = 0; c < 3; c++) {
			for (int r = 0; r < 3; r++) {
				out[n + 9 + c * 3 + r] = body.get(c, r);
			}
		}
		if (floor != null) {
			out[n + 18] = floor.at(body.m30(), body.m32()) - body.m31();
			out[n + 19] = floor.x();
			out[n + 20] = floor.z();
		}
		out[n + 21] = pixel;
		out[n + 22] = settles;
		out[n + 23] = lying;
		out[n + 24] = worn == null ? 0.0F : worn.sum();
		return out;
	}

	/** A trunk this far up (the cosine) still stands. */
	private static final float UPRIGHT = 0.7F;

	private boolean stands() {
		return body.m11() > UPRIGHT * body.getScale(Scratch.vec(0.0F, 0.0F, 0.0F)).y;
	}

	/** {@link #settle} for a person. */
	private void person(ModelPart root) {
		Quaternionf head = turn(0);
		Quaternionf[] turns = Scratch.five(), rights = Scratch.five();
		for (int l = 0; l < 5; l++) {
			rights[l] = turn(l).conjugate();
		}
		cheek(root);
		if (pixel <= 0.0F || lows == null) {
			return;
		}
		Matrix4f seen = Scratch.mat(body).rotateY((float) Math.PI);
		if (!root.hasChild("body")) {
			// (in one piece: the whole of it is lifted onto the ground its points lie on)
			float under = Math.min(Math.min(lows[0], Math.min(lows[1], lows[2])), Math.min(lows[3], lows[4])) - RiseFloor.whole(root, seen, pixel);
			body.m31(body.m31() + Math.max(0.0F, Math.min(under, RAISED * pixel)) * settles);
			return;
		}
		float size = pixel;
		float[] folds = Scratch.floats(4);
		for (int l = 0; l < 5; l++) {
			turns[l] = turn(l);
			if (l > 0) {
				folds[l - 1] = fold(l);
			}
		}
		Vector3f up = Scratch.vec(body.m01(), -body.m11(), -body.m21());
		Quaternionf[] out = Scratch.five();
		for (int n = 0; n < 2; n++) {
			out[0] = turns[0];
			for (int l = 1; l < 5; l++) {
				out[l] = Scratch.turn(turns[l]);
			}
			if (Apart.push(root, out, folds, up, true)) {
				for (int l = 1; l < 5; l++) {
					turns[l].slerp(out[l], settles);
				}
			}
			// (and out of the body again if the ground has raised any)
			boolean raised = false;
			for (int l = 0; l < 5 && n == 0; l++) {
				raised |= RiseFloor.raise(root, seen, turns, folds, size, BalanceDraw.ORIGIN, l, lows[l], SETTLES, settles, true) != null;
			}
			if (!raised) {
				break;
			}
		}
		for (int l = 0; l < 5; l++) {
			rights[l].premul(turns[l]);
		}
		if (steady != null) {
			Quaternionf[] own = Scratch.five();
			for (int l = 0; l < 5; l++) {
				own[l] = l == 0 ? head : turn(l);
			}
			steady.right(rights, own, time, stands());
		}
		for (int l = 0; l < 5; l++) {
			// (each one's own turn, as it was before its head was laid on its cheek)
			turns[l].set(rights[l]).mul(l == 0 ? head : turn(l));
			turned(l, turns[l]);
		}
		// then the whole of it: on its side it lies on a shoulder that's bigger than its ball
		float floor = Math.min(Math.min(lows[0], Math.min(lows[1], lows[2])), Math.min(lows[3], lows[4]));
		RiseFloor.worn = null;
		float deep = floor - RiseFloor.lowest(root, seen, turns, folds, size, BalanceDraw.ORIGIN);
		if (worn != null) {
			// (its arms and head have lifted themselves for what's on them)
			RiseFloor.worn = worn;
			deep = Math.max(deep, floor - RiseFloor.lowest(root, seen, turns, folds, size, BalanceDraw.ORIGIN, 3, 6));
		}
		for (int l = 1; l < 5; l++) {
			// (its shoulders and hips are drawn out of the trunk: one that lies on an arm or sits on its legs is the higher for it)
			outs[l - 1] = l < 3 ? Apart.out(root, l, turns[l], null, turns[0]) : Apart.down(root, l, turns[l]);
			if (steady != null) {
				steady.outs[l - 1] = outs[l - 1];
			}
			float goes = outs[l - 1] * (l == 1 ? up.x : l == 2 ? -up.x : -up.y);
			if (goes > 0.0F) {
				RiseFloor.worn = l > 2 ? worn : null;
				deep = Math.max(deep, floor - RiseFloor.lowest(root, seen, turns, folds, size, BalanceDraw.ORIGIN, l, l + 1) + goes * size);
			}
		}
		// (but for arms still on their way from where the balance had them: those aren't drawn turned so)
		outsKnown = armsWere == null || rolls <= 0.0F;
		if (deep > 0.0F) {
			body.m31(body.m31() + Math.min(deep, RAISED * size) * settles);
		}
	}

	/** {@link #settle} for one on four legs. */
	private void beast(ModelPart root) {
		Matrix4f seen = Scratch.mat(body).rotateY((float) Math.PI);
		// a trunk on its side is wider than the balls the physics lies it on
		float deep = BeastRise.under(root, seen, pixel, floor);
		if (deep > 0.0F) {
			float lift = Math.min(deep, LIFTS * pixel) * settles;
			body.m31(body.m31() + lift);
			seen.m31(seen.m31() + lift);
		}
		Object shape = BeastRise.sprawl(root);
		if (shape == null || limbs != QUADRUPED) {
			return;
		}
		Quaternionf[] turns = Scratch.five(), own = Scratch.five();
		for (int l = 0; l < 5; l++) {
			own[l] = turn(l);
			turns[l] = steady == null ? turn(l) : steady.beast[l].from(own[l], time);
		}
		Sprawl.push(shape, turns, seen, pixel, lows);
		for (int l = 0; l < 5; l++) {
			turns[l] = Scratch.turn(own[l]).slerp(turns[l], settles);
			if (steady != null) {
				steady.beast[l].to(turns[l], own[l], time);
			}
			turned(l, turns[l]);
		}
		// legs that couldn't be got out of the ground (they'd be in the trunk) hold it up
		float props = Math.min(PROPS, Math.max(0.0F, Sprawl.under(shape, turns, seen, pixel, floor))) * settles;
		body.m31(body.m31() + (steady == null ? props : steady.props(props, time)) * pixel);
	}

	/** The legs under a beast lift it no more than this (pixels). */
	private static final float PROPS = 4.0F;
	/** Nor the whole body further than this (pixels). */
	private static final float LIFTS = 5.0F;
	/** Nor a person, who may lie on an arm whose shoulder is drawn out of the trunk, further than this (pixels). */
	private static final float RAISED = 7.0F;

	/**
	 * The physics knows a head as a ball, so a big nose goes into the ground under a body lying on its face. Such a head lies on
	 * its cheek instead: turned about its own length as far as the body has gone over from lying on its side, so the same cheek
	 * stays down and it never turns faster than the body does.
	 */
	private void cheek(ModelPart root) {
		ModelPart face = find(root, "head");
		if (face == null || !face.hasChild("nose")) {
			return;
		}
		Quaternionf head = turn(0);
		float down = -up(head.transform(Scratch.vec(0.0F, 0.0F, -1.0F)));
		if (down <= 0.0F) {
			return;
		}
		float stands = up(head.transform(Scratch.vec(0.0F, -1.0F, 0.0F)));
		float over = (float) Math.asin(Math.min(1.0F, down)) * Math.max(0.0F, 1.0F - stands * stands);
		turned(0, head.rotateY(over).rotateX(-CHIN * over / ((float) Math.PI * 0.5F)));
	}

	/** How far (radians) the chin is up when the head lies on its cheek, so that the nose is over the shoulder and not in it. */
	static final float CHIN = 0.5F;

	/** How far up a way in the model's own space (y down) points as the body lies. */
	private float up(Vector3f way) {
		return body.m01() * way.x - body.m11() * way.y - body.m21() * way.z;
	}

	private void pose(ModelPart root) {
		int used = Scratch.open();
		try {
			posed(root);
		} finally {
			Scratch.close(used);
		}
	}

	private void posed(ModelPart root) {
		if (shape == RagdollRig.Shape.HUMANOID) {
			tucks = Tuck.opens(root, tuck()) ? tucked : 0.0F;
		}
		settle(root);
		if (root.hasChild("body")) {
			// the torso is the whole model's turn: its own animation (crouching, breathing) is undone
			ModelPart body = root.getChild("body");
			if (shape == RagdollRig.Shape.HUMANOID) {
				// (0.5.10) back to rest, pivots too: Powers' eased poses bend at the hips and shift the upper body
				body.resetPose();
				ModelPart upper = RiseFloor.upper(root);
				if (upper != null) {
					upper.resetPose();
				}
			}
		}
		// (0.5.68) a modded four-legged body's own legs and head, by what they are rather than vanilla's names
		// (only on models without vanilla's legs: a horse's head inside its "head_parts" stays loose as before)
		Stand[] stands = limbs == QUADRUPED && find(root, "right_front_leg") == null && find(root, "right_hind_leg") == null
			? STANDS.computeIfAbsent(root, RagdollPose::stands) : null;
		for (int l = 0; l < limbs.length; l++) {
			ModelPart part = find(root, limbs[l].part);
			if (part == null) {
				if (stands != null && stands[l] != null) {
					stands[l].turn(angles[l * 3], angles[l * 3 + 1], angles[l * 3 + 2]);
				}
				continue;
			}
			if (shape == RagdollRig.Shape.HUMANOID) {
				PartPose rest = part.getInitialPose();
				part.x = rest.x();
				part.y = rest.y();
				part.z = rest.z();
			}
			part.xRot = angles[l * 3];
			part.yRot = angles[l * 3 + 1];
			part.zRot = angles[l * 3 + 2];
			if (armsWere != null && shape == RagdollRig.Shape.HUMANOID && armsWere[l] != null) {
				Quaternionf turn = BalanceDraw.turn(part);
				if (armsOff[l] == null) {
					armsOff[l] = new Quaternionf(turn).conjugate().mul(armsWere[l]);
				}
				BalanceDraw.turn(part, turn.mul(Scratch.turn().slerp(armsOff[l], rolls)));
				if (l == 0 && headWas != null) {
					part.x += headWas.x * rolls;
					part.y += headWas.y * rolls;
					part.z += headWas.z * rolls;
				}
			}
			if (shape == RagdollRig.Shape.HUMANOID && l > 0) {
				out(root, l, part);
			}
			if (tucks > 0.0F && (l == 1 || l == 2)) {
				Vector3f at = Scratch.vec();
				Quaternionf from = Scratch.turn();
				Tuck.of(root, l == 1, tuck(), at, from);
				at.lerp(Scratch.vec(part.x, part.y, part.z), 1.0F - tucks);
				part.setPos(at.x, at.y, at.z);
				BalanceDraw.turn(part, from.slerp(BalanceDraw.turn(part), 1.0F - tucks));
			}
		}
		if (shape == RagdollRig.Shape.HUMANOID) {
			Apart.hem(root, settles);
		}
		if (leaves != null) {
			BeastDraw.leave(root, leaves, left);
		}
		bendLimbs(root);
		if (curl > 0.0F) {
			curl(root);
		}
		// (0.5.47) a snake's body laid along its chain, segment by segment
		java.util.Set<String> spine = chain != null ? ChainSpine.apply(root, body, looseScale, chain) : null;
		// (humanoids only when their arms aren't the ones the ragdoll knows: a modded brute's, a villager's folded arms)
		if (loose != null && (shape != RagdollRig.Shape.HUMANOID || find(root, "right_arm") == null)) {
			java.util.Set<String> skip = limbs == QUADRUPED ? BEASTS : new java.util.HashSet<>();
			if (skip == BEASTS && (stands != null || curl > 0.0F || spine != null)) {
				skip = new java.util.HashSet<>(BEASTS);
			}
			for (int l = 0; l < limbs.length && skip != BEASTS; l++) {
				skip.add(limbs[l].part);
			}
			for (int l = 0; stands != null && l < limbs.length; l++) {
				if (stands[l] != null && find(root, limbs[l].part) == null) {
					skip.add(stands[l].name);
				}
			}
			if (curl > 0.0F) {
				java.util.Collections.addAll(skip, SPIDER_LEGS);
			}
			if (spine != null) {
				skip.addAll(spine);
			}
			Object shape = pixel > 0.0F && settles > 0.0F && floor != null && limbs == QUADRUPED ? BeastRise.sprawl(root) : null;
			LooseParts.Lies lies = null;
			if (shape != null) {
				Quaternionf[] legs = Scratch.five();
				for (int l = 0; l < 5; l++) {
					legs[l] = turn(l);
				}
				lies = new LooseParts.Lies(shape, legs, pixel, floor, settles, still && steady.rested());
			}
			LooseParts.apply(root, body, looseScale, loose, looseTime, looseGrounded, skip, lies);
		}
		for (String[] overlay : OVERLAYS) {
			if (root.hasChild(overlay[0]) && root.hasChild(overlay[1])) {
				over(root.getChild(overlay[0]), root.getChild(overlay[1]));
			}
		}
	}

	/** The parts of one on four legs that are posed as limbs: no others are, with vanilla's names for them. */
	private static final java.util.Set<String> BEASTS = java.util.Arrays.stream(QUADRUPED).map(limb -> limb.part)
		.collect(java.util.stream.Collectors.toUnmodifiableSet());

	/** {@code part} posed as {@code as} is. */
	private static void over(ModelPart part, ModelPart as) {
		part.x = as.x;
		part.y = as.y;
		part.z = as.z;
		part.xRot = as.xRot;
		part.yRot = as.yRot;
		part.zRot = as.zRot;
		part.xScale = as.xScale;
		part.yScale = as.yScale;
		part.zScale = as.zScale;
	}

	/** Each bent arm and leg drawn in two halves (see {@link #bend}); the rest of the model's limbs whole. */
	private void bendLimbs(ModelPart root) {
		LimbSplitter.rest(root);
		if (bends == null && tucks <= 0.0F) {
			return;
		}
		for (int l = 1; l < limbs.length; l++) {
			float bend = drawn(l);
			if (bend == 0.0F) {
				continue;
			}
			ModelPart part = find(root, limbs[l].part);
			LimbSplitter.Split split = part == null ? null : LimbSplitter.split(root, part);
			if (split != null) {
				LimbSplitter.show(split, bend);
				if (l < 3) {
					stiff[l - 1] = false;
				}
			} else if (part != null && straight != null && shape == RagdollRig.Shape.HUMANOID && RiseFloor.above(root, l)) {
				// (what hangs on its upper half only, a pauldron, or has nothing to draw, as the arms of a cloak's cloth, goes by that half)
				continue;
			} else if (part != null && straight != null) {
				// a limb this model can't cut (too short, or built some other way) points straight at its hand or foot
				part.xRot = straight[l * 3];
				part.yRot = straight[l * 3 + 1];
				part.zRot = straight[l * 3 + 2];
				if (l < 3) {
					stiff[l - 1] = true;
				}
			}
		}
	}

	/** (0.5.19) A spider's eight legs curled in toward the belly, from how they stand. */
	private void curl(ModelPart root) {
		for (String name : SPIDER_LEGS) {
			ModelPart part = find(root, name);
			if (part == null) {
				continue;
			}
			PartPose rest = part.getInitialPose();
			float down = Math.copySign(CURL_DOWN, rest.zRot());
			part.zRot = rest.zRot() + (down - rest.zRot()) * curl;
			part.yRot = rest.yRot() * (1.0F - (1.0F - CURL_GATHER) * curl);
			part.xRot = rest.xRot();
		}
	}

	/**
	 * (0.5.68) Andy: "the deer also fell with their bodies clipping into the ground as corpses, they should flop".
	 * Cube Animals' (and other modded) four-legged models call their legs "frontleg", "BackLegL" or "FrontLeg1", often
	 * inside a group and a wrapper turned a quarter round, so the ragdoll never moved them: they hung loose from a body
	 * lying on the ground and went straight through it. A part the ragdoll drives this way, found by what it is.
	 */
	private record Stand(String name, ModelPart part, ModelPart[] chain) {
		/**
		 * Turns it as a vanilla limb would be turned ({@code x, y, z}: that limb's rotation from standing, in the
		 * model's space), from however it stood, whatever its parents' turn.
		 */
		void turn(float x, float y, float z) {
			Quaternionf standingChain = Scratch.turn(), nowChain = Scratch.turn(), q = Scratch.turn();
			for (ModelPart p : chain) {
				PartPose rest = p.getInitialPose();
				standingChain.mul(q.rotationZYX(rest.zRot(), rest.yRot(), rest.xRot()));
				nowChain.mul(q.rotationZYX(p.zRot, p.yRot, p.xRot));
			}
			PartPose rest = part.getInitialPose();
			Quaternionf standing = Scratch.turn(standingChain).mul(q.rotationZYX(rest.zRot(), rest.yRot(), rest.xRot()));
			Quaternionf target = Scratch.turn().rotationZYX(z, y, x).mul(standing);
			Quaternionf local = nowChain.conjugate().mul(target);
			org.joml.Vector3f euler = local.getEulerAnglesZYX(Scratch.vec());
			part.xRot = euler.x;
			part.yRot = euler.y;
			part.zRot = euler.z;
		}
	}

	private static final java.util.Map<ModelPart, Stand[]> STANDS = new java.util.WeakHashMap<>();

	/**
	 * A four-legged model's head and legs in {@link #QUADRUPED}'s order (null where not found): the shallowest part called
	 * "head"; the legs are the outermost parts with "leg" in their names that draw something, if there are just four:
	 * the two furthest forward (toward -z, as the model stands) the front ones, each pair's right one on -x.
	 */
	private static Stand[] stands(ModelPart root) {
		Stand[] out = new Stand[QUADRUPED.length];
		List<Stand> legs = new ArrayList<>();
		List<Stand> heads = new ArrayList<>();
		collect(root, new ModelPart[0], legs, heads);
		if (!heads.isEmpty()) {
			heads.sort(java.util.Comparator.comparingInt(h -> h.chain.length));
			out[0] = heads.get(0);
		}
		if (legs.size() == 4) {
			float[][] at = new float[4][];
			for (int i = 0; i < 4; i++) {
				at[i] = pivot(legs.get(i));
			}
			Integer[] order = {0, 1, 2, 3};
			java.util.Arrays.sort(order, (a, b) -> Float.compare(at[a][2], at[b][2]));
			int[] front = {order[0], order[1]}, hind = {order[2], order[3]};
			boolean frontSwap = at[front[0]][0] > at[front[1]][0], hindSwap = at[hind[0]][0] > at[hind[1]][0];
			out[1] = legs.get(frontSwap ? front[1] : front[0]);
			out[2] = legs.get(frontSwap ? front[0] : front[1]);
			out[3] = legs.get(hindSwap ? hind[1] : hind[0]);
			out[4] = legs.get(hindSwap ? hind[0] : hind[1]);
		}
		return out;
	}

	private static void collect(ModelPart part, ModelPart[] chain, List<Stand> legs, List<Stand> heads) {
		ModelPart[] next = java.util.Arrays.copyOf(chain, chain.length + 1);
		next[chain.length] = part;
		for (java.util.Map.Entry<String, ModelPart> e : ((com.jaymoskitchen.client.mixin.ModelPartAccessor) (Object) part)
			.jaymoskitchen$children().entrySet()) {
			String name = e.getKey();
			String lower = name.toLowerCase(java.util.Locale.ROOT);
			ModelPart child = e.getValue();
			if (lower.equals("head")) {
				heads.add(new Stand(name, child, next));
				continue;
			}
			if (lower.contains("leg") && !((com.jaymoskitchen.client.mixin.ModelPartAccessor) (Object) child).jaymoskitchen$cubes().isEmpty()) {
				legs.add(new Stand(name, child, next));
				continue;
			}
			collect(child, next, legs, heads);
		}
	}

	/** Where a part hinges, as the model stands (pixels, the model's space). */
	private static float[] pivot(Stand stand) {
		Matrix4f m = Scratch.mat();
		Quaternionf q = Scratch.turn();
		for (ModelPart p : stand.chain) {
			PartPose rest = p.getInitialPose();
			m.translate(rest.x(), rest.y(), rest.z()).rotate(q.rotationZYX(rest.zRot(), rest.yRot(), rest.xRot()));
		}
		PartPose rest = stand.part.getInitialPose();
		org.joml.Vector3f at = m.transformPosition(Scratch.vec(rest.x(), rest.y(), rest.z()));
		return new float[] {at.x, at.y, at.z};
	}

	/** A part on the model's root, or on its body (some models hang their legs from the body). */
	private static ModelPart find(ModelPart root, String name) {
		return RiseFloor.part(root, name);
	}
}
