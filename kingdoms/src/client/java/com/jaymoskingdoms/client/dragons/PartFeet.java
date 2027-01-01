package com.jaymoskingdoms.client.dragons;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Sets a ModelPart dragon's two legs and its tail on the ground it's really on, over its own pose: {@link Grounding} for
 * the ones that aren't GeckoLib's. A leg is one piece, or a thigh, a shin and a foot. Lengths are its model's pixels, y down.
 */
final class PartFeet {
	/** A leg and its foot: the parts from the body out (one; or the thigh, the hock fixed to it, the shin, the foot), and the sole's corners in the last one's space. */
	record Leg(ModelPart[] parts, Vector3f[] corners) {
	}

	/** Where a leg stands as the body does: the middle of its sole, and its hip. */
	record Stood(Vector3f sole, Vector3f hip) {
	}

	/** How far a one-piece leg may be drawn up into the body, and let down out of it, of its length. */
	private static final float DRAWN = 0.35F, OUT = 0.10F;
	/** How near straight, and how near shut, a knee goes; and how far under its hip an ankle is kept, of the leg's length. */
	private static final float STRAIGHT = 0.995F, SHUT = 1.1F, LOWEST = 0.35F;
	/** The furthest a tail's joint turns up off the ground (radians), and how far off it it's kept (pixels). */
	private static final float TURN_MOST = 0.9F, CLEAR = 0.3F;

	private PartFeet() {
	}

	/** A part's place and turn within {@code m} (pixels). */
	static Matrix4f in(Matrix4f m, ModelPart part) {
		return new Matrix4f(m).translate(part.x, part.y, part.z).rotate(turned(part)).scale(part.xScale, part.yScale, part.zScale);
	}

	private static Quaternionf turned(ModelPart part) {
		return new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
	}

	private static void turn(ModelPart part, Quaternionf to) {
		Vector3f angles = to.normalize().getEulerAnglesZYX(new Vector3f());
		part.setRotation(angles.x, angles.y, angles.z);
	}

	/** Where a leg stands now; {@code body} is what it hangs on. */
	static Stood stood(Matrix4f body, Leg leg) {
		Matrix4f foot = body;
		for (ModelPart part : leg.parts) {
			foot = in(foot, part);
		}
		return new Stood(foot.transformPosition(sole(foot, leg.corners)), body.transformPosition(new Vector3f(leg.parts[0].x, leg.parts[0].y, leg.parts[0].z)));
	}

	/** The middle of the corners within a pixel and a half of the lowest, in the foot's own space. */
	static Vector3f sole(Matrix4f foot, Vector3f[] corners) {
		float low = low(foot, corners);
		Vector3f sum = new Vector3f();
		int n = 0;
		for (Vector3f p : corners) {
			if (foot.m01() * p.x + foot.m11() * p.y + foot.m21() * p.z + foot.m31() > low - 1.5F) {
				sum.add(p);
				n++;
			}
		}
		return sum.div(n);
	}

	/** The corners of a part's box, in its own space. */
	static Vector3f[] corners(ModelPart part) {
		ModelPart.Cube box = part.getRandomCube(RandomSource.create(0L));
		Vector3f[] out = new Vector3f[8];
		for (int i = 0; i < 8; i++) {
			out[i] = new Vector3f((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ);
		}
		return out;
	}

	private static float low(Matrix4f m, Vector3f[] corners) {
		float low = -Float.MAX_VALUE;
		for (Vector3f p : corners) {
			low = Math.max(low, m.m01() * p.x + m.m11() * p.y + m.m21() * p.z + m.m31());
		}
		return low;
	}

	/**
	 * Puts a leg's foot where its gait has it, {@code amount} of the way from its own pose. {@code sole}: the middle of its
	 * sole in the last part's space; {@code level}: how its foot is turned as it stands. Returns how far short of it the leg is, or less than nothing for one with some to spare (pixels).
	 */
	static float set(Matrix4f body, Leg leg, Vector3f sole, Quaternionf level, Gait gait, int foot, float amount) {
		Vector3f to = new Vector3f(-gait.x[foot] * 16.0F, KintsugiDragonModel.GROUND - gait.y[foot] * 16.0F, gait.z[foot] * 16.0F);
		return leg.parts.length == 1 ? swing(body, leg, sole, to, amount) : bend(body, leg, sole, new Quaternionf().rotationY(-gait.turn[foot]).rotateX(gait.droop[foot]).mul(level), to, amount);
	}

	private static float swing(Matrix4f body, Leg leg, Vector3f sole, Vector3f to, float amount) {
		ModelPart part = leg.parts[0];
		Quaternionf was = turned(part), frame = body.getUnnormalizedRotation(new Quaternionf());
		Vector3f hip = body.transformPosition(new Vector3f(part.x, part.y, part.z)), from = in(body, part).transformPosition(new Vector3f(sole)).sub(hip), way = new Vector3f(to).sub(hip);
		float length = from.length();
		// never over the top: a foot by the hip is under it, and the leg drawn up
		way.y = Math.max(way.y, length * 0.5F);
		Quaternionf by = new Quaternionf().rotationTo(from, way);
		turn(part, was.slerp(new Quaternionf(frame).conjugate().mul(by).mul(frame).mul(was, new Quaternionf()), amount, new Quaternionf()));
		Matrix4f at = in(body, part);
		Vector3f now = at.transformPosition(new Vector3f(sole)), step = new Vector3f(to.x - now.x, to.y - low(at, leg.corners), to.z - now.z);
		float shy = step.y - length * OUT;
		step.y = Mth.clamp(step.y, -length * DRAWN, length * OUT);
		step.x = Mth.clamp(step.x, -length * OUT, length * OUT);
		step.z = Mth.clamp(step.z, -length * OUT, length * OUT);
		new Quaternionf(frame).conjugate().transform(step.mul(amount));
		part.x += step.x;
		part.y += step.y;
		part.z += step.z;
		return shy;
	}

	private static float bend(Matrix4f body, Leg leg, Vector3f sole, Quaternionf level, Vector3f to, float amount) {
		ModelPart thigh = leg.parts[0], hock = leg.parts[1], shin = leg.parts[2], foot = leg.parts[3];
		Quaternionf[] were = new Quaternionf[4];
		for (int i = 0; i < 4; i++) {
			were[i] = turned(leg.parts[i]);
		}
		Quaternionf frame = body.getUnnormalizedRotation(new Quaternionf());
		thigh.setRotation(thigh.getInitialPose().xRot(), 0.0F, 0.0F);
		hock.setRotation(0.0F, 0.0F, 0.0F);
		shin.setRotation(0.0F, 0.0F, 0.0F);
		Vector3f ankle = new Vector3f(to).sub(level.transform(new Vector3f(sole))), hip = body.transformPosition(new Vector3f(thigh.x, thigh.y, thigh.z));
		Vector3f knee = new Vector3f(hock.x + shin.x, hock.y + shin.y, hock.z + shin.z), below = new Vector3f(foot.x, foot.y, foot.z);
		float a = knee.length(), b = below.length();
		// never up by its hip, where it would fold over
		ankle.y = Math.max(ankle.y, hip.y + (a + b) * LOWEST);
		float most = (a + b) * STRAIGHT, want = ankle.distance(hip), far = Mth.clamp(want, Math.abs(a - b) * SHUT + 0.5F, most);
		// bent at the knee till it's as long as it has to be, then turned to point at the spot
		float inner = (float) Math.acos(Mth.clamp((a * a + b * b - far * far) / (2.0F * a * b), -1.0F, 1.0F));
		float rest = (float) (Math.atan2(below.z, below.y) - Math.atan2(-knee.z, -knee.y));
		shin.xRot = wrap(inner - rest);
		Vector3f now = in(in(in(body, thigh), hock), shin).transformPosition(new Vector3f(below)).sub(hip);
		Quaternionf by = new Quaternionf().rotationTo(now, new Vector3f(ankle).sub(hip));
		Quaternionf upper = new Quaternionf(frame).conjugate().mul(by).mul(frame).mul(turned(thigh));
		Quaternionf lower = turned(shin), flat = new Quaternionf(frame).mul(upper).mul(lower).conjugate().mul(level);
		turn(thigh, were[0].slerp(upper, amount));
		turn(hock, were[1].slerp(new Quaternionf(), amount));
		turn(shin, were[2].slerp(lower, amount));
		turn(foot, were[3].slerp(flat, amount));
		return want - most;
	}

	private static float wrap(float angle) {
		return (float) Math.IEEEremainder(angle, Mth.TWO_PI);
	}

	/** Lifts a tail joint by joint, root to tip, clear of ground {@code ground} blocks over its feet: {@code corners}, each joint's own. */
	static void lift(Matrix4f body, ModelPart[] tail, Vector3f[][] corners, float ground, float amount) {
		float floor = KintsugiDragonModel.GROUND - ground * 16.0F - CLEAR;
		Matrix4f at = body;
		for (int i = 0; i < tail.length; i++) {
			Matrix4f mine = in(at, tail[i]);
			float most = most(mine, corners[i], floor);
			if (i + 1 < tail.length) {
				Matrix4f next = in(mine, tail[i + 1]);
				most = Math.max(most, turn(mine, new Vector3f(next.m30(), next.m31(), next.m32()), floor));
			}
			if (most > 0.0F) {
				tail[i].xRot += Math.min((float) Math.atan(most), TURN_MOST) * amount;
				mine = in(at, tail[i]);
			}
			at = mine;
		}
	}

	private static float most(Matrix4f m, Vector3f[] corners, float floor) {
		float most = 0.0F;
		for (Vector3f p : corners) {
			most = Math.max(most, turn(m, m.transformPosition(new Vector3f(p)), floor));
		}
		return most;
	}

	/** How steeply a joint turns to bring a point of it up out of the ground; less for one right under it, which a turn can't lift. */
	private static float turn(Matrix4f joint, Vector3f p, float floor) {
		float under = p.y - floor, behind = (float) Math.hypot(p.x - joint.m30(), p.z - joint.m32());
		if (under <= 0.0F) {
			return 0.0F;
		}
		float turn = under / Math.max(behind, 0.5F);
		return turn * (1.0F - Mth.clamp((turn - 1.2F) / 1.2F, 0.0F, 1.0F));
	}
}
