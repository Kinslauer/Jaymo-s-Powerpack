package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.FarPlaces;
import com.jaymoskingdoms.spared.SparedBook.Standing;
import com.jaymoskingdoms.spared.SparedPlan.Country;
import com.jaymoskingdoms.spared.SparedPlan.Place;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Which way anybody is, on the {@link Spared}. You can come out anywhere in it, and all its people live in one stretch: there's smoke to be seen
 * from a long way off, now and then till you've found one of its two towns, and once each time you come after that.
 */
final class SparedWay {
	/** How near a town is found, and how far off the smoke's worth a word (blocks). */
	static final double FOUND = 170.0, FAR = 320.0;
	/** How long after they come it's first seen, and how often after that till they've found it (seconds). */
	private static final int FIRST = 6, EVERY = 30;
	private static final String KNOWS = "knows_way";
	/** How long each has been there this time (seconds). */
	private static final Map<UUID, Integer> HERE = new HashMap<>();

	private SparedWay() {
	}

	static void clear() {
		HERE.clear();
	}

	/** Whichever town is nearer to (x, z). */
	static BlockPos nearer(Country land, double x, double z) {
		BlockPos city = land.at(Place.CITY), town = land.at(Place.TOWN);
		return Math.hypot(x - city.getX(), z - city.getZ()) < Math.hypot(x - town.getX(), z - town.getZ()) ? city : town;
	}

	static void tick(ServerLevel level, Country land) {
		if (level.getGameTime() % 20L != 11L) {
			return;
		}
		HERE.keySet().removeIf(id -> level.getPlayerByUUID(id) == null);
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			int here = HERE.merge(player.getUUID(), 1, Integer::sum) - FIRST;
			BlockPos to = nearer(land, player.getX(), player.getZ());
			double off = Math.hypot(player.getX() - to.getX(), player.getZ() - to.getZ());
			Standing now = SparedBook.of(player);
			boolean knows = now.rest().getBooleanOr(KNOWS, false);
			if (off < FOUND && !knows) {
				now.rest().putBoolean(KNOWS, true);
				now.save(player);
			}
			if (off < FAR || here < 0 || here % EVERY != 0 || knows && here > 0) {
				continue;
			}
			player.sendOverlayMessage(Component.translatable(off > 1200.0 ? "message.jaymoskingdoms.spared.smoke_far" : "message.jaymoskingdoms.spared.smoke",
				FarPlaces.way(player.blockPosition(), to)).withStyle(ChatFormatting.GRAY));
		}
	}
}
