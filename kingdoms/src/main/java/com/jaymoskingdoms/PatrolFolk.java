package com.jaymoskingdoms;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * Whom the Farwatch's Patrol would have (called by Powers' {@code PatrolRecruits}, by name). Andy, 2026-12-29: "rarely ordinary people join so Sergeants
 * recruit up to three noble and worthy each".
 */
public final class PatrolFolk {
	/** One in this many of those with nothing against them has it in them. */
	private static final int ONE_IN = 4;

	private PatrolFolk() {
	}

	/** Whether {@code mob} is one of the townsfolk who'd do: free to go ({@link StarMuster#mayGo}), of no ill temper, and one of the few with it in them. */
	public static boolean worthy(PathfinderMob mob) {
		return mob instanceof Villager v && McaCompat.isMca(v) && StarMuster.mayGo(mob) && !ZFighterFolk.is(v) && !Outlaws.is(v) && McaCompat.temper(v) >= 0
			&& Math.floorMod(v.getUUID().getLeastSignificantBits() >> 7, ONE_IN) == 0;
	}

	/** Whether {@code mob} lives where some player rules, who ought to be asked first. */
	public static boolean spokenFor(PathfinderMob mob) {
		if (!(mob.level() instanceof ServerLevel level)) {
			return false;
		}
		Faction town = Factions.at(level.getServer(), level, mob.blockPosition());
		if (town != null) {
			for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
				if (Crowns.rules(level.getServer(), town, player.getUUID())) {
					return true;
				}
			}
		}
		return false;
	}
}
