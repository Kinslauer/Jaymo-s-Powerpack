package com.jaymospowers.wreaths;

import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** What one of the nine wreaths does for whoever wears it: its powers on the skill bar, and what it does by itself ({@link SigilWreaths} asks). */
interface WreathKit {
	/** One power being cast: who by, where, and how strong the wreath is for them ({@link SigilWreaths#strength}). */
	record Cast(ServerPlayer player, ServerLevel level, float strength) {
	}

	/** Its powers' names on the bar (Kingdoms' {@code spell/move_<name>.json}, which also has each one's wait). */
	List<String> moves();

	/** The charge {@code move} takes, before what the wearer's rank saves them. */
	int cost(String move);

	/** Does {@code move}; false if there was nothing for it to do, and then it costs nothing. */
	boolean cast(Cast cast, String move);

	/** The line for {@code move} with nothing to do. */
	default String idle(String move) {
		return "message.jaymospowers.sigil_wreath.no_target";
	}

	/** What the worn {@code wreath} does by itself, every {@link SigilWreaths#BEAT} ticks; {@code tick} is the server's. */
	default void passive(ServerPlayer player, ItemStack wreath, int tick) {
	}
}
