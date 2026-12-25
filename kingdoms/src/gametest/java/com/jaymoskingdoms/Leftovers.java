package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What a game test leaves behind it. The realms and people of one that is done live on beside every test after it: a realm
 * digs mines, sends carts and thieves and steals rulers, and its people get into the others' way.
 */
final class Leftovers {
	private Leftovers() {
	}

	/** Every realm seated in this test falls, and everyone in it but players is gone. */
	static void clear(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final AABB box = helper.getBounds().inflate(1.0);
		final Map<String, CastleCourts.Court> courts = new HashMap<>(server.overworld().getAttachedOrElse(CastleCourts.COURTS, Map.of()));
		for (final Faction f : Factions.all(server)) {
			if (!f.fallen() && box.contains(Vec3.atCenterOf(f.seat()))) {
				courts.remove(Integer.toString(f.id()));
				Factions.update(server, f.id(), x -> x.withFallen(true).withLeader(Optional.empty()));
			}
		}
		server.overworld().setAttached(CastleCourts.COURTS, Map.copyOf(courts));
		helper.getLevel().getEntitiesOfClass(Entity.class, box, e -> !(e instanceof Player)).forEach(Entity::discard);
	}

	/** Takes a finished test's zombies and skeletons away: left standing, they frighten the townsfolk of the tests beside it. */
	static void monsters(final GameTestHelper helper) {
		helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, helper.getBounds().inflate(1.0),
			mob -> mob instanceof net.minecraft.world.entity.monster.zombie.Zombie || mob instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton)
			.forEach(Entity::discard);
	}
}
