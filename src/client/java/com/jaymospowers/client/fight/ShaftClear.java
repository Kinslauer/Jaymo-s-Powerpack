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
	private static final int ASIDE = 36, LOOK = 6, WAYS = 12;
	private static final float MOVE = 4.5F, STEP = 1.5F;
	/** One that reaches further behind the grip than this goes right through whoever thrusts it from the middle: it's moved so far, in a blow too, and it goes past the hip then. */
	private static final float BUTT = 8.0F, PAST = 6.0F;
	/** What a pixel in something is worth in degrees of turning, a pixel of moving, and either to somewhere else than it was. */
	private static final float DEEP = 40.0F, AWAY = 1.5F, OTHER = 0.4F;
	/** So far it's turned easily (degrees), and in a blow; past that each degree costs so many: a thrust still points where it goes. */
	private static final float EASY = 24.0F, BLOW = 24.0F, HARD = 8.0F;
	/** How long it takes to most of a new turn (ticks). */
	private static final float FOLLOW = 0.3F;
	/** How fast it's turned (degrees a tick) and moved (pixels a tick) at the most: a blow is never thrown aside. */
	private static final float TURNS = 18.0F, MOVES = 3.5F;
	/** So far on (ticks) it's looked for where it will be as it's moving, less so much of a frame's length: a quick sweep was over before it had been turned out of the way. And no further on than this (pixels, degrees). */
	private static final float SOONER = 1.1F, LESS = 0.9F, ON = 6.0F, ROUND_ON = 60.0F;
	/** It isn't looked for anew until this long after the last time (ticks): looking is most of the work. */
	private static final float OFTEN = 0.9F;
	/** Nor while nothing has gone further than this since (pixels). */
	private static final float STILL = 0.3F;
	/** Half as thick as a shaft is (pixels), and half as wide: its picture runs slantwise, in steps. */
	private static final float THICK = 0.6F, BROAD = 1.1F;
	/** Not seen for this long (ticks), a weapon starts afresh. */
	private static final float LOST = 3.0F;

	/** All round it's looked for so long after the last time (ticks), and so long if what's near the last place doesn't clear it. */
	private static final float WHOLE = 6.0F, SOON = 1.8F;
	/** To how many sides of the last place it's looked for otherwise. */
	private static final int SIDES = 6;
	/** How fast the lean of a weapon that stands upright on the floor goes round (radians a tick), and how far one leans that may go round at once (the sine of it). */
	private static final float UPRIGHT = 0.5F, LEANS = 0.5F;
	/** As far as a shaft's own edge is from its middle line (pixels). */
	private static final float ROUNDED = (float) Math.sqrt(THICK * THICK + BROAD * BROAD);

	private static final int SEEN = 25, MOST_PARTS = 6;

	/** One weapon: how far it's turned and moved, and where that's going. */
	static final class Track {
		/** How far both hands are back on it from where the pose has them (pixels), and since when. */
		private float out, outAt = Float.NaN;
		private float seen = Float.NaN, looked = Float.NaN, wholeAt = Float.NaN, rolledAt = Float.NaN, sought = Float.NaN, roll, rollTo;
		private final Quaternionf turned = new Quaternionf(), to = new Quaternionf();
		private final Vector3f moved = new Vector3f(), by = new Vector3f();
		/** It's still in something, and was only looked for near its last place: all round is still to come, whether anything goes on moving or not. */
		private boolean owed;
		/** Which way along the floor its lower end leaned last. */
		private final Vector3f lean = new Vector3f();
		/** Where the pose had it last. */
		private final Vector3f grip = new Vector3f();
		private final Quaternionf blade = new Quaternionf();
		/** Where the weapon's ends and the body's middles were when it was last looked for. */
		private final float[] stood = new float[SEEN];

		void set(Track from) {
			this.seen = from.seen;
			this.out = from.out;
			this.outAt = from.outAt;
			this.looked = from.looked;
			this.wholeAt = from.wholeAt;
			this.rolledAt = from.rolledAt;
			this.sought = from.sought;
			this.roll = from.roll;
			this.rollTo = from.rollTo;
			this.owed = from.owed;
			this.turned.set(from.turned);
			this.to.set(from.to);
			this.moved.set(from.moved);
			this.grip.set(from.grip);
			this.blade.set(from.blade);
			this.by.set(from.by);
			this.lean.set(from.lean);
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
				float roll = ((i & 1) == 0 ? -this.hand : this.hand) * ((i + 1) / 2) * ROLLS, cost = Math.abs(roll) * (blow ? STRUCK : WORTH) + (anew ? 0.0F : Math.abs(roll - had) * WORTH);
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
	static final class Arms {
		private int side;
		private final Quaternionf chest = new Quaternionf();
		final Vector3f main = new Vector3f(), other = new Vector3f();
		private float mainAt, otherAt;

		Arms set(int side, Quaternionf chest, float mainAt, float otherAt) {
			this.side = side;
			this.chest.set(chest);
			this.mainAt = mainAt;
			this.otherAt = otherAt;
			return this;
		}
	}

	/**
	 * So much of a butt is left behind the hands that hold a shaft near its end, and so far they go back on it for that at the most: swung about from
	 * before the chest, the rest would go through the ribs. How fast they go there and come back (pixels a tick); and hands this near each other are on a hilt.
	 */
	private static final float LEFT = 2.5F, DRAWN = 7.0F, OUT = 2.5F, BACK = 1.0F, HILTED = 4.0F;

	/** How much further back than the pose has them both hands hold a weapon, whose other hand is {@code other} ahead of its grip: in a blow, and while its butt would be in {@code chest}. */
	float out(Track track, float now, Vector3f grip, Quaternionf blade, Reach reach, TurnedBox chest, float other, boolean blow) {
		float most = reach.behind() - LEFT;
		if (other < HILTED || reach.behind() <= BUTT || most > DRAWN) {
			return 0.0F;
		}
		boolean drawn = blow;
		if (!drawn) {
			this.box[0] = -BROAD;
			this.box[1] = -THICK;
			this.box[2] = 0.0F;
			this.box[3] = BROAD;
			this.box[4] = THICK;
			this.box[5] = reach.behind();
			drawn = TurnedBox.into(chest, this.held.set(this.box, grip.x, grip.y, grip.z, blade)) > GRAZE;
		}
		float passed = Math.abs(now - track.outAt), to = drawn ? most : 0.0F;
		track.out = passed <= LOST ? Mth.clamp(to, track.out - BACK * passed, track.out + OUT * passed) : to;
		track.outAt = now;
		return track.out;
	}

	/** An arm's reach with what its shoulder gives easily (pixels). */
	private static final float REACH = 11.0F, NEAR = 5.5F;

	private final TurnedBox held = new TurnedBox();
	private final float[] box = new float[6], is = new float[SEEN];
	private @Nullable Arms arms;
	/** Which hand the weapon is in (1 the right, -1 the left): the ways it can go are tried in the mirrored order for the left, so that it ends up as a right-hander's does. */
	int hand = 1;
	private float easy, most;
	// (used over and over: one search after the other)
	private final Vector3f at = new Vector3f(), end = new Vector3f(), line = new Vector3f(), way = new Vector3f(), move = new Vector3f(), step = new Vector3f();
	private final Vector3f hadBy = new Vector3f(), bestBy = new Vector3f();
	private final Quaternionf turn = new Quaternionf(), turned = new Quaternionf(), had = new Quaternionf(), best = new Quaternionf(), middle = new Quaternionf();
	private final Vector3f soon = new Vector3f();
	private final Quaternionf then = new Quaternionf();
	private final Vector3f[] about = vectors(), across = vectors();
	private final float[] toward = new float[WAYS], seen = new float[3 * MOST_PARTS];
	/** What the best way to have it costs, and how deep it's in something then (pixels). */
	private float least, bestIn;

	private static Vector3f[] vectors() {
		Vector3f[] all = new Vector3f[WAYS];
		for (int i = 0; i < WAYS; i++) {
			all[i] = new Vector3f();
		}
		return all;
	}

	/** The sides it's turned to (the weapon's frame), and the half angles it's turned by. */
	private static final Vector3f[] ROUND = vectors();
	private static final float[] COS = new float[ASIDE / LOOK + 1], SIN = new float[ASIDE / LOOK + 1];
	static {
		for (int i = 0; i < WAYS; i++) {
			ROUND[i].set(Math.cos(i * Math.TAU / WAYS), Math.sin(i * Math.TAU / WAYS), 0.0);
		}
		for (int i = 0; i < COS.length; i++) {
			COS[i] = (float) Math.cos(Math.toRadians(i * LOOK) * 0.5);
			SIN[i] = (float) Math.sin(Math.toRadians(i * LOOK) * 0.5);
		}
	}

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
			this.most = reach.behind() > BUTT ? PAST : blow ? 0.0F : MOVE;
			if ((anew || !(Math.abs(now - track.looked) < OFTEN)) && (stirred(track.stood, grip, blade, reach, body, floor) || anew || track.owed)) {
				soon(track, grip, blade, anew ? 0.0F : Math.max(0.0F, SOONER - LESS * passed) / passed);
				look(track, now, anew, this.soon, this.then, reach, body, floor);
				track.looked = now;
			}
			float share = anew ? 1.0F : 1.0F - (float) Math.exp(-passed / FOLLOW);
			float round = apart(track.turned, track.to) * share, far = track.moved.distance(track.by) * share;
			float slow = anew ? 1.0F : Math.min(1.0F, Math.min(TURNS * passed / Math.max(round, 0.01F), MOVES * passed / Math.max(far, 0.01F)));
			track.turned.slerp(track.to, share * slow);
			track.moved.lerp(track.by, share * slow);
			track.seen = now;
			track.grip.set(grip);
			track.blade.set(blade);
		}
		grip.add(track.moved);
		blade.premul(track.turned).normalize();
		if (floor != null) {
			lift(track, anew ? LOST : passed, grip, blade, reach, floor);
		}
	}

	/** Stops an end that would still go through {@code floor} on it: however fast it comes down, the ground is there. It's tipped up by just that much, the way it leans. */
	private void lift(Track track, float passed, Vector3f grip, Quaternionf blade, Reach reach, Vector4f floor) {
		blade.transform(this.line.set(0.0F, 0.0F, -1.0F));
		float over = floor.w - THICK + GRAZE - grip.x * floor.x - grip.y * floor.y - grip.z * floor.z, down = this.line.x * floor.x + this.line.y * floor.y + this.line.z * floor.z,
			side = down < 0.0F ? -1.0F : 1.0F, far = down > 0.0F ? reach.ahead() : reach.behind(), most = Math.min(1.0F, Math.max(0.0F, over) / Math.max(far, 0.01F));
		// (the way the lower end leans)
		Vector3f lean = this.end.set(floor.x, floor.y, floor.z).mul(-down).add(this.line).mul(side), last = track.lean;
		float leans = lean.length();
		if (leans > 1.0E-3F) {
			lean.div(leans);
		}
		last.fma(-(last.x * floor.x + last.y * floor.y + last.z * floor.z), this.step.set(floor.x, floor.y, floor.z));
		if (last.lengthSquared() > 0.01F) {
			last.normalize();
			// (one that stands nearly upright leans another way from one moment to the next: it goes round there)
			float round = leans > 1.0E-3F ? last.angleSigned(lean, this.step) : 0.0F, slow = leans > 1.0E-3F ? passed * UPRIGHT / Math.max(0.01F, 1.0F - leans / LEANS) : 0.0F;
			lean.set(last).rotateAxis(Mth.clamp(round, -slow, slow), this.step.x, this.step.y, this.step.z);
		} else if (leans <= 1.0E-3F) {
			return;
		}
		last.set(lean);
		if (down * side <= most) {
			return;
		}
		lean.mul((float) Math.sqrt(1.0F - most * most)).fma(most, this.step).mul(side);
		blade.premul(this.turn.rotationTo(this.line, lean)).normalize();
	}

	/** Where the weapon will be if it goes straight on by {@code share} of its last step. */
	private void soon(Track track, Vector3f grip, Quaternionf blade, float share) {
		this.soon.set(grip);
		this.then.set(blade);
		if (share <= 0.0F) {
			return;
		}
		this.step.set(grip).sub(track.grip);
		this.soon.fma(Math.min(share, ON / Math.max(0.01F, this.step.length())), this.step);
		float round = apart(track.blade, blade);
		if (round > 0.5F) {
			Quaternionf turn = this.turn.set(track.blade).conjugate().premul(blade);
			float side = turn.w < 0.0F ? -1.0F : 1.0F, half = (float) Math.acos(Math.min(1.0F, Math.abs(turn.w))), by = half * Math.min(share, ROUND_ON / round),
				s = side * Mth.sin(by) / (float) Math.sin(half);
			this.then.premul(this.turned.set(turn.x * s, turn.y * s, turn.z * s, Mth.cos(by))).normalize();
		}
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

	private void look(Track track, float now, boolean anew, Vector3f grip, Quaternionf blade, Reach reach, TurnedBox[] body, @Nullable Vector4f floor) {
		track.owed = false;
		blade.transform(this.line.set(0.0F, 0.0F, -1.0F));
		from(grip, body);
		float in = deep(grip, blade, this.line, reach, body, floor, Float.MAX_VALUE);
		if (in <= 0.0F) {
			track.to.identity();
			track.by.zero();
			return;
		}
		this.least = in * DEEP;
		this.best.identity();
		this.bestBy.zero();
		this.had.set(track.to);
		this.hadBy.set(track.by);
		if (!anew) {
			near(grip, blade, reach, body, floor);
			// (all round only now and then, and sooner when what's near the last place is no good)
			if (now >= track.wholeAt && now - track.wholeAt < (this.bestIn > GRAZE ? SOON : WHOLE)) {
				track.to.set(this.best);
				track.by.set(this.bestBy);
				track.owed = this.bestIn > GRAZE;
				return;
			}
		}
		track.wholeAt = now;
		whole(anew, grip, blade, reach, body, floor);
		track.to.set(this.best);
		track.by.set(this.bestBy);
	}

	/** One way to have it: turned by {@code turn} and moved by {@code by} ({@code cost} so far); kept if it's the best yet. */
	private boolean attempt(float cost, Quaternionf turn, Vector3f by, Vector3f grip, Quaternionf blade, Reach reach, TurnedBox[] body, @Nullable Vector4f floor) {
		if (cost >= this.least) {
			return false;
		}
		this.at.set(grip).add(by);
		turn.mul(blade, this.turned).transform(this.way.set(0.0F, 0.0F, -1.0F));
		from(this.at, body);
		float in = deep(this.at, this.turned, this.way, reach, body, floor, (this.least - cost) / DEEP);
		if (cost + in * DEEP >= this.least) {
			return false;
		}
		this.least = cost + in * DEEP;
		this.bestIn = in;
		this.best.set(turn);
		this.bestBy.set(by);
		return true;
	}

	/** Where it was, and a little to every side of that: that's mostly still the place, or near it. */
	private void near(Vector3f grip, Quaternionf blade, Reach reach, TurnedBox[] body, @Nullable Vector4f floor) {
		float far = this.hadBy.length();
		if (far > this.most) {
			this.hadBy.mul(this.most / far);
			far = this.most;
		}
		this.bestIn = this.least / DEEP;
		attempt(turning(degrees(this.had)) + far * AWAY, this.had, this.hadBy, grip, blade, reach, body, floor);
		this.step.set(this.hadBy);
		for (int round = 0; round < 2; round++) {
			this.middle.set(this.best);
			float fine = round == 0 ? LOOK : LOOK * 0.35F;
			for (int i = 0; i < SIDES; i++) {
				float side = (i + round * 0.5F) * Mth.TWO_PI / SIDES;
				blade.transform(this.end.set(Mth.cos(side), this.hand * Mth.sin(side), 0.0F));
				this.turn.rotationAxis(fine * Mth.DEG_TO_RAD, this.end).mul(this.middle);
				attempt(turning(degrees(this.turn)) + this.step.length() * AWAY + fine * OTHER, this.turn, this.step, grip, blade, reach, body, floor);
			}
			for (int i = 0; i < 2 && far > 0.0F; i++) {
				this.turn.set(this.best);
				this.step.set(this.hadBy).mul(Math.min(this.most, Math.max(0.0F, far + (i == 0 ? -0.5F : 0.5F) * STEP / (round + 1))) / far);
				attempt(turning(degrees(this.turn)) + this.step.length() * AWAY, this.turn, this.step, grip, blade, reach, body, floor);
			}
			this.step.set(this.bestBy);
		}
	}

	/** All round, to all sides, the least first. */
	private void whole(boolean anew, Vector3f grip, Quaternionf blade, Reach reach, TurnedBox[] body, @Nullable Vector4f floor) {
		int ways = this.arms == null ? 0 : 3;
		for (int way = 0; way < WAYS; way++) {
			blade.transform(this.about[way].set(ROUND[way].x, this.hand * ROUND[way].y, 0.0F)).cross(this.line, this.across[way]);
			this.toward[way] = this.had.x * this.about[way].x + this.had.y * this.about[way].y + this.had.z * this.about[way].z;
		}
		int found = -1, round = 0;
		for (int m = 0; m <= ways * Math.round(this.most / STEP); m++) {
			float far = m == 0 ? 0.0F : ((m - 1) / ways + 1) * STEP;
			if (far * AWAY >= this.least) {
				break;
			}
			this.move.zero();
			if (m > 0) {
				int way = (m - 1) % ways;
				this.arms.chest.transform(way == 0 ? this.move.set(this.arms.side * far, 0.0F, 0.0F) : way == 1 ? this.move.set(0.0F, -far, 0.0F) : this.move.set(0.0F, 0.0F, -far));
			}
			this.at.set(grip).add(this.move);
			from(this.at, body);
			float moved = this.hadBy.distance(this.move) * OTHER * AWAY;
			for (int i = 0; i * LOOK <= ASIDE && turning(i * LOOK) + far * AWAY < this.least; i++) {
				for (int way = 0; way < (i == 0 ? 1 : WAYS); way++) {
					float cost = turning(i * LOOK) + far * AWAY;
					if (!anew) {
						cost += moved + angle(Math.abs(this.had.w * COS[i] + this.toward[way] * SIN[i])) * OTHER;
					}
					if (cost >= this.least) {
						continue;
					}
					// (turned by twice the half angle the quaternion has)
					float cos = 2.0F * COS[i] * COS[i] - 1.0F, sin = 2.0F * SIN[i] * COS[i];
					this.way.set(this.line).mul(cos).fma(sin, this.across[way]);
					Vector3f about = this.about[way];
					this.turn.set(about.x * SIN[i], about.y * SIN[i], about.z * SIN[i], COS[i]).mul(blade, this.turned);
					float in = deep(this.at, this.turned, this.way, reach, body, floor, (this.least - cost) / DEEP);
					if (cost + in * DEEP < this.least) {
						this.least = cost + in * DEEP;
						this.bestIn = in;
						found = way;
						round = i * LOOK;
						this.best.set(this.turn);
						this.bestBy.set(this.move);
					}
				}
			}
		}
		if (found < 0 || round == 0 || this.bestIn > 0.0F) {
			return;
		}
		// (no further than it has to)
		this.at.set(grip).add(this.bestBy);
		from(this.at, body);
		float from = round - LOOK, to = round;
		for (int i = 0; i < 4; i++) {
			float half = (from + to) * 0.5F;
			this.turned.rotationAxis(half * Mth.DEG_TO_RAD, this.about[found]).mul(blade).transform(this.way.set(0.0F, 0.0F, -1.0F));
			if (deep(this.at, this.turned, this.way, reach, body, floor, Float.MAX_VALUE) > 0.0F) {
				from = half;
			} else {
				to = half;
			}
		}
		this.best.rotationAxis(to * Mth.DEG_TO_RAD, this.about[found]);
	}

	/** Where {@code at} is, seen from each of {@code body}: its weapon is asked there first whether it comes near at all. */
	private void from(Vector3f at, TurnedBox[] body) {
		for (int i = 0; i < body.length; i++) {
			body[i].seen(at, this.seen, 3 * i);
		}
	}

	/** How deep it is in everything together (pixels), past what only touches; once that's over {@code most}, it's enough to know. */
	private float deep(Vector3f grip, Quaternionf blade, Vector3f line, Reach reach, TurnedBox[] body, @Nullable Vector4f floor, float most) {
		float sum = 0.0F;
		if (floor != null) {
			float on = grip.x * floor.x + grip.y * floor.y + grip.z * floor.z - floor.w + THICK - GRAZE, down = line.x * floor.x + line.y * floor.y + line.z * floor.z;
			sum += Math.max(0.0F, on + down * reach.ahead()) + Math.max(0.0F, on - down * reach.behind());
		}
		if (this.arms != null) {
			float room = Math.max(0.0F, this.arms.otherAt - this.arms.mainAt - TwoHands.APART);
			sum += far(grip, line, this.arms.main, this.arms.mainAt, this.arms.mainAt + room) + far(grip, line, this.arms.other, this.arms.otherAt - room, this.arms.otherAt);
		}
		boolean set = false;
		for (int i = 0; i < body.length && sum < most; i++) {
			if (!body[i].near(line, this.seen, 3 * i, -reach.behind(), reach.ahead(), ROUNDED)) {
				continue;
			}
			if (!set) {
				this.box[0] = -BROAD;
				this.box[1] = -THICK;
				this.box[3] = BROAD;
				this.box[4] = THICK;
				this.box[2] = -reach.ahead();
				this.box[5] = reach.behind();
				this.held.set(this.box, grip.x, grip.y, grip.z, blade);
				set = true;
			}
			sum += Math.max(0.0F, TurnedBox.into(body[i], this.held) - GRAZE);
		}
		return sum;
	}

	private float turning(float degrees) {
		return degrees + Math.max(0.0F, degrees - this.easy) * HARD;
	}

	/** How much too far a shoulder is from a hand's place on the weapon, which may slide from {@code from} to {@code to} along it (pixels). */
	private static float far(Vector3f grip, Vector3f line, Vector3f shoulder, float from, float to) {
		float x = shoulder.x - grip.x, y = shoulder.y - grip.y, z = shoulder.z - grip.z, along = Mth.clamp(x * line.x + y * line.y + z * line.z, from, to);
		x -= along * line.x;
		y -= along * line.y;
		z -= along * line.z;
		float off = (float) Math.sqrt(x * x + y * y + z * z);
		return Math.max(0.0F, off - REACH) + Math.max(0.0F, NEAR - off) * 0.5F;
	}

	/** How far one turn is from the other (degrees). */
	private static float apart(Quaternionf one, Quaternionf two) {
		return angle(Math.abs(one.x * two.x + one.y * two.y + one.z * two.z + one.w * two.w));
	}

	/** How far something is turned (degrees). */
	private static float degrees(Quaternionf turn) {
		return angle(Math.abs(turn.w));
	}

	/** Twice the angle whose cosine this is (degrees), to a hundredth of one: a quick sum for what's asked some hundred times. */
	private static float angle(float cos) {
		return cos >= 1.0F ? 0.0F : 2.0F * Mth.RAD_TO_DEG * (float) Math.sqrt(1.0F - cos) * (1.5707288F + cos * (-0.2121144F + cos * (0.0742610F - cos * 0.0187293F)));
	}
}
