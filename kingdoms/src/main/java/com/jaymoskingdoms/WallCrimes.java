package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Andy's walled-city pick s4 (2026-12-22): "Your engines and ram break any realm's wall, but doing it to a realm you're not
 * at war with is a crime: its guards come for you and your standing drops." A shot from a player's engine (or one their
 * company works) or a blow of their ram that lands on a realm's wall or buildings ({@link sailing.Bombardment}) is a
 * {@link Theft.Crime#WALLS} against it: cried out by whoever of its people saw it, near the player or on the wall, and found
 * out all the same if nobody did. No crime against a realm at war with theirs, nor against their own.
 */
public final class WallCrimes {
	/** A player's battering of one realm counts once in this long (ticks). */
	static final long ONCE_IN = 200;
	/** Its people this near the struck spot (blocks) see it. */
	static final double SEEN_AT_WALL = 32.0;

	private static final Map<String, Long> LAST = new HashMap<>();

	private WallCrimes() {
	}

	/** {@code by}'s shot or blow landed at {@code at}. */
	public static void struck(ServerLevel level, BlockPos at, Entity by) {
		MinecraftServer server = level.getServer();
		ServerPlayer player = by instanceof ServerPlayer p ? p : Company.ownerOf(server, by);
		if (player == null || player.isCreative() || level != Factions.level(server)) {
			return;
		}
		Faction f = realmAt(level, at);
		if (f == null || Wars.enemy(player, f)) {
			return;
		}
		long now = level.getGameTime();
		String key = player.getUUID() + "|" + f.id();
		Long last = LAST.get(key);
		if (last != null && now - last < ONCE_IN) {
			return;
		}
		LAST.put(key, now);
		if (LAST.size() > 256) {
			LAST.values().removeIf(t -> now - t > ONCE_IN);
		}
		List<LivingEntity> seen = new ArrayList<>(Theft.crimeWitnesses(level, f, player));
		for (Folk folk : level.getEntitiesOfClass(Folk.class, new AABB(at).inflate(SEEN_AT_WALL),
			x -> x.isAlive() && x.factionId() == f.id() && !seen.contains(x))) {
			seen.add(folk);
		}
		Theft.commit(player, level, f, Theft.Crime.WALLS, null, true, seen);
	}

	/** The standing settlement whose city wall, or claimed land, is at {@code at}. */
	private static @Nullable Faction realmAt(ServerLevel level, BlockPos at) {
		Faction f = CityGates.owner(level, at);
		if (f != null) {
			return f;
		}
		f = Factions.at(level.getServer(), level, at);
		return f != null && !f.fallen() ? f : null;
	}
}
