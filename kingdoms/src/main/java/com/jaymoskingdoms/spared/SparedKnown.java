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
public final class SparedKnown {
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

	private static final String CAME = "joined_";

	/**
	 * Who leads the east ({@code east}) or the west of what's left of the Spared on the joined land: whoever led it there, with their name, look and
	 * whether they're a woman. Empty when they died there, when nobody was ever met there, or for somebody after them ({@code name}, if known, isn't theirs).
	 */
	public static CompoundTag led(MinecraftServer server, boolean east, String name) {
		ServerLevel there = Spared.level(server);
		String id = east ? SparedFolk.LORD : SparedFolk.HEAD;
		if (there == null || SparedFolk.dead(there, id)) {
			return new CompoundTag();
		}
		CompoundTag kept = SparedBook.person(there, id);
		kept = kept.isEmpty() ? from(there, id) : kept;
		if (kept.isEmpty()) {
			return new CompoundTag();
		}
		if (!name.isEmpty()) {
			return kept.getStringOr("name", "").equals(name) ? kept : new CompoundTag();
		}
		if (SparedBook.read(there).getBooleanOr(CAME + id, false)) {
			// (they've been, and they're dead now)
			return new CompoundTag();
		}
		SparedBook.write(there, book -> book.putBoolean(CAME + id, true));
		return kept;
	}

	/** Who from home has {@code who}'s place there, or empty when nobody was ever noted for it. */
	static CompoundTag from(ServerLevel there, String who) {
		return who.equals(SparedFolk.LORD) ? SparedBook.read(there).getCompoundOrEmpty(RULER) : who.equals(SparedFolk.HEAD) ? SparedBook.read(there).getCompoundOrEmpty(SMITH) : new CompoundTag();
	}
}
