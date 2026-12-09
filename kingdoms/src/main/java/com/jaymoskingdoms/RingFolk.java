package com.jaymoskingdoms;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * (Z Fighter beat sheet, tournaments T1 to T5) Who of a town Jaymo's Powers may borrow for a tournament by its seat: the
 * crier who walks the streets the day before, the crowd round the ring and the children on its fence, the judge at the
 * table. Read by reflection.
 */
public final class RingFolk {
	private RingFolk() {
	}

	/**
	 * {@code v} is free to watch a fight, or to walk the streets crying one: awake, on their feet, not held, at work on an
	 * arrest, brawling, trading, the ruler (who comes for the prize, {@link SiegeNight#ruler}) or the town's own crier
	 * ({@link TownCrier}, who keeps to the seat). Children too.
	 */
	public static boolean free(ServerLevel level, Villager v) {
		return v.isAlive() && !v.isSleeping() && !Downed.isDowned(v) && !Arrests.held(v) && !Arrests.busy(v) && !Rulers.is(v)
			&& !Retaliation.brawling(v) && v.getTradingPlayer() == null && !v.isPassenger() && (v.isBaby() || !TownCrier.isCrier(level, v));
	}

	/** {@code mob} is one of a town's elders (they sit as judge, when there is one). */
	public static boolean elder(Mob mob) {
		return OldAge.elder(mob);
	}
}
