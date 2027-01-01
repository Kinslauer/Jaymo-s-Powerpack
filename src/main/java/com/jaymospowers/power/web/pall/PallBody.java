package com.jaymospowers.power.web.pall;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How a giant a hundred blocks tall is put together and stands: its bones, and where each is for what it's doing. Worked out the same
 * way on both sides, so what you see of its knees is where a blow lands. Nothing here knows the game, so {@code tools/gen_pallbearer.py}
 * can run it by itself to draw it.
 * <p>
 * In its own space: x to its left, y up, z the way it faces, its feet's ground at 0, in the model's own units ({@link #UNIT} blocks each).
 * Its feet are put where they're told and its legs bent to reach them, so a planted foot never slides.
 */
public final class PallBody {
	/** How tall it is (blocks), and how big a unit of its model is. */
	public static final float HEIGHT = 100.0F, TALL = 145.0F, UNIT = HEIGHT / TALL;
	/** Its bones. The left of each pair comes first. */
	public static final int PELVIS = 0, CHEST = 1, HEAD = 2, CLOAK = 3, THIGH = 4, SHIN = 6, FOOT = 8, ARM = 10, FOREARM = 12, HAND = 14, BONES = 16;
	/** Lengths: the ankle's height, the shin, the thigh, half the hips; the arm and forearm, the shoulders' half width and height, the hand. */
	public static final float ANKLE = 8.0F, SHIN_LONG = 34.0F, THIGH_LONG = 34.0F, HIPS = 11.0F, ARM_LONG = 32.0F, SHOULDERS = 25.0F, SHOULDERS_UP = 34.0F;
	/** How high its hips are, standing. */
	public static final float STANDS = ANKLE + SHIN_LONG + THIGH_LONG - 2.5F;
	/** Kneeling: where its hips come down to, where its feet lie behind it, and how far it's bowed over (radians). */
	static final float KNEELS = 20.0F, KNEELS_BACK = -20.0F, SOLES_BACK = -24.0F, BOWS = 1.82F;

	/** One moment of it. */
	public static final class Stance {
		/** Each foot: its middle on the ground, and how far its toes are tipped down (radians). */
		public final Vector3f[] feet = {new Vector3f(HIPS, 0.0F, 0.0F), new Vector3f(-HIPS, 0.0F, 0.0F)};
		public final float[] tips = new float[2];
		/** Each hand: where it's put, and how much it goes there (0 hangs, 1 there). */
		public final Vector3f[] hands = {new Vector3f(), new Vector3f()};
		public final float[] reach = new float[2];
		/** How each arm swings as it hangs (radians, forward), how it leans forward and to its left, how it's turned at the waist, how low it sits. */
		public final float[] swing = new float[2];
		public float lean, tilt, twist, sinks, nod;
		/** On its knees (0 to 1), and come apart (0 to 1). */
		public float kneel, apart;
	}

	/** Each bone's place and turn. */
	public final Vector3f[] at = new Vector3f[BONES];
	public final Quaternionf[] turn = new Quaternionf[BONES];
	/** How much of its cloak's length shows: bowed over, it lies gathered on its back. */
	public float cloak = 1.0F;

	public PallBody() {
		for (int i = 0; i < BONES; i++) {
			this.at[i] = new Vector3f();
			this.turn[i] = new Quaternionf();
		}
	}

	private static float mix(float t, float a, float b) {
		return a + (b - a) * t;
	}

	public void pose(Stance s) {
		float k = s.kneel * s.kneel * (3.0F - 2.0F * s.kneel);
		// its hips sit low enough for both its feet to be reached, halfway between them
		float low = Math.min(s.feet[0].y, s.feet[1].y), middleZ = (s.feet[0].z + s.feet[1].z) * 0.5F, middleX = (s.feet[0].x + s.feet[1].x) * 0.5F;
		float hip = mix(k, STANDS + Math.min(low, 0.0F) - s.sinks, KNEELS);
		this.at[PELVIS].set(mix(k, middleX * 0.35F, 0.0F), hip, mix(k, middleZ * 0.35F, KNEELS_BACK));
		this.turn[PELVIS].identity().rotateY(s.twist * 0.3F).rotateX(mix(k, s.lean * 0.3F, 0.5F)).rotateZ(s.tilt * 0.5F);
		for (int side = 0; side < 2; side++) {
			float way = side == 0 ? 1.0F : -1.0F;
			Vector3f foot = new Vector3f(s.feet[side]).lerp(new Vector3f(way * (HIPS + 1.0F), 0.0F, SOLES_BACK), k);
			float tip = mix(k, s.tips[side], 2.85F);
			this.turn[FOOT + side].identity().rotateX(tip);
			this.at[FOOT + side].set(foot.x, foot.y + Math.max(5.0F * k, ANKLE * (float) Math.cos(Math.min(tip, 1.5F))) + (float) Math.sin(Math.max(0.0F, tip)) * 12.0F, foot.z);
			Vector3f socket = this.from(PELVIS, way * HIPS, 0.0F, 0.0F);
			this.at[THIGH + side].set(socket);
			bend(socket, this.at[FOOT + side], THIGH_LONG, SHIN_LONG, new Vector3f(way * 0.12F, mix(k, 0.0F, -0.15F), 1.0F), this.at[SHIN + side], this.turn[THIGH + side], this.turn[SHIN + side]);
		}
		this.at[CHEST].set(this.from(PELVIS, 0.0F, 8.0F, 0.0F));
		this.turn[CHEST].identity().rotateY(s.twist).rotateX(mix(k, s.lean, BOWS)).rotateZ(s.tilt);
		this.at[HEAD].set(this.from(CHEST, 0.0F, 42.0F, 3.0F));
		this.turn[HEAD].identity().rotateY(s.twist * 0.6F).rotateX(mix(k, s.lean * 0.5F + 0.25F + s.nod, 1.35F));
		this.cloak = mix(k, 1.0F, 0.52F);
		this.at[CLOAK].set(this.from(CHEST, 0.0F, 38.0F, -14.0F));
		this.turn[CLOAK].identity().rotateY(s.twist * 0.8F).rotateX(mix(k, 0.06F - s.sinks * 0.01F, 1.86F)).rotateZ(s.tilt * 0.5F);
		for (int side = 0; side < 2; side++) {
			float way = side == 0 ? 1.0F : -1.0F;
			Vector3f shoulder = this.from(CHEST, way * SHOULDERS, SHOULDERS_UP, 0.0F);
			this.at[ARM + side].set(shoulder);
			// (hanging, a little bent, and swung as it walks)
			Vector3f hangs = new Vector3f(shoulder.x + way * 6.0F, shoulder.y - 60.0F * (float) Math.cos(s.swing[side]), shoulder.z + 60.0F * (float) Math.sin(s.swing[side]) + 4.0F);
			Vector3f to = hangs.lerp(s.hands[side], s.reach[side]);
			to.lerp(new Vector3f(way * 36.0F, 7.0F, 44.0F), k);
			bend(shoulder, to, ARM_LONG, ARM_LONG, new Vector3f(way * mix(k, 0.3F, 1.2F), mix(k, 0.0F, 0.8F), -1.0F), this.at[FOREARM + side], this.turn[ARM + side], this.turn[FOREARM + side]);
			this.at[HAND + side].set(0.0F, -ARM_LONG, 0.0F).rotate(this.turn[FOREARM + side]).add(this.at[FOREARM + side]);
			this.turn[HAND + side].set(this.turn[FOREARM + side]).rotateX(-0.12F).slerp(new Quaternionf().rotateX(-1.4F), k);
		}
		if (s.apart > 0.0F) {
			this.apart(s.apart);
		}
	}

	/** It comes apart: its pieces slip off one another from the top down, tumble and go into the ground. */
	private void apart(float t) {
		for (int i = 0; i < BONES; i++) {
			float high = this.at[i].y / TALL, begins = (1.0F - high) * 0.3F + 0.03F * (i % 3);
			float gone = Math.max(0.0F, (t - begins) / (1.0F - begins));
			float falls = gone * gone;
			this.at[i].add((float) Math.sin(i * 2.4F) * 26.0F * gone, -falls * (TALL + 50.0F) * (0.55F + 0.6F * high), (float) Math.cos(i * 2.4F) * 26.0F * gone);
			this.turn[i].rotateLocalX((float) Math.sin(i * 1.7F + 1.0F) * 1.6F * gone).rotateLocalZ((float) Math.cos(i * 1.1F) * 1.6F * gone);
		}
	}

	/** Where something on {@code bone} is. */
	public Vector3f from(int bone, float x, float y, float z) {
		return new Vector3f(x, y, z).rotate(this.turn[bone]).add(this.at[bone]);
	}

	/** Two bones from {@code from} to {@code to}, the joint between them pushed {@code pole}'s way: where it is, and how both are turned (each hangs down its own -y). */
	private static void bend(Vector3f from, Vector3f to, float first, float second, Vector3f pole, Vector3f joint, Quaternionf upper, Quaternionf lower) {
		Vector3f way = new Vector3f(to).sub(from);
		float far = Math.clamp(way.length(), Math.abs(first - second) + 0.5F, first + second - 0.05F);
		way.normalize();
		Vector3f out = new Vector3f(pole).sub(new Vector3f(way).mul(pole.dot(way))).normalize();
		float along = (first * first - second * second + far * far) / (2.0F * far);
		float off = (float) Math.sqrt(Math.max(0.0F, first * first - along * along));
		joint.set(way).mul(along).add(new Vector3f(out).mul(off)).add(from);
		face(new Vector3f(from).sub(joint).normalize(), pole, upper);
		face(new Vector3f(joint).sub(new Vector3f(way).mul(far).add(from)).normalize(), pole, lower);
	}

	/** Turned so its own up is {@code up} and its front as near {@code front} as that leaves it (behind it for an elbow, whose pole is behind). */
	private static void face(Vector3f up, Vector3f front, Quaternionf into) {
		Vector3f z = new Vector3f(front.z < 0.0F ? -front.x : front.x, front.z < 0.0F ? -front.y : front.y, Math.abs(front.z));
		z.sub(new Vector3f(up).mul(z.dot(up))).normalize();
		Vector3f x = new Vector3f(up).cross(z).normalize();
		into.setFromNormalized(new Matrix3f(x, up, z));
	}

	/** What {@code tools/gen_pallbearer.py} asks for: each named stance's bones, one to a line. */
	public static void main(String[] args) {
		PallBody body = new PallBody();
		for (String name : new String[] {"stand", "stride", "lift", "stamp", "swat", "kneel", "sink", "apart"}) {
			Stance s = new Stance();
			switch (name) {
				case "stride" -> {
					s.feet[0].set(HIPS, 0.0F, 15.0F);
					s.feet[1].set(-HIPS, 6.0F, -14.0F);
					s.tips[1] = 0.45F;
					s.swing[0] = -0.25F;
					s.swing[1] = 0.3F;
					s.lean = 0.12F;
					s.twist = -0.1F;
					s.sinks = 2.0F;
				}
				case "lift" -> {
					s.feet[1].set(-HIPS, 34.0F, 20.0F);
					s.tips[1] = -0.2F;
					s.lean = -0.08F;
					s.tilt = -0.08F;
					s.swing[0] = 0.5F;
					s.swing[1] = -0.5F;
				}
				case "stamp" -> {
					s.feet[1].set(-HIPS, 0.0F, 24.0F);
					s.sinks = 9.0F;
					s.lean = 0.3F;
					s.nod = 0.15F;
				}
				case "swat" -> {
					s.hands[1].set(-34.0F, 128.0F, 44.0F);
					s.reach[1] = 1.0F;
					s.twist = 0.35F;
					s.lean = -0.05F;
				}
				case "kneel" -> s.kneel = 1.0F;
				case "sink" -> s.kneel = 0.45F;
				case "apart" -> s.apart = 0.55F;
				default -> {
				}
			}
			body.pose(s);
			for (int i = 0; i < BONES; i++) {
				Vector3f p = body.at[i];
				Quaternionf q = body.turn[i];
				System.out.println(name + " " + i + " " + p.x + " " + p.y + " " + p.z + " " + q.x + " " + q.y + " " + q.z + " " + q.w + " " + (i == CLOAK ? body.cloak : 1.0F));
			}
		}
	}
}
