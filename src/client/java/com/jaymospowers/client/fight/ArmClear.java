package com.jaymospowers.client.fight;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * No arm goes through its own chest or head. The poses turn the arms and the trunk each by themselves, and where the two
 * meet an arm could pass through the ribs. An empty hand's arm that is inside them is swung about its shoulder, outward or
 * ahead, whichever is nearer, just until it's out ({@link #swing}). Arms with a weapon in their hands are brought ahead with it,
 * shoulders and all, so the grip stays in the fists and the blade keeps its line ({@link #ahead}). An arm that is clear is never
 * touched. Only the sums are here; whose arms, {@link PoseGuard} says.
 */
final class ArmClear {
	/** This deep (pixels) is a sleeve against a shirt. */
	static final float GRAZE = 0.35F;
	/** The furthest an arm is swung, and how finely that's looked for (radians). */
	private static final float MOST = 70.0F * Mth.DEG_TO_RAD, LOOK = 5.0F * Mth.DEG_TO_RAD;
	/** The furthest a bare fist is brought ahead, how much of that the shoulders go along with, which is as far as a weapon goes, and how finely it's looked for (pixels). */
	static final float AHEAD = 4.5F, SHOULDER = 2.8F;
	static final float STEP = 0.5F;
	/** Where along the arm it counts (pixels from the shoulder it turns about): nearer, it's the joint, as far as a square limb's corner reaches round it. */
	private static final float[] FROM = {2.83F, 3.0F};
	/** The elbow (pixels down the arm), and the fist. */
	private static final float ELBOW = com.jaymospowers.fight.anim.BodyRig.ELBOW, FIST = com.jaymospowers.fight.anim.BodyRig.FIST;
	/** The game's chest and head, for a model whose own can't be read: least x, y, z, most x, y, z. */
	static final float[] CHEST = {-4, 0, -2, 4, 12, 2}, HEAD = {-4, -8, -4, 4, 0, 4};
	private static final float[] RIGHT = {-3, -2, -2, 1, 10, 2}, LEFT = {-1, -2, -2, 3, 10, 2}, SLIM_RIGHT = {-2, -2, -2, 1, 10, 2},
		SLIM_LEFT = {-1, -2, -2, 2, 10, 2};

	/** An arm: its box, its side (-1 the right, 1 the left), its shoulder, its turn and how far its forearm is folded ahead (radians). */
	static final class Limb {
		float[] box;
		int side;
		float x, y, z, bend;
		final Quaternionf turn = new Quaternionf();

		Limb set(float[] box, int side, float x, float y, float z, Quaternionf turn, float bend) {
			this.box = box;
			this.side = side;
			this.x = x;
			this.y = y;
			this.z = z;
			this.turn.set(turn);
			this.bend = bend;
			return this;
		}
	}

	private final TurnedBox[] in = {new TurnedBox(), new TurnedBox()};
	private final TurnedBox piece = new TurnedBox();
	private final Quaternionf swung = new Quaternionf(), fore = new Quaternionf();
	private final Vector3f at = new Vector3f(), hand = new Vector3f(), out = new Vector3f(), ahead = new Vector3f(), way = new Vector3f();
	private final float[] box = new float[6];

	/** The game's own arm on {@code side}. */
	static float[] arm(int side, boolean slim) {
		return side < 0 ? slim ? SLIM_RIGHT : RIGHT : slim ? SLIM_LEFT : LEFT;
	}

	/** The chest (0) or the head (1) there is to keep out of. */
	void part(int which, float[] box, float x, float y, float z, Quaternionf turn) {
		this.in[which].set(box, x, y, z, turn);
	}

	/** The head, {@code by} bigger every way: what's worn on it. */
	TurnedBox head(TurnedBox into, float by) {
		return into.set(this.in[1], by);
	}

	/** How far a point is outside both (pixels), or, less than nothing, how deep it's in. */
	float from(Vector3f point) {
		return Math.min(this.in[0].from(point.x, point.y, point.z), this.in[1].from(point.x, point.y, point.z));
	}

	/** How deep an arm is in the chest or the head (pixels). */
	float depth(Limb limb) {
		return depth(limb, limb.x, limb.y, limb.z, limb.turn);
	}

	// ---- swung out ------------------------------------------------------------------------------------------------------

	/** Turns {@code limb} out, if it has to be and can be; whether it did. */
	boolean swing(Limb limb) {
		if (depth(limb) <= GRAZE) {
			return false;
		}
		Vector3f along = limb.turn.transform(this.hand.set(0, 1, 0));
		Vector3f out = toward(along, limb.side, 0, 0, this.out), ahead = toward(along, 0, 0.5F, -1, this.ahead);
		float byOut = least(limb, out), byAhead = least(limb, ahead);
		// nearer one way, mostly that way, so the arm never flips from one way out to the other
		float o = byAhead * byAhead * byAhead, a = byOut * byOut * byOut;
		Vector3f way = this.way.set(out).mul(o).fma(a, ahead).normalize();
		float by = least(limb, way);
		if (by >= MOST) {
			way = byOut <= byAhead ? out : ahead;
			by = Math.min(byOut, byAhead);
		}
		if (by >= MOST) {
			return false;
		}
		limb.turn.premul(this.swung.rotationAxis(by, way)).normalize();
		return true;
	}

	/** The furthest two arms are turned off each other, each half of it, and how finely that's looked for (radians). */
	private static final float CROSS = 40.0F * Mth.DEG_TO_RAD, CLOSER = 1.0F * Mth.DEG_TO_RAD;
	private final TurnedBox one = new TurnedBox(), other = new TurnedBox();
	private final Quaternionf first = new Quaternionf(), second = new Quaternionf();
	private final Vector3f firstOut = new Vector3f(), secondOut = new Vector3f(), down = new Vector3f();

	/** Two arms that go through each other are turned out, both as far, till they only touch. */
	void cross(Limb one, Limb other) {
		Vector3f firstOut = toward(one.turn.transform(this.down.set(0, 1, 0)), one.side, 0, 0, this.firstOut),
			secondOut = toward(other.turn.transform(this.down.set(0, 1, 0)), other.side, 0, 0, this.secondOut);
		float by = 0.0F;
		while (by < CROSS && TurnedBox.into(this.one.set(one.box, one.x, one.y, one.z, this.first.rotationAxis(by, firstOut).mul(one.turn)),
			this.other.set(other.box, other.x, other.y, other.z, this.second.rotationAxis(by, secondOut).mul(other.turn))) > GRAZE) {
			by += CLOSER;
		}
		if (by > 0.0F) {
			one.turn.set(this.first.rotationAxis(by, firstOut).mul(one.turn));
			other.turn.set(this.second.rotationAxis(by, secondOut).mul(other.turn));
		}
	}

	/** What to turn about to bring an arm that points {@code along} toward a direction. */
	private static Vector3f toward(Vector3f along, float x, float y, float z, Vector3f into) {
		Vector3f about = into.set(along).cross(x, y, z);
		return about.lengthSquared() < 1.0E-4F ? about.set(1, 0, 0) : about.normalize();
	}

	/** The least turn about {@code way} that brings the arm out, or {@link #MOST}. */
	private float least(Limb limb, Vector3f way) {
		float to = LOOK;
		while (to < MOST && depth(limb, way, to) > GRAZE) {
			to += LOOK;
		}
		if (to >= MOST) {
			return MOST;
		}
		float from = to - LOOK;
		for (int i = 0; i < 6; i++) {
			float half = (from + to) * 0.5F;
			if (depth(limb, way, half) > GRAZE) {
				from = half;
			} else {
				to = half;
			}
		}
		return to;
	}

	private float depth(Limb limb, Vector3f way, float by) {
		return depth(limb, limb.x, limb.y, limb.z, this.swung.rotationAxis(by, way).mul(limb.turn));
	}

	// ---- brought ahead --------------------------------------------------------------------------------------------------

	/**
	 * Brings the arms in {@code limbs} (either may be null) ahead along {@code way}, both by as much as the one further in needs; how far
	 * (pixels), {@code most} at the most. Past {@link #SHOULDER} only the hands go on.
	 */
	float ahead(Limb one, Limb other, Vector3f way, float most) {
		if (deeper(one, other, way, 0.0F) <= GRAZE) {
			return 0.0F;
		}
		float to = STEP;
		while (to < most && deeper(one, other, way, to) > GRAZE) {
			to += STEP;
		}
		to = Math.min(to, most);
		if (deeper(one, other, way, to) <= GRAZE) {
			float from = to - STEP;
			for (int i = 0; i < 4; i++) {
				float half = (from + to) * 0.5F;
				if (deeper(one, other, way, half) > GRAZE) {
					from = half;
				} else {
					to = half;
				}
			}
		}
		for (int i = 0; i < 2; i++) {
			Limb limb = i == 0 ? one : other;
			if (limb != null) {
				limb.turn.set(aimed(limb, way, to));
				float by = Math.min(to, SHOULDER);
				limb.x += way.x * by;
				limb.y += way.y * by;
				limb.z += way.z * by;
			}
		}
		return to;
	}

	private float deeper(Limb one, Limb other, Vector3f way, float by) {
		return Math.max(one == null ? 0.0F : moved(one, way, by), other == null ? 0.0F : moved(other, way, by));
	}

	private float moved(Limb limb, Vector3f way, float by) {
		float shoulder = Math.min(by, SHOULDER);
		return depth(limb, limb.x + way.x * shoulder, limb.y + way.y * shoulder, limb.z + way.z * shoulder, aimed(limb, way, by));
	}

	/** {@code limb}'s turn once its hand has gone {@code by} ahead, and its shoulder as far as it goes. */
	private Quaternionf aimed(Limb limb, Vector3f way, float by) {
		float on = by - SHOULDER;
		if (on <= 0.0F) {
			return this.swung.set(limb.turn);
		}
		limb.turn.transform(this.hand.set((limb.box[0] + limb.box[3]) * 0.5F, FIST, 0.0F));
		this.swung.rotationTo(this.hand.x, this.hand.y, this.hand.z, this.hand.x + way.x * on, this.hand.y + way.y * on, this.hand.z + way.z * on);
		return this.swung.mul(limb.turn);
	}

	// ---- how deep -------------------------------------------------------------------------------------------------------

	private float depth(Limb limb, float x, float y, float z, Quaternionf turn) {
		return Math.max(depth(limb, x, y, z, turn, 0), depth(limb, x, y, z, turn, 1));
	}

	private float depth(Limb limb, float x, float y, float z, Quaternionf turn, int which) {
		System.arraycopy(limb.box, 0, this.box, 0, 6);
		this.box[1] = FROM[which];
		if (limb.bend == 0.0F) {
			return TurnedBox.into(this.piece.set(this.box, x, y, z, turn), this.in[which]);
		}
		this.box[4] = ELBOW;
		float upper = TurnedBox.into(this.piece.set(this.box, x, y, z, turn), this.in[which]);
		// (the forearm, folded ahead about the middle of the arm at its elbow)
		this.box[1] = 0.0F;
		this.box[4] = limb.box[4] - ELBOW;
		turn.transform(this.at.set(0.0F, ELBOW, 0.0F)).add(x, y, z);
		this.fore.set(turn).rotateX(-limb.bend);
		return Math.max(upper, TurnedBox.into(this.piece.set(this.box, this.at.x, this.at.y, this.at.z, this.fore), this.in[which]));
	}
}
