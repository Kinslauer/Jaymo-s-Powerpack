package com.jaymoskingdoms.client.dragons;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * Where a walking body's feet are. A foot on the ground stays on the spot it was put down on, whatever the body over it
 * does; it's picked up in its turn, carried over and put down ahead on whatever ground is there (a step, a slope, a ledge).
 * It walks for a turn on the spot as well, and steps back under the body after a stop. Drawing only: kept by the client,
 * for each body it draws. Lengths are blocks, times ticks.
 */
final class Gait {
	/** The highest ground near {@code y} under a foot {@code wide} out from a spot, or NaN where there's none it could reach. */
	@FunctionalInterface
	interface Ground {
		double top(double x, double y, double z, float wide);
	}

	/** One leg as the body stands: where its foot is set (over the model's own ground), how tall the leg is, how far it reaches either way of a spot {@code ahead} of there, how far out its foot goes, and how far its sole does, {@code mid} back of the spot. */
	record Home(float x, float z, float tall, float reach, float ahead, float wide, float sole, float mid) {
	}

	/**
	 * How its animation walks: when in a stride (0 to 1) each foot is half way through its swing, where the middle of its step
	 * is ({@code z}, model blocks), how far it steps either way of there, and the share of the stride it's down for;
	 * {@code feet}: where each is ({@code z}) at even times through the animation, which is {@code rounds} strides long;
	 * {@code trots}: its four legs go in pairs.
	 */
	record Way(float[][] feet, int rounds, float[] swing, float[] middle, float reach, float down, boolean trots) {
	}

	/** Slower than this (blocks a tick, at its feet) it's standing. */
	static final float STILL = 0.012F;
	/** The share of a stride a foot is down for at a walk, and the least at a gallop. */
	static final float DOWN = 0.62F, DOWN_LEAST = 0.22F;
	/** A stride's longest and shortest time for a leg one block tall; they go with the root of its height. */
	static final float SLOWEST = 26.0F, QUICKEST = 8.0F;
	/** A stride quicker than this (ticks) is too quick to follow by eye. */
	static final float CALM = 12.0F;
	/** How long a standing foot takes to step back under, for a leg one block tall. */
	static final float SETTLE = 6.0F;
	/** The most of a {@link #soft} step taken in a tick, for a leg one block tall. */
	static final float SOFTLY = 0.075F;
	/** Further off its place than this, of the leg's height, it takes longer. */
	static final float FAR_OFF = 0.35F;
	/** How far past its reach, of that reach, a leg goes along with its animation's steps. */
	static final float SPARE = 0.45F;
	/** Four legs that trot and whose feet are down for less of a stride than this gallop: too fast for the order its animation steps in. */
	static final float GALLOP = 0.42F;
	/**
	 * Legs shorter than {@link #SHORT} (blocks) whose feet are down for less of a stride than this carry them over the more evenly:
	 * picked up and set down slowly, a foot is left far behind a body that runs on, and whips through under it after.
	 */
	static final float EVEN = 0.5F, SHORT = 0.6F;
	/** Going faster than this (leg heights a tick; two legs, then four) its legs would be thrown about by its animation's long steps; slower than {@link #EASY} of that it takes them up again. */
	static final float FAST = 0.18F, FAST_FOUR = 0.22F, EASY = 0.87F;
	/** The furthest round a foot is put down ahead of a body that's swinging round (radians); it gets there by the time the body has turned that far. */
	static final float AHEAD = 1.2F;
	/** The same for a body that turns where it stands: it may stop any moment, and would stand with its legs crossed. */
	static final float TURNS = 0.6F;
	/** Swung round faster than this (radians a tick) it goes round in a leap: no foot could be set down and lifted in time. */
	static final float WHIRL = 0.3F;
	/** How high a foot is carried, and how far off its place a standing foot may rest, of the leg's height. */
	static final float LIFT = 0.2F, LOOSE = 0.14F;
	/** Ticks its feet take to be its own steps' again after the air, a swim or a fall. */
	static final float EASE = 6.0F;
	/** Ticks a foot takes to lie as it's set once it's held where it came down, and to be let go again; how near the ground it's down, and how far its animation lifts it to have it back (of the leg's height). */
	static final float HOLD = 3.0F, TOUCH = 0.04F, OFF = 0.08F;
	/** After this many ticks unseen it starts afresh. */
	static final float LOST = 10.0F;

	final int legs;
	/** How high it carries its feet, of the leg's height. */
	float lift = LIFT;
	/** It picks its feet up and puts them down softly: a leg that stands all but straight folds fast for the first of its lift. */
	boolean soft;
	/** Each foot now, in the model's own space (blocks, before its scale); how far it's turned from the body, and its toes' droop (radians). */
	final float[] x, y, z, turn, droop;
	/** How far each heel has been stood up to keep it off the ground, as last drawn (radians). */
	final float[] heel;
	/** How much of the feet are these steps' (0 to 1), how much its legs are left to its walking animation between them, and how far the body settles to reach low ground (model blocks). */
	float weight, going, sink;
	/** Where it is in its stride (0 to 1): its walking animation is drawn from there. */
	float phase;
	/** How much it gallops (0 to 1), and how evenly a foot is carried over ({@link #EVEN}). */
	private float gallop, even;
	private int lap;
	/** How far the body would have to come down for every foot on the ground to reach it, as last drawn (model blocks). */
	float need;
	/** It has just come down: its feet come down to the ground under them, wherever its animation has them. */
	boolean lands;
	/** The ticks since it was last drawn, or less than nothing if it's new; and how each joint that's been moved for the ground is turned for it. */
	float since;
	/** How far its animation swings the whole body round over its feet, as last drawn (radians), and where that leaves the spot it turns about (model blocks): its feet step round after it. */
	float round, aside, along;
	/** How high it was over the ground as it was last drawn flying, and whether it's climbing away from it. */
	float over;
	boolean climbs;
	/** Its animation is about to swing it round too fast to step, or is at it: its feet are off the ground till it slows. */
	boolean whirls;
	/** An animation that swings it right round is playing: only then is it followed round. */
	boolean swings;
	/** It goes too fast for the steps of its animation. */
	private boolean hurries;
	private boolean whirled;
	/** It's landing, or a move has just let its feet go: one that's down stays where it came down ({@link #spot}) till it's stepped off, and isn't dragged to where it stands. */
	boolean holds;
	/** How much each foot is held on its spot, and how much it lies there as it's set (0 to 1). */
	final float[] spot, place;
	/** Where each foot was last drawn (model blocks) and how far round, how high its sole was over the ground and its animation's foot over where it stands, and whether that's known. */
	final float[] seenX, seenZ, seenTurn, seenOver, seenLift;
	/** How high the ground is that each foot is on or comes down to (model blocks). */
	final float[] floor;
	boolean seen;
	private final boolean[] kept;
	private double seenAtX, seenAtZ;
	private float seenFaces;
	Quaternionf @Nullable [] moved;
	/** Whether each foot is in the air. */
	final boolean[] up;
	/** Whether each foot is where it was set down as it stood, and hasn't stepped off since. */
	private final boolean[] stood;

	private final double[] atX, atY, atZ, fromX, fromY, fromZ, to;
	private final float[] atTurn, fromTurn, swing, pace, drawn, looked, led;
	private double time = Double.NaN, lastX, lastY, lastZ, vx, vz;
	private float lastYaw, lastRound, lastAngle, spin;

	Gait(int legs) {
		this.legs = legs;
		this.x = new float[legs];
		this.y = new float[legs];
		this.z = new float[legs];
		this.turn = new float[legs];
		this.droop = new float[legs];
		this.heel = new float[legs];
		this.atX = new double[legs];
		this.atY = new double[legs];
		this.atZ = new double[legs];
		this.fromX = new double[legs];
		this.fromY = new double[legs];
		this.fromZ = new double[legs];
		this.to = new double[legs];
		this.atTurn = new float[legs];
		this.fromTurn = new float[legs];
		this.swing = new float[legs];
		this.pace = new float[legs];
		this.up = new boolean[legs];
		this.stood = new boolean[legs];
		this.drawn = new float[legs];
		this.looked = new float[legs];
		this.led = new float[legs];
		this.spot = new float[legs];
		this.place = new float[legs];
		this.seenX = new float[legs];
		this.seenZ = new float[legs];
		this.seenTurn = new float[legs];
		this.seenOver = new float[legs];
		this.seenLift = new float[legs];
		this.floor = new float[legs];
		this.kept = new boolean[legs];
	}

	/** The body's been swung round to {@link #round} since the feet were worked out: those in the air go with it now, not a frame late. */
	void follow() {
		float by = this.round == 0.0F && this.lastRound == 0.0F ? 0.0F : wrap(this.round - this.lastRound);
		if (by == 0.0F) {
			return;
		}
		for (int i = 0; i < this.legs; i++) {
			if (this.up[i]) {
				float s = this.swing[i], part = this.whirls ? by : by * (1.0F - over(s)), c = Mth.cos(part), d = Mth.sin(part), x = this.x[i] - this.aside, z = this.z[i] - this.along;
				this.x[i] = this.aside + x * c + z * d;
				this.z[i] = this.along - x * d + z * c;
				this.turn[i] = wrap(this.turn[i] + part);
			}
		}
	}

	/** How far over to its next spot a foot is, {@code s} of the way through its swing. */
	private float over(float s) {
		return Mth.lerp(this.even, s * s * (3.0F - 2.0F * s), s);
	}

	/** When in a stride its feet are most nearly where they stand now: it sets off from there. */
	private float like(Way way) {
		int best = 0;
		float least = Float.MAX_VALUE;
		int one = way.feet.length / way.rounds;
		for (int t = 0; t < one; t++) {
			float off = 0.0F;
			for (int i = 0; i < this.legs; i++) {
				off += Mth.square(way.feet[t][i] - this.z[i]);
			}
			if (off < least) {
				least = off;
				best = t;
			}
		}
		return best / (float) one;
	}

	/** The steps of an animation, or null if they aren't to be had at this pace: it takes its own then. */
	@Nullable Way suits(@Nullable Way way) {
		return this.hurries ? null : way;
	}

	/** How far it is through the animation it walks in (0 to 1). */
	float through(Way way) {
		return (this.lap % way.rounds + this.phase) / way.rounds;
	}

	/** When each leg's turn comes in a stride: two legs in turn; four by corners, the front of each pair just ahead. */
	private float turnOf(int leg, @Nullable Way way, float down) {
		float own = this.legs < 4 ? leg * 0.5F : switch (leg) {
			case 0 -> 0.0F;
			case 1 -> 0.5F;
			case 2 -> 0.42F;
			default -> 0.92F;
		};
		if (way == null) {
			return own;
		}
		float turn = 1.5F + down * 0.5F - way.swing[leg];
		if (this.legs < 4 || this.gallop <= 0.0F) {
			return turn;
		}
		// its own order, from when the first leg's turn comes in the animation
		own += 1.5F + down * 0.5F - way.swing[0];
		return turn + this.gallop * (float) Math.IEEEremainder(own - turn, 1.0) + 1.0F;
	}

	/**
	 * Moves the feet on to {@code now}. Legs go left, right (or front left, front right, back left, back right).
	 * {@code yaw}: its body's turn (degrees); {@code walking}: its feet are its own to place; {@code rides}: someone's in the
	 * saddle, so its body keeps its height; {@code way}: the steps of the animation it's walking in, or null.
	 */
	void update(double now, double px, double py, double pz, float yaw, float scale, Home[] homes, @Nullable Way way, boolean walking, boolean rides, Ground ground) {
		float faces = (180.0F - yaw) * Mth.DEG_TO_RAD, c = Mth.cos(faces), d = Mth.sin(faces), angle = faces + this.round, cos = Mth.cos(angle), sin = Mth.sin(angle);
		double ax = px, az = pz;
		// where the body has got to over them
		px += (this.aside * c + this.along * d) * scale;
		pz += (-this.aside * d + this.along * c) * scale;
		double dt = now - this.time;
		boolean fresh = !(dt >= 0.0 && dt < LOST) || Math.abs(px - this.lastX) + Math.abs(py - this.lastY) + Math.abs(pz - this.lastZ) > 4.0 * Math.max(1.0, dt);
		if (fresh) {
			this.weight = walking ? 1.0F : 0.0F;
			this.going = way != null ? 1.0F : 0.0F;
			this.vx = this.vz = this.spin = 0.0F;
			this.sink = this.need = this.even = 0.0F;
			dt = 0.0;
		} else if (dt > 0.0) {
			float ease = 1.0F - (float) Math.exp(-dt / 1.5);
			this.vx += ((px - this.lastX) / dt - this.vx) * ease;
			this.vz += ((pz - this.lastZ) / dt - this.vz) * ease;
			this.spin += (float) ((-Mth.wrapDegrees(yaw - this.lastYaw) * Mth.DEG_TO_RAD / dt + (this.whirls || this.whirled ? 0.0F : wrap(this.round - this.lastRound) / dt) - this.spin) * ease);
			// (in the air it's carried round whole, and comes down under the body)
			this.whirled = this.whirls;
			this.weight = Mth.approach(this.weight, walking ? 1.0F : 0.0F, (float) dt / EASE);
			if (way != null && this.going <= 0.0F) {
				this.phase = like(way);
			}
			this.going = Mth.approach(this.going, way != null ? 1.0F : 0.0F, (float) dt / EASE);
		}
		this.time = now;
		this.since = fresh ? -1.0F : (float) dt;
		this.lastX = px;
		this.lastY = py;
		this.lastZ = pz;
		this.lastYaw = yaw;
		if (fresh || dt > 0.0) {
			// (drawn again at the same moment, its feet still go round with it from where they last moved)
			this.lastRound = this.round;
		}
		if (fresh || this.weight <= 0.0F) {
			for (int i = 0; i < this.legs; i++) {
				this.kept[i] = false;
				this.spot[i] = this.place[i] = 0.0F;
				this.up[i] = false;
				this.stood[i] = true;
				this.atX[i] = px + (homes[i].x * cos + homes[i].z * sin) * scale;
				this.atZ[i] = pz + (-homes[i].x * sin + homes[i].z * cos) * scale;
				this.atTurn[i] = angle;
				this.atY[i] = set(i, px, py, pz, homes[i], scale, ground);
			}
		} else if (dt > 0.0) {
			hold((float) dt, px, py, pz, scale, homes, ground);
			walk((float) dt, px, py, pz, angle, cos, sin, scale, homes, way, ground);
		}
		if (fresh || dt > 0.0) {
			this.seen = false;
			this.seenAtX = ax;
			this.seenAtZ = az;
			this.seenFaces = faces;
		}
		for (int i = 0; i < this.legs; i++) {
			double wx, wy, wz;
			float t = this.atTurn[i];
			this.droop[i] = 0.0F;
			if (this.up[i]) {
				float s = this.swing[i], on = over(s), arc = 4.0F * s * (1.0F - s);
				arc = this.soft ? Mth.square(Mth.sin(s * Mth.PI)) : arc;
				double a = this.fromY[i], b = this.atY[i], tall = homes[i].tall * scale;
				wx = Mth.lerp(on, this.fromX[i], this.atX[i]);
				wz = Mth.lerp(on, this.fromZ[i], this.atZ[i]);
				// up over the edge of a step before it goes across, and down off one after
				float rise = b > a ? 1.0F - (1.0F - s) * (1.0F - s) * (1.0F - s) : s * s * s;
				wy = Mth.lerp(rise, a, b) + arc * tall * this.lift;
				t = this.fromTurn[i] + wrap(t - this.fromTurn[i]) * on;
				// (no further than it's off the ground: a long foot's toes would be through it)
				this.droop[i] = Math.min(Mth.sin(s * Mth.PI) * (1.0F - s) * 0.9F, arc * homes[i].tall * this.lift / Math.max(homes[i].wide, 0.05F));
			} else {
				wx = this.atX[i];
				wy = this.atY[i];
				wz = this.atZ[i];
			}
			double dx = (wx - ax) / scale, dz = (wz - az) / scale;
			this.x[i] = (float) (dx * c - dz * d);
			this.y[i] = (float) ((wy - py) / scale);
			this.floor[i] = (float) ((this.atY[i] - py) / scale);
			this.z[i] = (float) (dx * d + dz * c);
			this.turn[i] = wrap(t - faces);
		}
		float settle = Mth.clamp(this.need, 0.0F, homes[0].tall * (rides ? 0.2F : 0.45F)) * this.weight;
		// down to low ground soon, up again slowly, so it doesn't bob with each foot
		this.sink += (settle - this.sink) * (1.0F - (float) Math.exp(-dt / (settle > this.sink ? 1.5 : 10.0)));
	}

	/** Sets a foot that's down on the ground down there, where it was last drawn, and lets one go that its animation lifts. */
	private void hold(float dt, double px, double py, double pz, float scale, Home[] homes, Ground ground) {
		boolean holds = this.holds && !this.whirls && this.round == 0.0F;
		float c = Mth.cos(this.seenFaces), d = Mth.sin(this.seenFaces);
		for (int i = 0; i < this.legs; i++) {
			float tall = homes[i].tall;
			if (!holds || this.lands && this.seen && this.seenLift[i] > OFF * tall) {
				this.kept[i] = false;
			} else if (!this.kept[i] && this.seen && this.seenOver[i] < TOUCH * tall) {
				this.kept[i] = true;
				this.spot[i] = 1.0F;
				this.up[i] = false;
				this.stood[i] = true;
				this.atX[i] = this.seenAtX + (this.seenX[i] * c + this.seenZ[i] * d) * scale;
				this.atZ[i] = this.seenAtZ + (-this.seenX[i] * d + this.seenZ[i] * c) * scale;
				this.atTurn[i] = this.seenFaces + this.seenTurn[i];
				this.atY[i] = set(i, px, py, pz, homes[i], scale, ground);
			}
			this.place[i] = Mth.approach(this.place[i], this.kept[i] ? 1.0F : 0.0F, dt / HOLD);
			this.spot[i] = this.kept[i] ? 1.0F : Math.max(0.0F, this.spot[i] - dt / HOLD);
		}
	}

	private void walk(float dt, double px, double py, double pz, float angle, float cos, float sin, float scale, Home[] homes, @Nullable Way way, Ground ground) {
		float fastest = 0.0F, tall = 0.0F, reach = Float.MAX_VALUE;
		for (Home home : homes) {
			double ox = (home.x * cos + home.z * sin) * scale, oz = (-home.x * sin + home.z * cos) * scale;
			fastest = Math.max(fastest, (float) Math.hypot(this.vx + this.spin * oz, this.vz - this.spin * ox));
			tall = Math.max(tall, home.tall * scale);
			reach = Math.min(reach, home.reach * scale);
		}
		this.hurries = fastest > (this.legs < 4 ? FAST : FAST_FOUR) * (this.hurries ? EASY : 1.0F) * tall;
		float most = DOWN;
		if (way != null) {
			// its animation's own steps, longer if it must to keep up; two legs take them no longer than they reach, unless they must
			float own = way.reach * scale, need = fastest * QUICKEST * Mth.sqrt(tall) * way.down * (this.legs < 4 ? 0.5F : 1.0F);
			reach = own < reach ? Mth.clamp(need, own, reach) : this.legs < 4 ? Mth.clamp(need, reach, own) : own;
			most = way.down;
		}
		float size = Mth.sqrt(tall);
		boolean moving = fastest > STILL;
		// short legs would only flicker at their own quickest: they bound instead, as far as that doesn't leave a bigger body in the air
		float calm = Math.min(CALM, 2.0F * reach / (Math.max(fastest, STILL) * Mth.clamp(tall * 0.3F, 0.17F, 0.5F))), quickest = tall < 1.0F ? Math.max(QUICKEST * size, calm) : QUICKEST * size;
		float stride = Mth.clamp(2.0F * reach / (Math.max(fastest, STILL) * most), quickest, Math.max(SLOWEST * size, quickest));
		float down = Mth.clamp(2.0F * reach / (Math.max(fastest, STILL) * stride), DOWN_LEAST, most);
		this.even = Mth.approach(this.even, tall < SHORT ? Mth.clamp((EVEN - down) / (EVEN - DOWN_LEAST), 0.0F, 1.0F) : 0.0F, dt / EASE);
		// how much of its steps it takes: at a crawl they're shorter, and nearer where it stands
		float full = Math.min(fastest * down * stride * 0.5F / reach, 1.0F);
		this.gallop = Mth.approach(this.gallop, way != null && way.trots && down < GALLOP ? 1.0F : 0.0F, dt / (2.0F * EASE));
		float before = this.phase;
		if (moving) {
			this.phase += dt / stride;
			if (this.phase >= 1.0F) {
				this.phase %= 1.0F;
				this.lap = this.lap + 1 & 1;
			}
		}
		int busy = -1, standing = 0;
		boolean whirls = this.whirls;
		// a foot in the air goes round with the body
		float swung = this.round == 0.0F && this.lastRound == 0.0F ? 0.0F : wrap(angle - this.lastAngle), c = Mth.cos(swung), d = Mth.sin(swung);
		this.lastAngle = angle;
		for (int i = 0; i < this.legs; i++) {
			if (this.up[i]) {
				busy = i;
				if (swung != 0.0F) {
					double x = this.fromX[i] - px, z = this.fromZ[i] - pz;
					this.fromX[i] = px + x * c + z * d;
					this.fromZ[i] = pz - x * d + z * c;
					this.fromTurn[i] += swung;
				}
			} else {
				standing++;
			}
		}
		for (int i = 0; i < this.legs; i++) {
			Home home = homes[i];
			double ox = (home.x * cos + home.z * sin) * scale, oz = (-home.x * sin + home.z * cos) * scale;
			double hx = px + ox, hz = pz + oz, mx = this.vx + this.spin * oz, mz = this.vz - this.spin * ox;
			if (!this.up[i]) {
				float on = moving ? ahead(home, way, i, reach / scale) * scale * full : 0.0F;
				double off = Math.hypot(this.atX[i] - hx + sin * on, this.atZ[i] - hz + cos * on);
				this.stood[i] |= !moving;
				if (this.stood[i]) {
					// (one that's still where it stood hasn't been left behind)
					off = Math.min(off, Math.hypot(this.atX[i] - hx, this.atZ[i] - hz));
				}
				boolean behind = this.legs < 4 || (hx - sin * on - this.atX[i]) * mx + (hz - cos * on - this.atZ[i]) * mz > 0.0;
				float turn = turnOf(i, way, down), mine = (this.phase + turn) % 1.0F, was = (before + turn) % 1.0F;
				boolean lift;
				if (moving) {
					// its turn has come, or it's been left behind
					lift = mine >= down && (was < down || was > mine || behind && off > reach * 0.5F) || off > reach * 1.3F;
					// at a walk the last one down waits for another, as far as it can reach
					lift &= way == null || standing > 1 || down < 0.5F || off > reach * 1.3F;
					this.pace[i] = Math.max(1.0F / Math.max((1.0F - down) * stride, 2.0F), Math.min(Math.abs(this.spin) / AHEAD, 0.4F));
				} else if (this.lands) {
					// (it has just come down: it stands as it landed till it has its balance)
					lift = false;
				} else {
					// standing: one foot (or a pair across from each other) at a time goes back under it
					float loose = home.tall * scale * LOOSE + this.drawn[i];
					lift = (off > loose || Math.abs(wrap(this.atTurn[i] - angle)) > 0.35F) && (busy < 0 || this.legs == 4 && busy == 3 - i && this.swing[busy] < 0.3F);
					this.pace[i] = 1.0F / (SETTLE * size * Mth.clamp((float) off / (home.tall * scale * FAR_OFF), 1.0F, 2.0F));
				}
				if (this.soft) {
					this.pace[i] = Math.min(this.pace[i], SOFTLY / size);
				}
				if (!lift && !whirls) {
					continue;
				}
				this.up[i] = true;
				this.stood[i] = false;
				standing--;
				busy = i;
				this.swing[i] = 0.0F;
				this.fromX[i] = this.atX[i];
				this.fromY[i] = this.atY[i];
				this.fromZ[i] = this.atZ[i];
				this.fromTurn[i] = this.atTurn[i];
				this.led[i] = 0.0F;
			} else {
				float next = this.swing[i] + dt * this.pace[i];
				this.swing[i] = whirls ? Math.max(this.swing[i], Math.min(next, 0.5F)) : next;
			}
			if (this.swing[i] >= 1.0F) {
				this.up[i] = false;
				standing++;
				continue;
			}
			// down ahead of its place, so it passes under the hip half way through its time on the ground
			float left = (1.0F - this.swing[i]) / this.pace[i], lead = moving ? Math.min(down * stride * 0.5F, reach / Math.max(fastest, STILL)) : 0.0F;
			if (moving) {
				float led = ahead(home, way, i, reach / scale) * scale * full;
				this.led[i] = Math.abs(led) > Math.abs(this.led[i]) ? led : this.led[i];
			}
			// (one it stops in the middle of is finished as it was begun, and the foot steps back under after)
			float ahead = this.led[i];
			double tx = hx - sin * ahead + mx * (left + lead), tz = hz - cos * ahead + mz * (left + lead);
			float on = this.spin * (left + lead);
			boolean thrown = this.round != 0.0F || this.whirls;
			if (thrown ? Math.abs(on) > 0.4F : Math.hypot(this.vx, this.vz) < STILL) {
				// it's set down round the middle, not off along a straight line
				float furthest = thrown ? AHEAD : TURNS;
				on = Mth.clamp(on, -furthest, furthest);
				float a = Mth.cos(on), b = Mth.sin(on);
				tx = px + this.vx * (left + lead) + (ox - sin * ahead) * a + (oz - cos * ahead) * b;
				tz = pz + this.vz * (left + lead) - (ox - sin * ahead) * b + (oz - cos * ahead) * a;
			}
			// the spot is followed gently, so a foot on its way doesn't swerve as the body sets off
			double hold = this.swing[i] < 0.05F || whirls ? 1.0 : Math.min(1.0, dt * this.pace[i] * 4.0);
			this.atX[i] += (tx - this.atX[i]) * hold;
			this.atZ[i] += (tz - this.atZ[i]) * hold;
			this.atTurn[i] += wrap(angle + on - this.atTurn[i]) * (float) hold;
			// the ground is looked up once a tick
			this.looked[i] += dt;
			if (this.swing[i] < 0.05F || this.looked[i] >= 1.0F) {
				this.looked[i] = 0.0F;
				this.to[i] = set(i, px, py, pz, home, scale, ground);
			}
			double y = this.to[i];
			this.atY[i] += (y - this.atY[i]) * (this.swing[i] < 0.05F ? 1.0 : Math.min(1.0, dt * this.pace[i] * 4.0));
			if (Math.abs(this.atY[i] - y) < 0.02 || this.swing[i] > 0.9F) {
				this.atY[i] = y;
			}
		}
	}

	/** How far ahead of where it stands a foot's steps have their middle (model blocks); {@code reach} either way of there is not much further than its leg goes. */
	private float ahead(Home home, @Nullable Way way, int leg, float reach) {
		if (way == null) {
			return home.ahead;
		}
		float ahead = home.z - way.middle[leg], spare = Math.max(home.reach - reach, home.reach * SPARE);
		return this.legs < 4 || strays(home, way, leg) ? ahead : Mth.lerp(this.gallop, Mth.clamp(ahead, home.ahead - spare, home.ahead + spare), home.ahead);
	}

	/** Whether it walks with a foot nowhere near where it stands: then it goes by its walk, whatever it reaches as it stands. */
	private static boolean strays(Home home, Way way, int leg) {
		return Math.abs(home.z - way.middle[leg] - home.ahead) > home.reach;
	}

	/** The ground a foot is put on; where there's none (over a ledge) the spot is drawn in under the body, and at last it hangs level. */
	private double set(int i, double px, double py, double pz, Home home, float scale, Ground ground) {
		float high = Math.max(home.tall * scale * 0.75F, home.tall * scale > 0.5F ? 1.05F : 0.0F);
		float back = home.mid * scale * Mth.cos(this.atTurn[i]), side = home.mid * scale * Mth.sin(this.atTurn[i]);
		for (int n = 0; n < 4; n++) {
			double in = n * 0.2, x = Mth.lerp(in, this.atX[i], px), z = Mth.lerp(in, this.atZ[i], pz), top = ground.top(x + side, py, z + back, home.sole * scale);
			if (!Double.isNaN(top) && top - py < high && py - top < high) {
				this.drawn[i] = (float) Math.hypot(x - this.atX[i], z - this.atZ[i]);
				this.atX[i] = x;
				this.atZ[i] = z;
				return top;
			}
		}
		this.drawn[i] = 0.0F;
		return py;
	}

	private static float wrap(float angle) {
		return (float) Math.IEEEremainder(angle, Mth.TWO_PI);
	}
}
