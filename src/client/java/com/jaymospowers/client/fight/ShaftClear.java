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
	/** Half as thick as a shaft is (pixels). */
	private static final float THICK = 0.6F;
	/** Not seen for this long (ticks), a weapon starts afresh. */
	private static final float LOST = 3.0F;

	/** One weapon: how far it's turned and moved, and where that's going. */
	static final class Track {
		private float seen = Float.NaN, looked = Float.NaN;
		private final Quaternionf turned = new Quaternionf(), to = new Quaternionf();
		private final Vector3f moved = new Vector3f(), by = new Vector3f();

		void set(Track from) {
			this.seen = from.seen;
			this.looked = from.looked;
			this.turned.set(from.turned);
			this.to.set(from.to);
			this.moved.set(from.moved);
			this.by.set(from.by);
		}
	}

	/** How far a weapon reaches ahead of the grip and behind it (pixels). */
	record Reach(float ahead, float behind) {
	}

	/** The arms both on it: on which side the main one is (-1 the right, 1 the left), their shoulders, and where along it their hands go, ahead of the grip (pixels). */
	record Arms(int side, Quaternionf chest, Vector3f main, float mainAt, Vector3f other, float otherAt) {
	}

	/** An arm's reach with what its shoulder gives easily (pixels). */
	private static final float REACH = 11.0F, NEAR = 4.0F;

	private final TurnedBox held = new TurnedBox();
	private final float[] box = new float[6];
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
			if (anew || !(Math.abs(now - track.looked) < OFTEN)) {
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
		this.box[0] = this.box[1] = -THICK;
		this.box[3] = this.box[4] = THICK;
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
