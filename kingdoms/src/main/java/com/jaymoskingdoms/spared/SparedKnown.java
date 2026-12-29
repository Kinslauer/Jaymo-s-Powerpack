package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.SparedPeople;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * The two in charge of the {@link Spared} are people you know from home (Andy's pick): the east has a ruler of yours, the west one of
 * your smiths, who never had a cross word here and have hated each other for years there. Whoever's near a player at home is
 * noted now and then, name and face, until that land is first walked into; from then on those two are who they are.
 */
final class SparedKnown {
	/** How often it's looked for (ticks), and how near a player they must be (blocks). */
	private static final int EVERY = 200;
	private static final double NEAR = 32.0;
	static final String RULER = "known_ruler", SMITH = "known_smith";

	private SparedKnown() {
	}

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel there = Spared.level(server);
		if (there == null) {
			return;
		}
		note(server, there, RULER, SparedPeople.Trade.RULER, SparedFolk.LORD);
		note(server, there, SMITH, SparedPeople.Trade.SMITH, SparedFolk.HEAD);
	}

	private static void note(MinecraftServer server, ServerLevel there, String key, SparedPeople.Trade trade, String who) {
		CompoundTag book = SparedBook.read(there);
		if (book.contains(key) || !SparedBook.person(there, who).isEmpty()) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.level().dimension() != Level.OVERWORLD || player.isSpectator()) {
				continue;
			}
			LivingEntity one = SparedPeople.known(player, trade, NEAR);
			if (one != null) {
				CompoundTag kept = new CompoundTag(), look = SparedPeople.look(one);
				kept.putString("name", one.getName().getString());
				kept.putBoolean("female", look.getBooleanOr("female", false));
				kept.put("look", look);
				SparedBook.write(there, b -> b.put(key, kept));
				return;
			}
		}
	}

	/** Who from home has {@code who}'s place there, or empty when nobody was ever noted for it. */
	static CompoundTag from(ServerLevel there, String who) {
		return who.equals(SparedFolk.LORD) ? SparedBook.read(there).getCompoundOrEmpty(RULER) : who.equals(SparedFolk.HEAD) ? SparedBook.read(there).getCompoundOrEmpty(SMITH) : new CompoundTag();
	}
}
