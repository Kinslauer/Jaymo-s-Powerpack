package com.jaymoskingdoms;

import com.jaymoskingdoms.disasters.Doomsday;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * What Jaymo's Powers asks about our people and our troubles when another world falls on one of ours (its {@code
 * incursion.Answer} and {@code incursion.Comings}, by name): who of the gifted may go up and fight it, and whether something
 * as bad is on already.
 */
public final class StarMuster {
	private StarMuster() {
	}

	/** Whether {@code mob} is one of the townsfolk with nothing to keep them: no ruler, visitor, companion, captive, player's kin or part of a tale. */
	public static boolean mayGo(PathfinderMob mob) {
		return mob instanceof Villager v && !v.isBaby() && v.level() instanceof ServerLevel level && level == Factions.level(level.getServer())
			&& !Emigrants.staysPut(level, v) && !Emigrants.moving(v) && !SteadingTrips.away(v) && !HermitGunner.is(v);
	}

	/** Whether the world's ending is on, or the Solmeri are over a kingdom. */
	public static boolean trouble(MinecraftServer server) {
		return Doomsday.active(Factions.level(server)) || SolmereConquests.over(server);
	}
}
