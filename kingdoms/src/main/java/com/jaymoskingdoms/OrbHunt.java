package com.jaymoskingdoms;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Jaymo's Powers' wish orbs (Andy's Z Fighter beat sheet, row W): the folk who keep some of the shrines, and what the
 * towns say after the dragon rises. Powers calls these by reflection; without MCA a keeper is Powers' own plain villager.
 */
public final class OrbHunt {
	private OrbHunt() {
	}

	/**
	 * Someone who lives by a shrine and won't give its orb up for nothing: a villager of MCA's own name and looks, a child if
	 * {@code child}, grey-haired if {@code old}, a woman if {@code female}, tagged {@code tag}, living at {@code home}. Null
	 * without MCA.
	 */
	public static @Nullable LivingEntity keeper(ServerLevel level, Vec3 at, float yaw, boolean female, boolean child, boolean old, BlockPos home,
		String tag) {
		return McaCompat.LOADED ? McaBridge.shrineKeeper(level, at, yaw, female, child, old, home, tag) : null;
	}

	/**
	 * Every town whose seat is within {@code range} of {@code at} (or, if none is, the nearest town) has {@code said} going
	 * round from {@code wait} days on: two of its folk talk it over where a player can hear (each line by one of them in
	 * turn). The count of towns told.
	 */
	public static int gossipNear(MinecraftServer server, BlockPos at, double range, List<Component> said, int wait) {
		int told = 0;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || f.seat().distSqr(at) > range * range) {
				continue;
			}
			Overheard.gossip(server, f.id(), said, wait);
			told++;
		}
		if (told == 0) {
			Faction near = Tales.nearest(server, at, null, false);
			if (near != null) {
				Overheard.gossip(server, near.id(), said, wait);
				told++;
			}
		}
		return told;
	}
}
