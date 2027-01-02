package com.jaymospowers.client.fight;

import com.jaymospowers.fight.anim.BodyRig;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Both hands on a long weapon, drawn as arms with elbows. The clips place the hands along the weapon and lay each arm straight
 * through its place: where that's nearer than an arm is long the fist comes out past the weapon and the arm goes through the ribs,
 * and where it's further the hand falls short. Here the weapon stays where it is and the arms are made to fit it:
 * <ul>
 * <li>a hand whose place on the haft is in the belly or the face slides along it toward the other, the least that frees it, and
 * one that's out of reach slides nearer (not on a sword's hilt, which has no room);</li>
 * <li>the elbow bends, out to its side, so that the fist is on the weapon;</li>
 * <li>a shoulder goes along a little where an arm is still too short;</li>
 * <li>only if an arm is in the body even so are weapon and arms brought ahead together, the least that clears them.</li>
 * </ul>
 * While one pose goes over into another it's the weapon that is eased, and the arms are fitted to it the same way: a hand that was on the
 * shaft stays on it all the while, and one that wasn't comes to it ({@link Track#off}).
 * Only the drawn arms: the clip, and the {@link BodyRig} a blow is judged by, aren't asked.
 */
final class TwoHands {
	private static final float UPPER = BodyRig.ELBOW, FORE = BodyRig.FIST - BodyRig.ELBOW;
	/** As far as a hand can be from its shoulder (pixels). */
	private static final float LONG = 9.98F;
	/** Nearer its shoulder than this (pixels), a hand has the shoulder give way: an arm folded double turns too fast. */
	private static final float NEAR = 8.0F;
	/** How far apart hands stay on a haft, how far one slides, how finely that's looked for, and how far off the body its middle is free (pixels). */
	static final float APART = 5.5F;
	private static final float SLIDE = 4.0F, LOOK = 0.25F, FREE = 2.6F;
	/** What a pixel of sliding is worth in pixels of a hand in the body, and what one is that a hand is nearer its own shoulder than so far: an arm folded up altogether has no side for its elbow. */
	private static final float KEEP = 0.15F, CLOSE = 0.5F, FOLDED = 7.0F;
	/** A stiff sleeve's shoulder is this far out from where the arm has it (pixels), and comes in this much less of the way than it's drawn. */
	private static final float ASIDE = 1.2F, IN = 0.5F;
	/** The furthest the weapon is brought ahead (pixels): as far as the shoulders go. */
	static final float AHEAD = ArmClear.SHOULDER;
	/** Where elbows go, off the line from shoulder to hand: out to the side and a little down. */
	private static final float OUT = 1.0F, DOWN = 0.6F;

	/** A stiff sleeve's shoulder guard (the right one, from the arm's own joint), how far a helmet stands off the head, and how far a shoulder is set off for the two (pixels), and which way: aside, and more down, where the hand is. */
	private static final float[] GUARD = {-5.6F, -3.6F, -3.1F, 0.6F, 1.6F, 3.1F};
	private static final float HELMET = 0.9F, SPREAD = 2.4F, ASIDE_BY = 0.45F, DOWN_BY = 0.9F;

	/** How fast a hand slides, a weapon goes ahead and comes back (pixels a tick), an elbow goes round and bends (radians a tick); and how far off its place a hand may be for an elbow to bend no faster (pixels). */
	private static final float SLIDES = 1.0F, GOES = 3.0F, COMES = 1.5F, TURNS = 0.6F, BENDS = 0.26F, GIVE = 1.2F;
	/** Not laid for this long (ticks), a pair of arms starts afresh. */
	private static final float LOST = 3.0F;
	/** How far a hand is held to a side of the weapon's middle (still round it), and how far if that leaves the arms in each other or in anything else, how long until it's looked for again (ticks) and how far a hand or a shoulder has to have gone by then (pixels), and half a shaft's width (pixels). */
	private static final float BESIDE = 0.8F, WIDE = 1.6F, OFTEN = 0.9F, STILL = 0.4F, THICK = 0.6F;
	private static final int WAYS = 8;
	/**
	 * What gives for the arms to clear each other, the weapon and the body: where either shoulder is (the chest's frame, x away from the main side),
	 * how far either elbow goes round its arm, how far either hand goes along the weapon, and how far the main hand is to one side of it and the
	 * other to the other.
	 */
	private static final int SHOULDERS = 0, ELBOWS = 6, ALONG = 8, ASTRIDE = 10, GIVES = 12;
	/** Of each: how far it's tried at once, the most of it, and how fast it goes (pixels or radians, a tick). */
	private static final float[] TRIED = {1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.4F, 0.4F, 1.0F, 1.0F, 0.8F, 0.8F},
		MOST = {2.5F, 2.5F, 2.5F, 2.5F, 2.5F, 2.5F, 1.6F, 1.6F, 3.0F, 3.0F, WIDE, WIDE},
		QUICK = {1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.3F, 0.3F, 1.0F, 1.0F, 1.2F, 1.2F};
	/** What all of one costs and a change of all of it, what a pixel in the body is worth, how little is well enough, how far off the weapon a hand may be, and how often it's gone over (the last half in half steps). */
	private static final float LIKED = 0.32F, STAY = 0.15F, BODY = 2.5F, WELL = 0.12F, WORSE = 0.1F, LOOSE = 0.3F;
	private static final int ROUNDS = 4;
	/** As far as a fist stays from a shaft's end (pixels). */
	private static final float END = 1.0F;

	/** One body's arms from frame to frame: nothing here goes from one place to another at once. */
	static final class Track {
		private float seen = Float.NaN, slid, back, ahead;
		/** Where each elbow was, off its arm's line, and which way that went (the chest's frame). */
		private final float[] bent = new float[2];
		/** How far off each shoulder is set for its guard. */
		private final float[] out = new float[2];
		/** What gives, where that's going, and when it was last looked for. */
		private final float[] gives = new float[GIVES], to = new float[GIVES];
		private float looked = Float.NaN;
		/** What was left over then. */
		private float cost;
		/** Where the hands and shoulders were then. */
		private final Vector3f[] stood = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
		/** How far ahead the weapon was to go when that was last looked for, when that was, and where hands and shoulders were. */
		private float need, neededAt = Float.NaN;
		private final Vector3f[] needed = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
		private final Vector3f[] elbow = {new Vector3f(), new Vector3f()}, line = {new Vector3f(), new Vector3f()};
		/** At the start of a change of pose: how far the other hand was from its place (the weapon's frame). */
		private final Vector3f off = new Vector3f();

		void set(Track from) {
			this.seen = from.seen;
			this.slid = from.slid;
			this.back = from.back;
			this.ahead = from.ahead;
			for (int i = 0; i < 2; i++) {
				this.bent[i] = from.bent[i];
				this.out[i] = from.out[i];
				this.elbow[i].set(from.elbow[i]);
				this.line[i].set(from.line[i]);
			}
			this.off.set(from.off);
			this.looked = from.looked;
			this.cost = from.cost;
			this.need = from.need;
			this.neededAt = from.neededAt;
			for (int i = 0; i < 4; i++) {
				this.stood[i].set(from.stood[i]);
				this.needed[i].set(from.needed[i]);
			}
			System.arraycopy(from.gives, 0, this.gives, 0, GIVES);
			System.arraycopy(from.to, 0, this.to, 0, GIVES);
		}
	}

	/** One arm as its clip has it, where its shoulder is, and its hand's place on the weapon. */
	private static final class Arm {
		ArmClear.Limb limb;
		float mid, bent;
		/** How far its elbow goes round from where it would be (radians). */
		float round;
		/** How far the hand comes short of its place (pixels). */
		float miss;
		final Quaternionf turn = new Quaternionf();
		Vector3f was, went;
		/** Which way it goes from shoulder to hand, and its elbow off that, as it was laid last. */
		final Vector3f goes = new Vector3f(), bow = new Vector3f();
		final TurnedBox upper = new TurnedBox(), fore = new TurnedBox(), bare = new TurnedBox();
		final Vector3f shoulder = new Vector3f(), hand = new Vector3f(), pull = new Vector3f(), elbow = new Vector3f();

		void set(ArmClear.Limb limb, Vector3f grip, Vector3f line, float along, Quaternionf chest, boolean plated) {
			this.limb = limb;
			this.mid = (limb.box[0] + limb.box[3]) * 0.5F;
			this.turn.set(limb.turn);
			limb.turn.transform(this.shoulder.set(this.mid, 0.0F, 0.0F)).add(limb.x, limb.y, limb.z);
			this.hand.set(grip).fma(along, line);
			if (plated) {
				this.shoulder.add(chest.transform(this.elbow.set(limb.side * ASIDE, 0.0F, 0.0F)));
			}
			chest.transform(this.elbow.set(limb.side * OUT, DOWN, 0.0F)).normalize();
		}

		/** How far the shoulder is drawn toward a hand it can't reach, or back from one it nearly touches. */
		void stretch(float near) {
			this.pull.set(this.hand).sub(this.shoulder);
			float far = this.pull.length();
			float by = far > LONG ? Math.min(far - LONG, ArmClear.SHOULDER) : far < near ? Math.max(far - near, -ArmClear.SHOULDER) : 0.0F;
			this.pull.mul(by / Math.max(far, 0.01F));
		}

		/** The same of a stiff sleeve: its shoulder guard goes less far toward the head. */
		void aside(Quaternionf chest, Vector3f out) {
			chest.transform(out.set(this.limb.side, 0.0F, 0.0F));
			this.pull.fma(-IN * Math.min(0.0F, this.pull.dot(out)), out);
		}
	}

	private final Arm main = new Arm(), other = new Arm();
	private final Vector3f line = new Vector3f(), along = new Vector3f(), side = new Vector3f(), ahead = new Vector3f(), point = new Vector3f();
	private final Matrix3f axes = new Matrix3f();
	private final Quaternionf swung = new Quaternionf(), back = new Quaternionf();
	private final Vector3f last = new Vector3f();
	private final Vector3f mainShoulder = new Vector3f(), otherShoulder = new Vector3f(), mainHand = new Vector3f(), otherHand = new Vector3f();
	private final float[] tried = new float[GIVES], best = new float[GIVES];
	/** How much room there is for the hands along the weapon (pixels: none on a hilt), and the furthest back either may go. */
	private float mainBack, otherBack;
	private boolean hafted;
	private Quaternionf chest = new Quaternionf();
	private final TurnedBox held = new TurnedBox(), helmet = new TurnedBox();
	private final float[] box = new float[6];
	private float turns, bends;
	/** The arms can't fold: a hand nearer than an arm is long has its shoulder go back, or slides away. */
	boolean straight;
	/** Which hand leads (1 the right, -1 the left), as {@link ShaftClear#hand}. */
	int hand = 1;
	/** They're in stiff sleeves with shoulder guards, which are to stay off the head. */
	boolean plated;

	/**
	 * Lays {@code one} (the main hand's arm) and {@code two} on the weapon held at {@code grip} along {@code line}; how far ahead
	 * along {@code way} it's to be brought with them (pixels). {@code chest}: how the chest is turned;
	 * {@code brace}: how far the other hand is braced along a blade (0 to 1); {@code drawnOut}: how much further back on it than that both hands are (pixels). {@code left}: how much of a change of pose is still to go, and
	 * {@code from}: at its start, where the other hand was on the weapon or off it (the weapon's frame, pixels from the grip).
	 */
	float lay(Track track, float now, ArmClear clear, ArmClear.Limb one, ArmClear.Limb two, Vector3f grip, Quaternionf blade, Vector3f way, Quaternionf chest, BodyRig.Grip hold, float brace, float drawnOut,
		float left, @Nullable Vector3f from, ShaftClear.@Nullable Reach reach) {
		Vector3f line = blade.transform(this.line.set(0.0F, 0.0F, -1.0F));
		// (as the rig has them, from where the weapon is drawn: braced, a sword's other hand goes from the hilt out along the blade)
		float out = brace * 6.0F, hilt = hold == BodyRig.Grip.HILT ? 1.0F : 0.0F;
		float at = hold.main() - hold.drawn() + out * (1.0F - hilt) - drawnOut, on = hold.off() - hold.drawn() + out * (1.0F + hilt) - drawnOut;
		this.main.set(one, grip, line, at, chest, this.plated);
		this.other.set(two, grip, line, on, chest, this.plated);
		float passed = Math.abs(now - track.seen);
		boolean anew = !(passed <= LOST);
		track.seen = now;
		this.chest = chest;
		this.turns = anew ? Mth.PI : TURNS * passed;
		this.bends = anew ? Mth.PI : BENDS * passed;
		this.main.bent = track.bent[0];
		this.other.bent = track.bent[1];
		this.main.was = track.elbow[0];
		this.other.was = track.elbow[1];
		this.main.went = track.line[0];
		this.other.went = track.line[1];
		if (anew) {
			track.elbow[0].zero();
			track.elbow[1].zero();
		}
		float room = on - at - APART;
		this.hafted = room > 0.0F;
		if (room > 0.0F) {
			float slid = freed(clear, this.main, line, Math.min(SLIDE, room));
			track.slid = slid = anew ? slid : toward(track.slid, slid, SLIDES * passed);
			this.main.hand.fma(slid, line);
			at += slid;
			room -= slid;
			float back = freed(clear, this.other, this.point.set(line).negate(), Math.min(SLIDE, room));
			this.other.hand.fma(-back, line);
			// (from where its shoulder will be)
			Vector3f aside = chest.transform(this.last.set(two.side * ASIDE_BY, DOWN_BY, 0.0F).mul(this.plated && !anew ? track.out[1] : 0.0F));
			this.other.shoulder.add(aside);
			back -= nearer(this.other, line, room - back);
			back -= this.straight ? further(this.other, line, room - back) : 0.0F;
			this.other.shoulder.sub(aside);
			this.other.hand.set(grip).fma(on, line);
			track.back = back = anew ? back : Math.min(room, toward(track.back, back, SLIDES * passed));
			this.other.hand.fma(-back, line);
			on -= back;
		}
		if (from != null) {
			track.off.set(from).add(this.hand * track.gives[ASTRIDE], track.gives[ASTRIDE + 1], on + track.gives[ALONG + 1]);
		}
		if (left > 0.0F) {
			this.other.hand.add(blade.transform(this.point.set(track.off)).mul(left));
		}
		float behind = reach == null ? 0.0F : END - reach.behind();
		this.mainBack = Math.min(0.0F, behind - at);
		this.otherBack = Math.min(0.0F, behind - on);
		for (int i = 0; i < GIVES; i++) {
			if (anew) {
				track.to[i] = 0.0F;
				track.cost = 0.0F;
			}
			track.gives[i] = anew ? 0.0F : toward(track.gives[i], track.to[i], QUICK[i] * passed);
		}
		this.mainShoulder.set(this.main.shoulder);
		this.otherShoulder.set(this.other.shoulder);
		this.mainHand.set(this.main.hand);
		this.otherHand.set(this.other.hand);
		this.main.stretch(this.straight ? LONG : NEAR);
		this.other.stretch(this.straight ? LONG : NEAR);
		if (this.plated) {
			this.main.aside(chest, this.point);
			this.other.aside(chest, this.point);
		}
		boolean looks = false;
		if (anew || !(Math.abs(now - track.neededAt) < OFTEN)) {
			track.need = ahead(clear, way, anew ? 0.0F : track.need);
			looks = true;
			track.neededAt = now;
			stand(track.needed);
		}
		give(track.gives, blade);
		if (looks && in(clear, way, track.need)) {
			// (and no less than before they gave)
			track.need = ahead(clear, way, track.need);
		}
		float to = track.need;
		track.ahead = to = anew ? to : Mth.clamp(to, track.ahead - COMES * passed, track.ahead + GOES * passed);
		if (anew || !(Math.abs(now - track.looked) < OFTEN)) {
			if (anew || stirred(track.stood)) {
				stand(track.stood);
				apart(track, clear, way, to, grip, blade, reach);
				if (anew) {
					System.arraycopy(track.to, 0, track.gives, 0, GIVES);
				}
				give(track.gives, blade);
			}
			track.looked = now;
		}
		reach(this.main, way, to);
		reach(this.other, way, to);
		if (this.plated) {
			clear.head(this.helmet, HELMET);
			spread(this.main, track, 0, way, to, anew ? SPREAD : SLIDES * passed);
			spread(this.other, track, 1, way, to, anew ? SPREAD : SLIDES * passed);
		}
		keep(this.main);
		keep(this.other);
		track.bent[0] = this.main.limb.bend;
		track.bent[1] = this.other.limb.bend;
		return to;
	}

	/** Sets a stiff sleeve's shoulder aside and down, as far as that keeps its guard off the helmet; {@code most}: how far it goes this frame. */
	private void spread(Arm arm, Track track, int i, Vector3f way, float by, float most) {
		float out = 0.0F;
		for (int n = 0; n < 4 && out < SPREAD; n++) {
			float in = guard(arm);
			if (in <= ArmClear.GRAZE) {
				break;
			}
			float on = Math.min(SPREAD - out, in + 0.1F);
			out += on;
			set(arm, on, way, by);
		}
		float to = toward(track.out[i], out, most);
		if (to != out) {
			set(arm, to - out, way, by);
		}
		track.out[i] = to;
	}

	private void set(Arm arm, float out, Vector3f way, float by) {
		arm.shoulder.add(this.chest.transform(this.point.set(arm.limb.side * out * ASIDE_BY, out * DOWN_BY, 0.0F)));
		arm.stretch(this.straight ? LONG : NEAR);
		arm.aside(this.chest, this.point);
		reach(arm, way, by);
	}

	/** How deep an arm's shoulder guard is in the helmet. */
	private float guard(Arm arm) {
		ArmClear.Limb limb = arm.limb;
		for (int i = 0; i < 6; i++) {
			this.box[i] = GUARD[i];
		}
		// (as on the right arm: the other's is its mirror)
		if (limb.side > 0) {
			this.box[0] = -GUARD[3];
			this.box[3] = -GUARD[0];
		}
		return TurnedBox.into(this.helmet, this.held.set(this.box, limb.x, limb.y, limb.z, limb.turn));
	}

	private Vector3f standing(int i) {
		return i == 0 ? this.main.hand : i == 1 ? this.other.hand : i == 2 ? this.main.shoulder : this.other.shoulder;
	}

	/** Whether a hand or a shoulder has gone anywhere from where they {@code stood}. */
	private boolean stirred(Vector3f[] stood) {
		for (int i = 0; i < 4; i++) {
			if (!(standing(i).distanceSquared(stood[i]) < STILL * STILL)) {
				return true;
			}
		}
		return false;
	}

	private void stand(Vector3f[] stood) {
		for (int i = 0; i < 4; i++) {
			stood[i].set(standing(i));
		}
	}

	/** How far ahead brings both arms out of the body, at most {@link #AHEAD}: looked for from {@code was} on, where it was last, to either side. */
	private float ahead(ArmClear clear, Vector3f way, float was) {
		float to = was, less;
		if (in(clear, way, was)) {
			do {
				less = to;
				if (to >= AHEAD) {
					return AHEAD;
				}
				to = Math.min(AHEAD, to + ArmClear.STEP);
			} while (in(clear, way, to));
		} else {
			do {
				if (to <= 0.0F) {
					return 0.0F;
				}
				less = Math.max(0.0F, to - ArmClear.STEP);
				if (in(clear, way, less)) {
					break;
				}
				to = less;
			} while (true);
		}
		for (int i = 0; i < 3; i++) {
			float half = (less + to) * 0.5F;
			if (in(clear, way, half)) {
				less = half;
			} else {
				to = half;
			}
		}
		return to;
	}

	/** The boxes of both arms but for the fists, as they were laid, from {@code at} on in {@code boxes}. */
	void boxes(TurnedBox[] boxes, int at) {
		place(this.main);
		place(this.other);
		boxes[at] = this.main.upper;
		boxes[at + 1] = this.main.bare;
		boxes[at + 2] = this.other.upper;
		boxes[at + 3] = this.other.bare;
	}

	/** Puts shoulders, hands and elbows where they give by {@code gives}. */
	private void give(float[] gives, Quaternionf blade) {
		this.main.shoulder.set(this.mainShoulder).add(this.chest.transform(this.point.set(this.hand * gives[SHOULDERS], gives[SHOULDERS + 1], gives[SHOULDERS + 2])));
		this.other.shoulder.set(this.otherShoulder).add(this.chest.transform(this.point.set(this.hand * gives[SHOULDERS + 3], gives[SHOULDERS + 4], gives[SHOULDERS + 5])));
		this.main.round = gives[ELBOWS];
		this.other.round = gives[ELBOWS + 1];
		blade.transform(this.point.set(this.hand * gives[ASTRIDE], gives[ASTRIDE + 1], 0.0F));
		this.main.hand.set(this.mainHand).fma(gives[ALONG], this.line).add(this.point);
		this.other.hand.set(this.otherHand).fma(gives[ALONG + 1], this.line).sub(this.point);
		this.main.stretch(this.straight ? LONG : NEAR);
		this.other.stretch(this.straight ? LONG : NEAR);
		if (this.plated) {
			this.main.aside(this.chest, this.point);
			this.other.aside(this.chest, this.point);
		}
	}

	/** What it's worth for shoulders, hands and elbows to give by {@code gives}: the arms in each other, in the weapon and in the body, and how much that is; {@code most}: more than that is no good. */
	private float cost(float[] gives, Track track, ArmClear clear, Vector3f way, float by, Quaternionf blade, boolean held, float most) {
		float cost = 0.0F;
		for (int i = 0; i < GIVES; i++) {
			float share = gives[i] / MOST[i];
			cost += share * share * LIKED + Math.abs(gives[i] - track.to[i]) / MOST[i] * STAY;
		}
		if (cost >= most || square(gives, ASTRIDE, 2) > WIDE * WIDE + 0.01F || square(gives, SHOULDERS, 3) > MOST[0] * MOST[0] + 0.01F || square(gives, SHOULDERS + 3, 3) > MOST[0] * MOST[0] + 0.01F) {
			return Float.MAX_VALUE;
		}
		if (this.hafted ? gives[ALONG] < this.mainBack || gives[ALONG + 1] < this.otherBack : gives[ALONG] != 0.0F || gives[ALONG + 1] != 0.0F) {
			return Float.MAX_VALUE;
		}
		give(gives, blade);
		float near = Math.min(APART, this.otherHand.distance(this.mainHand)) - 0.01F;
		if (this.other.hand.distanceSquared(this.main.hand) < near * near) {
			return Float.MAX_VALUE;
		}
		reach(this.main, way, by);
		reach(this.other, way, by);
		place(this.main);
		place(this.other);
		cost += Math.max(0.0F, Math.max(TurnedBox.into(this.main.fore, this.other.fore), Math.max(TurnedBox.into(this.main.upper, this.other.fore),
			TurnedBox.into(this.main.fore, this.other.upper))) - ArmClear.GRAZE) + Math.max(0.0F, this.main.miss - LOOSE) + Math.max(0.0F, this.other.miss - LOOSE);
		if (held && cost < most) {
			cost += Math.max(0.0F, Math.max(TurnedBox.into(this.main.bare, this.held), TurnedBox.into(this.other.bare, this.held)) - ArmClear.GRAZE)
				+ Math.max(0.0F, Math.max(TurnedBox.into(this.main.upper, this.held), TurnedBox.into(this.other.upper, this.held)) - ArmClear.GRAZE);
		}
		return cost >= most ? cost : cost + BODY * Math.max(0.0F, Math.max(clear.depth(this.main.limb), clear.depth(this.other.limb)) - ArmClear.GRAZE);
	}

	private static float square(float[] of, int from, int count) {
		float sum = 0.0F;
		for (int i = from; i < from + count; i++) {
			sum += of[i] * of[i];
		}
		return sum;
	}

	/** Looks for the least that has to give for the arms to be out of each other, the weapon and the body: from nothing, from what gave last, and from each side of the weapon, then a little of each. */
	private void apart(Track track, ArmClear clear, Vector3f way, float by, Vector3f grip, Quaternionf blade, ShaftClear.@Nullable Reach reach) {
		float turns = this.turns, bends = this.bends;
		this.turns = this.bends = Mth.PI;
		boolean held = reach != null;
		if (held) {
			this.box[0] = this.box[1] = -THICK;
			this.box[3] = this.box[4] = THICK;
			this.box[2] = -reach.ahead();
			this.box[5] = reach.behind();
			this.held.set(this.box, grip.x + way.x * by, grip.y + way.y * by, grip.z + way.z * by, blade);
		}
		float[] best = this.best, tried = this.tried;
		java.util.Arrays.fill(best, 0.0F);
		float least = cost(best, track, clear, way, by, blade, held, Float.MAX_VALUE), was = cost(track.to, track, clear, way, by, blade, held, least);
		if (was < least) {
			least = was;
			System.arraycopy(track.to, 0, best, 0, GIVES);
		}
		// (as good as it was: only a little better is looked for, not everything again)
		boolean worse = least > track.cost + WORSE;
		if (least > WELL && worse) {
			System.arraycopy(best, 0, tried, 0, GIVES);
			for (int i = 0; i < 2 * WAYS; i++) {
				float round = i * Mth.TWO_PI / WAYS, off = i < WAYS ? BESIDE : WIDE;
				tried[ASTRIDE] = Mth.cos(round) * off;
				tried[ASTRIDE + 1] = Mth.sin(round) * off;
				float cost = cost(tried, track, clear, way, by, blade, held, least);
				if (cost < least) {
					least = cost;
					best[ASTRIDE] = tried[ASTRIDE];
					best[ASTRIDE + 1] = tried[ASTRIDE + 1];
				}
			}
		}
		for (int round = 0; round < (worse ? ROUNDS : 1) && least > WELL; round++) {
			boolean any = false;
			for (int i = 0; i < 2 * GIVES; i++) {
				int j = i / 2;
				for (int n = 0; n < 2; n++) {
					float from = best[j], to = Mth.clamp(from + ((i & 1) == 0 ? -1.0F : 1.0F) * TRIED[j] * (round < ROUNDS / 2 ? 1.0F : 0.5F), -MOST[j], MOST[j]);
					best[j] = to;
					float cost = to == from ? Float.MAX_VALUE : cost(best, track, clear, way, by, blade, held, least);
					if (cost >= least - 0.005F) {
						best[j] = from;
						break;
					}
					least = cost;
					any = true;
				}
			}
			if (!any && round >= ROUNDS / 2) {
				break;
			}
		}
		this.turns = turns;
		this.bends = bends;
		System.arraycopy(best, 0, track.to, 0, GIVES);
		track.cost = least;
	}

	/** Where an arm's two halves are, and its forearm short of the fist. */
	private void place(Arm arm) {
		ArmClear.Limb limb = arm.limb;
		System.arraycopy(limb.box, 0, this.box, 0, 6);
		this.box[1] = 0.0F;
		this.box[4] = UPPER;
		arm.upper.set(this.box, limb.x, limb.y, limb.z, limb.turn);
		this.box[4] = limb.box[4] - UPPER;
		limb.turn.transform(this.point.set(0.0F, UPPER, 0.0F)).add(limb.x, limb.y, limb.z);
		this.swung.set(limb.turn).rotateX(-limb.bend);
		arm.fore.set(this.box, this.point.x, this.point.y, this.point.z, this.swung);
		this.box[4] = FORE - 2.5F;
		arm.bare.set(this.box, this.point.x, this.point.y, this.point.z, this.swung);
	}

	/** Whether either arm is in the body, brought ahead by {@code by}. */
	private boolean in(ArmClear clear, Vector3f way, float by) {
		reach(this.main, way, by);
		if (clear.depth(this.main.limb) > ArmClear.GRAZE) {
			return true;
		}
		reach(this.other, way, by);
		return clear.depth(this.other.limb) > ArmClear.GRAZE;
	}

	private static float toward(float was, float to, float most) {
		return Mth.clamp(to, was - most, was + most);
	}

	/** Remembers where an arm's elbow has gone. */
	private void keep(Arm arm) {
		this.back.set(this.chest).conjugate();
		this.back.transform(arm.was.set(arm.bow));
		this.back.transform(arm.went.set(arm.goes));
	}

	/** How far along {@code way} (at most {@code most}) an arm's hand is best off: out of the body, not at its own shoulder, and else near its place. */
	private float freed(ArmClear clear, Arm arm, Vector3f way, float most) {
		float best = 0.0F, least = Float.MAX_VALUE;
		for (float by = 0.0F; by <= most && least > by * KEEP; by += LOOK) {
			this.side.set(arm.hand).fma(by, way);
			float cost = Math.max(0.0F, FREE - clear.from(this.side)) + CLOSE * Math.max(0.0F, FOLDED - this.side.distance(arm.shoulder)) + by * KEEP;
			if (cost < least) {
				least = cost;
				best = by;
			}
		}
		return best;
	}

	/** How far along {@code line} a hand out of reach has to go to be in it: back by {@code back} at most, or on. */
	private float nearer(Arm arm, Vector3f line, float back) {
		Vector3f to = this.side.set(arm.hand).sub(arm.shoulder);
		float b = to.dot(line), c = to.lengthSquared() - LONG * LONG;
		if (c <= 0.0F) {
			return 0.0F;
		}
		float in = Mth.sqrt(Math.max(0.0F, b * b - c));
		return Mth.clamp(b > 0.0F ? in - b : -in - b, -back, SLIDE);
	}

	/** How far along {@code line} a hand nearer than a straight arm reaches, its shoulder back, has to go: on, or back by {@code back} at most. */
	private float further(Arm arm, Vector3f line, float back) {
		Vector3f to = this.side.set(arm.hand).sub(arm.shoulder);
		float b = to.dot(line), c = to.lengthSquared() - (LONG - ArmClear.SHOULDER) * (LONG - ArmClear.SHOULDER);
		if (c >= 0.0F) {
			return 0.0F;
		}
		// (there's a place either way: the nearer one, if it's within what a hand slides)
		float root = Mth.sqrt(b * b - c), on = root - b, off = root + b;
		return off < on && off <= back ? -off : Math.min(on, SLIDE);
	}

	/** Lays an arm from its shoulder to its hand, both {@code by} ahead along {@code way}: the shoulder as far as one goes. */
	private void reach(Arm arm, Vector3f way, float by) {
		ArmClear.Limb limb = arm.limb;
		this.ahead.set(arm.pull).fma(by, way);
		float moved = this.ahead.length();
		if (moved > ArmClear.SHOULDER) {
			this.ahead.mul(ArmClear.SHOULDER / moved);
		}
		this.ahead.add(arm.shoulder);
		this.along.set(arm.hand).fma(by, way).sub(this.ahead);
		float far = this.along.length();
		this.along.div(far);
		float bend = this.straight || far >= LONG ? 0.0F : (float) Math.acos(Mth.clamp((far * far - UPPER * UPPER - FORE * FORE) / (2.0F * UPPER * FORE), -0.9F, 1.0F));
		bend = Mth.clamp(bend, arm.bent - this.bends, arm.bent + this.bends);
		// straight at the hand, its elbow round to the side; bent, turned back by as much as the forearm makes up
		limb.turn.rotationTo(arm.turn.transform(this.point.set(0.0F, 1.0F, 0.0F)), this.along).mul(arm.turn);
		this.side.set(arm.elbow).fma(-arm.elbow.dot(this.along), this.along);
		float plain = this.side.length();
		boolean known = arm.was.lengthSquared() >= 0.5F;
		if (plain > 0.03F || known) {
			if (plain > 0.03F) {
				this.side.div(plain);
				if (arm.round != 0.0F) {
					this.side.rotateAxis(arm.round * limb.side, this.along.x, this.along.y, this.along.z);
				}
			}
			if (known) {
				around(arm, plain > 0.03F);
			}
			this.along.cross(this.side, this.point);
			limb.turn.setFromNormalized(this.axes.set(this.point, this.along, this.side));
		}
		arm.goes.set(this.along);
		arm.bow.set(this.side);
		limb.turn.transform(this.point.set(0.0F, UPPER + FORE * Mth.cos(bend), -FORE * Mth.sin(bend)));
		// (an elbow still on its way: the shoulder gives some of what the hand is off)
		float gap = far - this.point.length(), give = Mth.clamp(gap, -GIVE, GIVE);
		arm.miss = Math.abs(gap - give);
		this.ahead.fma(give, this.along);
		limb.turn.premul(this.swung.rotationTo(this.point, this.along)).normalize();
		limb.bend = bend;
		limb.turn.transform(this.point.set(arm.mid, 0.0F, 0.0F));
		limb.x = this.ahead.x - this.point.x;
		limb.y = this.ahead.y - this.point.y;
		limb.z = this.ahead.z - this.point.z;
	}

	/** {@link #side} no further round the arm's line from where the elbow was than it goes in the time, or just there if it has no {@code side} of its own. */
	private void around(Arm arm, boolean side) {
		// (taken along as the arm goes: one that comes past where its elbow points would have it change sides at once)
		this.swung.rotationTo(this.chest.transform(this.last.set(arm.went)), this.along);
		this.swung.transform(this.chest.transform(this.last.set(arm.was)));
		this.last.fma(-this.last.dot(this.along), this.along).normalize();
		float round = side ? this.last.angleSigned(this.side, this.along) : 0.0F;
		if (!side || Math.abs(round) > this.turns) {
			this.side.set(this.last).rotateAxis(Mth.clamp(round, -this.turns, this.turns), this.along.x, this.along.y, this.along.z);
		}
	}
}
