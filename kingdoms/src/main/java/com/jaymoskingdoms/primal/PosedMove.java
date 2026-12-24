package com.jaymoskingdoms.primal;

import net.minecraft.world.entity.AnimationState;

/** (Client) a pose a creature goes into, holds and comes out of, each with a move of its own (Primal's three-part moves). */
public final class PosedMove {
	public final AnimationState in = new AnimationState(), hold = new AnimationState(), out = new AnimationState();
	/** How long it takes to get into it (ticks). */
	private final int into;
	private boolean on;
	private int since;

	PosedMove(int into) {
		this.into = into;
	}

	/** {@code now} is the creature's age. One first seen in the pose is already in it. */
	void tick(boolean on, int now) {
		if (on != this.on) {
			this.on = on;
			this.since = now;
			this.hold.stop();
			if (!on) {
				this.in.stop();
				this.out.start(now);
			} else {
				this.out.stop();
				if (now <= 1) {
					this.hold.start(now);
				} else {
					this.in.start(now);
				}
			}
		} else if (on && !this.hold.isStarted() && now - this.since >= this.into) {
			this.in.stop();
			this.hold.start(now);
		}
	}
}
