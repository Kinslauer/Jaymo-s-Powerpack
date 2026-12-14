package com.jaymoskingdoms.soulslike;

import net.minecraft.world.entity.Entity;

/**
 * One of a pair of bosses who fight as one (Soulslike Weaponry's Day Stalker and Night Prowler): neither's blows, fire or
 * shots harm the other.
 */
public interface Twin {
	/** Whether {@code other} is this one's partner. */
	boolean isPartner(Entity other);

	/** Whether {@code victim} is spared what {@code source} (a twin, or what one threw) does: it is that twin or its partner. */
	static boolean spared(Entity source, Entity victim) {
		return victim == source || source instanceof Twin twin && twin.isPartner(victim) || victim instanceof Warmth;
	}

	/** A twin who takes turns in the air with the other. */
	interface Flier {
		boolean flying();

		void setFlying(boolean flying);
	}
}
