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
public final class Leftovers {
	private Leftovers() {
	}

	/**
	 * Nothing of the tests before is left: every realm falls, every player goes home and every other entity is gone. Only
	 * between two batches ({@code EmptyBatchMixin}), when no test is running.
	 */
	public static void everything(final MinecraftServer server) {
		for (final net.minecraft.server.level.ServerPlayer player : java.util.List.copyOf(server.getPlayerList().getPlayers())) {
			server.getPlayerList().remove(player);
		}
		for (final Faction f : Factions.all(server)) {
			if (!f.fallen()) {
				Factions.update(server, f.id(), x -> x.withFallen(true).withLeader(Optional.empty()));
			}
		}
		server.overworld().setAttached(CastleCourts.COURTS, Map.of());
		for (final net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
			final java.util.List<Entity> left = new java.util.ArrayList<>();
			level.getAllEntities().forEach(left::add);
			left.forEach(Entity::discard);
		}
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

	/**
	 * Every realm whose ground reaches this test falls: a guard on it joins its garrison, and is given its arms. Only for a
	 * test in a batch of its own, where those realms are finished tests'.
	 */
	static void realmsAround(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final net.minecraft.core.BlockPos here = net.minecraft.core.BlockPos.containing(helper.getBounds().getCenter());
		for (int i = 0; i < 1000; i++) {
			Faction f = Factions.around(server, helper.getLevel(), here, Villages.VILLAGE_RADIUS + 16);
			if (f == null || f.fallen()) {
				f = Factions.at(server, helper.getLevel(), here);
			}
			if (f == null || f.fallen()) {
				return;
			}
			Factions.update(server, f.id(), x -> x.withFallen(true).withLeader(Optional.empty()));
		}
	}

	/** Takes a finished test's zombies and skeletons away: left standing, they frighten the townsfolk of the tests beside it. */
	static void monsters(final GameTestHelper helper) {
		helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, helper.getBounds().inflate(1.0),
			mob -> mob instanceof net.minecraft.world.entity.monster.zombie.Zombie || mob instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton)
			.forEach(Entity::discard);
	}
}
