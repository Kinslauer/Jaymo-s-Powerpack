package com.jaymospowers.client.fight;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * A drawn weapon kept out of the body that holds it and out of the floor, both ways from the hand: a shaft's butt goes through the ribs as easily as its
 * blade. It's turned about the grip, and with both hands on it moved a little too, whatever is the least that brings it out; what's clear
 * is never touched. Arms are fitted to it after ({@link TwoHands}). Drawing only: where the blow lands is the server's own sum.
 */
final class ShaftClear {
	/** This deep (pixels) touches and no more. */
	private static final float GRAZE = 0.3F;
	/** The furthest it's turned and how finely that's looked for (degrees), to how many sides; the furthest it's moved (not at all in a blow), and how finely (pixels). */
	private static final int ASIDE = 36, LOOK = 4, WAYS = 12;
	private static final float MOVE = 4.5F, STEP = 1.5F;
	/** What a pixel in something is worth in degrees of turning, a pixel of moving, and either to somewhere else than it was. */
	private static final float DEEP = 40.0F, AWAY = 1.5F, OTHER = 0.4F;
	/** So far it's turned easily (degrees), and in a blow; past that each degree costs so many: a thrust still points where it goes. */
	private static final float EASY = 24.0F, BLOW = 18.0F, HARD = 8.0F;
	/** How long it takes to most of a new turn (ticks). */
	private static final float FOLLOW = 0.45F;
	/** How fast it's turned (degrees a tick) and moved (pixels a tick) at the most: a blow is never thrown aside. */
	private static final float TURNS = 9.0F, MOVES = 2.0F;
	/** It isn't looked for anew until this long after the last time (ticks): looking is most of the work. */
	private static final float OFTEN = 0.9F;
	/** Nor while nothing has gone further than this since (pixels). */
	private static final float STILL = 0.3F;
	/** Half as thick as a shaft is (pixels), and half as wide: its picture runs slantwise, in steps. */
	private static final float THICK = 0.6F, BROAD = 1.1F;
	/** Not seen for this long (ticks), a weapon starts afresh. */
	private static final float LOST = 3.0F;

	private static final int SEEN = 25;

	/** One weapon: how far it's turned and moved, and where that's going. */
	static final class Track {
		private float seen = Float.NaN, looked = Float.NaN, rolledAt = Float.NaN, sought = Float.NaN, roll, rollTo;
		private final Quaternionf turned = new Quaternionf(), to = new Quaternionf();
		private final Vector3f moved = new Vector3f(), by = new Vector3f();
		/** Where the weapon's ends and the body's middles were when it was last looked for. */
		private final float[] stood = new float[SEEN];

		void set(Track from) {
			this.seen = from.seen;
			this.looked = from.looked;
			this.rolledAt = from.rolledAt;
			this.sought = from.sought;
			this.roll = from.roll;
			this.rollTo = from.rollTo;
			this.turned.set(from.turned);
			this.to.set(from.to);
			this.moved.set(from.moved);
			this.by.set(from.by);
			System.arraycopy(from.stood, 0, this.stood, 0, SEEN);
		}
	}

	/** How far a weapon reaches ahead of the grip and behind it, and its guard or head, if that's much wider: half as wide, and from where to where ahead (pixels). */
	record Reach(float ahead, float behind, float wide, float from, float to) {
		Reach(float ahead, float behind) {
			this(ahead, behind, 0.0F, 0.0F, 0.0F);
		}
	}

	/** The furthest a weapon is rolled about its own line and how finely that's looked for (degrees), how fast it's rolled (degrees a tick), and what a degree is worth in pixels of it in something, in a blow too. */
	private static final int ROLL = 90, ROLLS = 15;
	private static final float ROLLED = 30.0F, WORTH = 0.012F, STRUCK = 0.035F, COMING = 1.0F;

	/** Rolls a weapon with a wide guard about its own line, as little as keeps that out of {@code things} ({@code count} of them): its edge leads a little less, and nothing else changes. */
	void roll(Track track, float now, Vector3f grip, Quaternionf blade, Reach reach, TurnedBox[] things, int count, boolean blow) {
		float passed = Math.abs(now - track.rolledAt);
		boolean anew = !(passed <= LOST);
		if (reach.wide() > 0.0F && (anew || !(Math.abs(now - track.sought) < OFTEN))) {
			track.sought = now;
			// (a little thicker than it is: it's seen coming)
			this.box[1] = -THICK - COMING;
			this.box[4] = THICK + COMING;
			this.box[0] = -reach.wide();
			this.box[3] = reach.wide();
			this.box[2] = -reach.to();
			this.box[5] = -reach.from();
			float least = Float.MAX_VALUE, had = track.rollTo;
			for (int i = 0; i <= 2 * ROLL / ROLLS; i++) {
				float roll = ((i & 1) == 0 ? -1 : 1) * ((i + 1) / 2) * ROLLS, cost = Math.abs(roll) * (blow ? STRUCK : WORTH) + (anew ? 0.0F : Math.abs(roll - had) * WORTH);
				if (cost >= least) {
					continue;
				}
				this.held.set(this.box, grip.x, grip.y, grip.z, this.turned.set(blade).rotateZ(roll * Mth.DEG_TO_RAD));
				float in = 0.0F;
				for (int j = 0; j < count; j++) {
					in += Math.max(0.0F, TurnedBox.into(things[j], this.held) - GRAZE);
				}
				if (cost + in < least) {
					least = cost + in;
					track.rollTo = roll;
				}
				if (i == 0 && in <= 0.0F) {
					break;
				}
			}
		}
		if (reach.wide() <= 0.0F) {
			track.rollTo = 0.0F;
		}
		float by = (track.rollTo - track.roll) * (anew ? 1.0F : 1.0F - (float) Math.exp(-passed / FOLLOW));
		track.roll += anew ? by : Mth.clamp(by, -ROLLED * passed, ROLLED * passed);
		track.rolledAt = now;
		if (track.roll != 0.0F) {
			blade.rotateZ(track.roll * Mth.DEG_TO_RAD);
		}
	}

	/** The arms both on it: on which side the main one is (-1 the right, 1 the left), their shoulders, and where along it their hands go, ahead of the grip (pixels). */
	record Arms(int side, Quaternionf chest, Vector3f main, float mainAt, Vector3f other, float otherAt) {
	}

	/** An arm's reach with what its shoulder gives easily (pixels). */
	private static final float REACH = 11.0F, NEAR = 4.0F;

	private final TurnedBox held = new TurnedBox();
	private final float[] box = new float[6], is = new float[SEEN];
	private @Nullable Arms arms;
	private float easy, most;
	private final Vector3f at = new Vector3f(), end = new Vector3f();
	private final Quaternionf turn = new Quaternionf(), turned = new Quaternionf();

	/**
	 * Brings the weapon at {@code grip} along {@code blade} out of {@code body} and up off {@code floor} (which way is down, and how far that way it
	 * lies; null for none). {@code arms}: if both are on it: it may be moved as well then, but not out of their reach. {@code blow}: it's striking.
	 */
	void clear(Track track, float now, Vector3f grip, Quaternionf blade, Reach reach, TurnedBox[] body, @Nullable Vector4f floor, @Nullable Arms arms, boolean blow) {
		float passed = Math.abs(now - track.seen);
		boolean anew = !(passed <= LOST);
		if (anew || passed > 0.0F) {
			this.arms = arms;
			this.easy = blow ? BLOW : EASY;
			this.most = blow ? 0.0F : MOVE;
			if ((anew || !(Math.abs(now - track.looked) < OFTEN)) && (stirred(track.stood, grip, blade, reach, body, floor) || anew)) {
				look(track, anew, grip, blade, reach, body, floor);
				track.looked = now;
			}
			float share = anew ? 1.0F : 1.0F - (float) Math.exp(-passed / FOLLOW);
			float round = apart(track.turned, track.to) * share, far = track.moved.distance(track.by) * share;
			float slow = anew ? 1.0F : Math.min(1.0F, Math.min(TURNS * passed / Math.max(round, 0.01F), MOVES * passed / Math.max(far, 0.01F)));
			track.turned.slerp(track.to, share * slow);
			track.moved.lerp(track.by, share * slow);
			track.seen = now;
		}
		grip.add(track.moved);
		blade.premul(track.turned).normalize();
	}

	/** Whether the weapon or the body has gone anywhere since it was last looked for; where they are is kept if so. */
	private boolean stirred(float[] stood, Vector3f grip, Quaternionf blade, Reach reach, TurnedBox[] body, @Nullable Vector4f floor) {
		float[] is = this.is;
		for (int i = 0; i < 2; i++) {
			blade.transform(this.end.set(0.0F, 0.0F, i == 0 ? -reach.ahead() : reach.behind())).add(grip);
			is[3 * i] = this.end.x;
			is[3 * i + 1] = this.end.y;
			is[3 * i + 2] = this.end.z;
		}
		for (int i = 0; i < body.length && 3 * i + 8 < SEEN - 1; i++) {
			is[3 * i + 6] = body[i].x;
			is[3 * i + 7] = body[i].y;
			is[3 * i + 8] = body[i].z;
		}
		is[SEEN - 1] = floor == null ? 1000.0F : floor.w;
		for (int i = 0; i < SEEN; i++) {
			if (!(Math.abs(is[i] - stood[i]) < STILL)) {
				System.arraycopy(is, 0, stood, 0, SEEN);
				return true;
			}
		}
		return false;
	}

	private void look(Track track, boolean anew, Vector3f grip, Quaternionf blade, Reach reach, TurnedBox[] body, @Nullable Vector4f floor) {
		Quaternionf had = anew ? null : new Quaternionf(track.to);
		Vector3f hadBy = new Vector3f(track.by);
		track.to.identity();
		track.by.zero();
		float least = deep(grip, blade, reach, body, floor, Float.MAX_VALUE) * DEEP;
		if (least <= 0.0F) {
			return;
		}
		Vector3f[] ways = this.arms == null ? new Vector3f[0] : new Vector3f[] {this.arms.chest().transform(new Vector3f(this.arms.side(), 0, 0)),
			this.arms.chest().transform(new Vector3f(0, -1, 0)), this.arms.chest().transform(new Vector3f(0, 0, -1))};
		Vector3f[] about = new Vector3f[WAYS];
		for (int way = 0; way < WAYS; way++) {
			float round = way * Mth.TWO_PI / WAYS;
			about[way] = blade.transform(new Vector3f(Mth.cos(round), Mth.sin(round), 0.0F));
		}
		int best = -1, round = 0;
		Vector3f by = new Vector3f(), move = new Vector3f();
		if (had != null && hadBy.length() <= this.most + 0.01F) {
			// (where it was first: that's mostly still the place, or near it, and nothing dearer need be tried)
			float deg = 2.0F * (float) Math.acos(Math.min(1.0F, Math.abs(had.w))) * Mth.RAD_TO_DEG, cost = turning(deg) + hadBy.length() * AWAY;
			if (cost < least) {
				cost += deep(this.at.set(grip).add(hadBy), had.mul(blade, this.turned), reach, body, floor, (least - cost) / DEEP) * DEEP;
			}
			if (cost < least) {
				least = cost;
				track.to.set(had);
				track.by.set(hadBy);
			}
		}
		for (int m = 0; m <= ways.length * Math.round(this.most / STEP); m++) {
			float far = m == 0 ? 0.0F : ((m - 1) / ways.length + 1) * STEP;
			move.zero();
			if (m > 0) {
				move.fma(far, ways[(m - 1) % ways.length]);
			}
			this.at.set(grip).add(move);
			for (int deg = 0; deg <= ASIDE && turning(deg) + far * AWAY < least; deg += LOOK) {
				for (int way = 0; way < (deg == 0 ? 1 : WAYS); way++) {
					this.turn.rotationAxis(deg * Mth.DEG_TO_RAD, about[way]);
					float cost = turning(deg) + far * AWAY + (had == null ? 0.0F : apart(had, this.turn) * OTHER + hadBy.distance(move) * OTHER * AWAY);
					if (cost < least) {
						cost += deep(this.at, this.turn.mul(blade, this.turned), reach, body, floor, (least - cost) / DEEP) * DEEP;
					}
					if (cost < least) {
						least = cost;
						best = way;
						round = deg;
						by.set(move);
					}
				}
			}
		}
		if (best < 0) {
			return;
		}
		// (no further than it has to)
		this.at.set(grip).add(by);
		float to = round;
		if (round > 0 && deep(this.at, this.turned.rotationAxis(to * Mth.DEG_TO_RAD, about[best]).mul(blade), reach, body, floor, Float.MAX_VALUE) <= 0.0F) {
			float from = round - LOOK;
			for (int i = 0; i < 4; i++) {
				float half = (from + to) * 0.5F;
				if (deep(this.at, this.turned.rotationAxis(half * Mth.DEG_TO_RAD, about[best]).mul(blade), reach, body, floor, Float.MAX_VALUE) > 0.0F) {
					from = half;
				} else {
					to = half;
				}
			}
		}
		track.to.rotationAxis(to * Mth.DEG_TO_RAD, about[best]);
		track.by.set(by);
	}

	/** How deep it is in everything together (pixels), past what only touches; once that's over {@code most}, it's enough to know. */
	private float deep(Vector3f grip, Quaternionf blade, Reach reach, TurnedBox[] body, @Nullable Vector4f floor, float most) {
		float sum = 0.0F;
		if (floor != null) {
			for (int i = 0; i < 2; i++) {
				blade.transform(this.end.set(0.0F, 0.0F, i == 0 ? -reach.ahead() : reach.behind())).add(grip);
				sum += Math.max(0.0F, this.end.x * floor.x + this.end.y * floor.y + this.end.z * floor.z - floor.w + THICK - GRAZE);
			}
		}
		if (this.arms != null) {
			float room = Math.max(0.0F, this.arms.otherAt() - this.arms.mainAt() - TwoHands.APART);
			sum += far(grip, blade, this.arms.main(), this.arms.mainAt(), this.arms.mainAt() + room) + far(grip, blade, this.arms.other(), this.arms.otherAt() - room, this.arms.otherAt());
		}
		if (sum >= most) {
			return sum;
		}
		this.box[0] = -BROAD;
		this.box[1] = -THICK;
		this.box[3] = BROAD;
		this.box[4] = THICK;
		this.box[2] = -reach.ahead();
		this.box[5] = reach.behind();
		this.held.set(this.box, grip.x, grip.y, grip.z, blade);
		for (int i = 0; i < body.length && sum < most; i++) {
			sum += Math.max(0.0F, TurnedBox.into(body[i], this.held) - GRAZE);
		}
		return sum;
	}

	private float turning(float degrees) {
		return degrees + Math.max(0.0F, degrees - this.easy) * HARD;
	}

	/** How much too far a shoulder is from a hand's place on the weapon, which may slide from {@code from} to {@code to} along it (pixels). */
	private float far(Vector3f grip, Quaternionf blade, Vector3f shoulder, float from, float to) {
		blade.transform(this.end.set(0.0F, 0.0F, -1.0F));
		float along = (shoulder.x - grip.x) * this.end.x + (shoulder.y - grip.y) * this.end.y + (shoulder.z - grip.z) * this.end.z;
		this.end.mul(Mth.clamp(along, from, to)).add(grip);
		float off = this.end.distance(shoulder);
		return Math.max(0.0F, off - REACH) + Math.max(0.0F, NEAR - off) * 0.5F;
	}

	/** How far one turn is from the other (degrees). */
	private static float apart(Quaternionf one, Quaternionf two) {
		float dot = Math.abs(one.x * two.x + one.y * two.y + one.z * two.z + one.w * two.w);
		return dot >= 1.0F ? 0.0F : 2.0F * (float) Math.acos(dot) * Mth.RAD_TO_DEG;
	}
}
