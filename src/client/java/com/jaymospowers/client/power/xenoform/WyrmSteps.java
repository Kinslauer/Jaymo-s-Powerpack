package com.jaymospowers.client.power.xenoform;

/**
 * Where {@link EnderBody}'s four feet are. One that's down stays where it stands while the body goes over it, however fast that goes
 * or changes its pace; the rest swing forward to where the next step begins. Off the ground they reach down, and the two that
 * come down first take the landing where they are. All in the dragon's own pixels: along the body (behind it +), and up.
 */
final class WyrmSteps {
	/** Half a stride walking and running. */
	private static final float WALK_HALF = 16.0F, RUN_HALF = 21.0F;
	/** How long a foot takes forward (ticks), slow and at full stride, and the least and most of a step one is down for. */
	private static final float SWING_SLOW = 9.0F, SWING = 4.3F, LEAST = 0.22F, MOST = 0.7F;
	/** The pace (pixels a tick) it breaks into a run from and runs in full at, and the one a stride is full at. */
	private static final float RUNS_FROM = 15.0F, RUNS = 21.0F, FULL = 10.0F;
	/** How far a hind foot is behind its opposite fore foot (of a step). */
	private static final float LATE = 0.2F;
	/** Standing, a foot this far from its place steps back to it, in so many ticks; no step takes longer than the next, nor less than the last. */
	private static final float ASTRAY = 6.0F, SETTLES = 6.0F, SLOWEST = 14.0F, QUICKEST = 3.0F, STILL = 1.0F;
	/** Farther than this from its place a foot can't stay down. */
	private static final float REACH = 30.0F;
	/**
	 * Faster than this (pixels a tick) no leg steps quickly enough: it bounds, its feet clear of the ground by so much but for a touch each round, until
	 * it's slower than the next again. A round takes so many ticks, with so much of a stride to each side, and it goes over to that in so many.
	 */
	private static final float BOUNDS = 11F, BOUNDED = 9.5F, CLEAR = 5F, ROUND = 11F, BOUND_HALF = 22.0F, TAKES_OFF = 4.5F;
	/** Faster than this (pixels a tick) straight from standing it springs off all four feet, and goes on at a bound for at least as long as that takes, unless it's slower than the next. */
	private static final float SPRINGS = BOUNDED, SPENT = 4F;
	/** In the air the feet get this much nearer to where they reach down to in a tick. */
	private static final float LETS_GO = 0.3F;
	/** Farther than this in one go (pixels) it was put there. */
	private static final float PUT = 300.0F;
	/**
	 * At a bound a foot touches the ground at the middle of its sweep, for so long at the most (ticks) and never going back further with it than
	 * this (pixels), and is clear of it again after so many ticks more.
	 */
	private static final float TOUCHES = 0.9F, HELD = 17F, RISES = 0.7F;
	/** At a bound, how far the hind feet are behind the fore ones, and the left behind the right (of a round). */
	private static final float BEHIND = 0.45F, APART = 0.1F;
	/** And one is picked up by no more than so much in a tick (pixels). */
	private static final float PICKS = 3F;
	/** A foot that's to stand comes down by so much in a tick (pixels). */
	private static final float DROPS = 4F, LIFTS = 2.5F;
	/** Where in a round the body is highest. */
	private static final float HIGHEST = 0.1F;
	private static final float FORGOTTEN = 20.0F;
	private static final float EASE = 0.05F;

	/** Fore right, fore left, hind right, hind left: how far behind the hip, and how high over the ground. */
	final float[] along = new float[4], high = new float[4];
	/** How much of a foot's swing is done (0 to 1); under 0 it's down. */
	private final float[] swing = new float[4], from = new float[4], fromHigh = new float[4];
	private final boolean[] did = new boolean[4];
	/** How much of a step is done (0 to 1), and how much it's running. */
	float cycle, run;
	/** How high a bound has the body just now (-1 to 1): highest between the hind feet's push and the fore feet's landing. */
	float leap;
	private float pace, age = Float.NaN;
	private double x, z;
	private boolean ground = true, springs;
	/** How far it has gone over to bounding (0 to 1), or under 0 when it doesn't. */
	private float bounds = -1.0F;

	/** As it stands, {@code rest} the places of its feet. */
	void stand(float[] rest) {
		for (int i = 0; i < 4; i++) {
			this.along[i] = rest[i];
			this.high[i] = 0.0F;
			this.swing[i] = -1.0F;
			this.did[i] = false;
		}
		this.cycle = this.run = this.pace = this.leap = 0.0F;
		this.bounds = -1.0F;
		this.springs = false;
		this.ground = true;
	}

	/**
	 * On to {@code now} (ticks): the body at {@code x}, {@code z} facing {@code yaw} (radians), {@code pixel} blocks to a pixel. {@code lift}: how high each
	 * foot is lifted in a step; {@code fall}, {@code fallHigh}: where it reaches down to off the {@code ground}.
	 */
	void step(float now, double x, double z, float yaw, float pixel, boolean ground, float[] rest, float[] lift, float[] fall, float[] fallHigh) {
		float dt = now - this.age;
		if (dt == 0.0F) {
			return;
		}
		double dx = x - this.x, dz = z - this.z;
		this.age = now;
		this.x = x;
		this.z = z;
		float far = (float) (Math.sqrt(dx * dx + dz * dz) / pixel), ahead = (float) ((-Math.sin(yaw) * dx + Math.cos(yaw) * dz) / pixel);
		if (!(dt > 0.0F && dt < FORGOTTEN) || far > PUT) {
			stand(rest);
			this.ground = ground;
			return;
		}
		// (going sideways it steps as if ahead: its legs only swing along it)
		float gone = ahead < -0.3F * far ? -far : far, most = (float) Math.pow(0.5F, dt);
		if (ground && this.ground && this.pace < STILL && Math.abs(gone) > SPRINGS * dt) {
			// (stood where they are, its feet would be left behind in one go)
			this.pace = Math.abs(gone) / dt;
			this.springs = true;
		}
		this.pace = Math.abs(gone) / dt + (this.pace - Math.abs(gone) / dt) * most;
		float fast = Math.max(0.0F, Math.min(1.0F, (this.pace - RUNS_FROM) / (RUNS - RUNS_FROM)));
		this.run = fast * fast * (3.0F - 2.0F * fast);
		float full = Math.min(1.0F, this.pace / FULL), half = (WALK_HALF + (RUN_HALF - WALK_HALF) * this.run) * (0.35F + 0.65F * full);
		// (down for as long as the body takes to go over it)
		float down = 2.0F * half / Math.max(this.pace, 0.1F), duty = Math.max(LEAST, Math.min(MOST, down / (down + SWING_SLOW + (SWING - SWING_SLOW) * full)));
		float goes = gone * duty / (2.0F * half);
		this.leap += ((ground && this.bounds >= 0.0F ? this.bounds * (float) Math.cos(2.0 * Math.PI * (this.cycle - HIGHEST)) : 0.0F) - this.leap) * (1.0F - (float) Math.pow(0.3F, dt));
		if (!ground) {
			float there = 1.0F - (float) Math.pow(1.0F - LETS_GO, dt);
			for (int i = 0; i < 4; i++) {
				this.along[i] += (fall[i] - this.along[i]) * there;
				this.high[i] += (fallHigh[i] - this.high[i]) * there;
				this.swing[i] = 0.0F;
			}
			this.cycle = wrap(this.cycle + goes * 0.3F);
			this.ground = this.springs = false;
			this.bounds = -1.0F;
			return;
		}
		boolean moves = this.pace > STILL;
		if (!this.ground) {
			this.ground = true;
			if (this.pace <= BOUNDS) {
				land(moves, rest, half, duty, gone);
				return;
			}
		}
		this.springs &= this.bounds < 1.0F && this.pace > SPENT;
		if (this.springs || this.pace > (this.bounds < 0.0F ? BOUNDS : BOUNDED)) {
			bound(dt, pace, gone < 0.0F, rest, lift);
			return;
		}
		if (this.bounds >= 0.0F) {
			this.bounds = -1.0F;
			land(moves, rest, half, duty, gone);
			return;
		}
		float was = this.cycle;
		this.cycle = wrap(was + goes);
		float back = gone < 0.0F ? -1.0F : 1.0F, by = Math.abs(goes);
		for (int i = 0; i < 4; i++) {
			// (going backwards the same step is taken the other way round)
			float u = at(was, i), aim = rest[i] + (i < 2 ? 2.0F * full : 0.0F) - back * half * (moves ? 1.0F : 0.0F);
			if (back < 0.0F) {
				u = wrap(duty - u);
			}
			float after = u + by, along = this.along[i] + (ahead < -0.3F * far ? -far : far);
			if (after >= 1.0F || u < duty) {
				this.did[i] = false;
			}
			if (this.swing[i] < 0.0F) {
				this.along[i] = along;
				this.high[i] = Math.max(0.0F, this.high[i] - DROPS * dt);
				float off = along - rest[i];
				boolean lifts = moves ? !this.did[i] && after >= duty && u < 1.0F && (u >= duty || after < 1.0F)
					: Math.abs(off) > ASTRAY && this.swing[i ^ 1] < 0.0F && this.swing[i ^ 2] < 0.0F;
				if (!lifts && Math.abs(off) <= REACH) {
					continue;
				}
				this.swing[i] = 0.0F;
				this.from[i] = along;
				this.fromHigh[i] = this.high[i];
				if (moves && u < duty) {
					// (it was down for the first part of this)
					u = duty;
				}
			}
			float left = Math.max(1.0F - u, 1.0E-4F), done = moves ? Math.max((1.0F - this.swing[i]) * Math.min(1.0F, Math.max(0.0F, after - u) / left), dt / SLOWEST) : dt / SETTLES;
			done = Math.min(done, dt / QUICKEST);
			this.swing[i] += done;
			if (this.swing[i] >= 1.0F - 1.0E-4F) {
				// (down since a little before now)
				float since = moves && after > 1.0F && by > 0.0F ? Math.min(1.0F, (after - 1.0F) / by) : 0.0F;
				this.along[i] = aim + gone * since;
				this.high[i] = 0.0F;
				this.swing[i] = -1.0F;
				this.did[i] = after < 1.0F;
				continue;
			}
			float s = this.swing[i], on = eased(s);
			this.along[i] = this.from[i] + (aim - this.from[i]) * on;
			this.high[i] = Math.max(0.0F, Math.min(this.high[i] + PICKS * dt, this.fromHigh[i] * (1.0F - on) + lift[i] * (0.3F + 0.7F * full) * (float) Math.sin(Math.PI * s)));
		}
	}

	/** On by {@code dt} ticks at a bound: both fore feet together, then both hind ones, each of them down for a moment in the middle of its way back. */
	private void bound(float dt, float pace, boolean backward, float[] rest, float[] lift) {
		if (this.bounds < 0.0F) {
			this.bounds = 0.0F;
			for (int i = 0; i < 4; i++) {
				this.from[i] = this.along[i];
				this.fromHigh[i] = this.high[i];
				this.swing[i] = 0.0F;
				this.did[i] = false;
			}
		}
		this.bounds = Math.min(1.0F, this.bounds + dt / TAKES_OFF);
		this.cycle = wrap(this.cycle + (backward ? -dt : dt) / ROUND);
		float s = this.bounds, on = s * s * (3.0F - 2.0F * s);
		// (on the ground a foot goes back as fast as the ground does, for so long to either side of the middle of its sweep: ticks)
		float held = Math.min(TOUCHES, HELD / pace) * 0.5F, sweep = ROUND * 0.25F;
		for (int i = 0; i < 4; i++) {
			float at = wrap(this.cycle + (i < 2 ? 0.0F : BEHIND) + ((i & 1) == 1 ? APART : 0.0F));
			double turn = 2.0 * Math.PI * at;
			float reach = -BOUND_HALF * (float) Math.cos(turn), clear = CLEAR;
			if (at < 0.5F) {
				float ticks = (at - 0.25F) * ROUND, off = Math.abs(ticks);
				reach = Math.copySign(swept(off, held, sweep, pace), ticks);
				float up = Math.min(1.0F, Math.max(0.0F, off - held) / RISES);
				clear *= up * up * (3.0F - 2.0F * up);
			}
			float least = mix(CLEAR, clear, on * on * on);
			this.along[i] = mix(this.from[i], rest[i] + reach, on);
			this.high[i] = Math.max(Math.min(least, this.fromHigh[i] + CLEAR * LIFTS * s),
				mix(this.fromHigh[i], clear + lift[i] * 0.5F * (1.0F - (float) Math.sin(turn)), on));
		}
	}

	/** How far from the middle of its sweep a foot is {@code off} ticks from there: with the ground while it's {@code held}, then slowing to the end of its reach. */
	private static float swept(float off, float held, float sweep, float pace) {
		if (off <= held) {
			return pace * off;
		}
		float from = pace * held, rest = sweep - held, t = Math.min(1.0F, (off - held) / rest), left = 1.0F - t;
		float fast = Math.min(pace * rest, 3.0F * (BOUND_HALF - from));
		return from + (BOUND_HALF - from) * t * t * (3.0F - 2.0F * t) + fast * t * left * left;
	}

	private static float mix(float a, float b, float t) {
		return a + (b - a) * t;
	}

	/** Down again: two feet across from each other stand where they are, and the other two go straight on to their next step; at no pace, all four stand. */
	private void land(boolean moves, float[] rest, float half, float duty, float gone) {
		int first = at(this.cycle, 1) < at(this.cycle, 0) ? 1 : 0;
		for (int i = 0; i < 4; i++) {
			boolean stands = !moves || (i < 2 ? i == first : i - 2 != first);
			this.did[i] = false;
			if (stands) {
				this.swing[i] = -1.0F;
			} else {
				this.high[i] = Math.max(0.0F, this.high[i]);
				this.swing[i] = 0.0F;
				this.from[i] = this.along[i];
				this.fromHigh[i] = this.high[i];
			}
		}
		if (moves) {
			float u = Math.max(0.0F, Math.min(0.5F, (this.along[first] - rest[first] + half) / (2.0F * half))) * duty;
			this.cycle = wrap(gone < 0.0F ? duty - u - (first == 1 ? 0.5F : 0.0F) : u - (first == 1 ? 0.5F : 0.0F));
		}
	}

	/** How far foot {@code i} is through its step. */
	private static float at(float cycle, int i) {
		return wrap(cycle + ((i < 2) == ((i & 1) == 1) ? 0.5F : 0.0F) + (i < 2 ? 0.0F : LATE));
	}

	/** From 0 to 1, slower at both ends. */
	private static float eased(float s) {
		return s - EASE * (float) Math.sin(2.0 * Math.PI * s);
	}

	private static float wrap(float of) {
		return of - (float) Math.floor(of);
	}
}
