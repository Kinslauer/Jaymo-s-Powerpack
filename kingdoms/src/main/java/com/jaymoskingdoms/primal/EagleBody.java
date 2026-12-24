package com.jaymoskingdoms.primal;

import net.minecraft.sounds.SoundEvent;

/** What an {@link EagleMind} needs of the bird it flies: how it shows itself, and its voice. */
public interface EagleBody {
	/** How it carries itself, for its drawn pose. */
	enum Way {
		/** On its feet. */
		STANDING,
		/** On its feet, folded up. */
		FOLDED,
		/** Beating its wings. */
		FLAPPING,
		/** Wings held out. */
		GLIDING,
		/** Wings folded, falling on something. */
		STOOPING;

		public boolean aloft() {
			return this.ordinal() >= FLAPPING.ordinal();
		}
	}

	/** One of the small things it does at rest. */
	enum Fidget {
		LOOK_OUT, PREEN
	}

	Way way();

	void way(Way way);

	void fidget(Fidget what);

	/** Its cry of warning or anger. */
	SoundEvent screech();
}
