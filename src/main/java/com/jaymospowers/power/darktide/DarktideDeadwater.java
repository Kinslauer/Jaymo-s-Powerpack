package com.jaymospowers.power.darktide;

import com.jaymospowers.core.CutStorm;
import com.jaymospowers.core.GodTier;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Training;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * <b>Deadwater</b>, Darktide's god-tier ultimate: for a Nightborn at the last rank, by night (Darktide has no ascension; the night is
 * when it is at its strongest). Black water lies over the ground all round and cuts whatever stands in it, and C, or the end of it, is the
 * Long Wave ({@link CutStorm}). A tap of Sneak + C is still Drown; holding C alone is still the Maelstrom.
 */
final class DarktideDeadwater {
	private static final String NIGHTBORN = "jaymoskingdoms_heritage_nightborn";

	static final GodTier.Move MOVE = GodTier.register(new GodTier.Move("deadwater", "power.jaymospowers.darktide.deadwater.name",
		DarktideDeadwater::born, player -> CutStorm.busy(player, CutStorm.Kind.WATER), CutStorm.Kind.WATER.edge, 0.0, 6.0,
		(player, at, first) -> CutStorm.open(player, at, first, CutStorm.Kind.WATER)));

	private DarktideDeadwater() {
	}

	private static boolean born(Player player) {
		return player.entityTags().contains(NIGHTBORN) && DarktidePower.mastered(player) && Mastery.rank(player) >= Training.RANKS
			&& DarktideFlow.night(player.level());
	}

	static boolean key(ServerPlayer player, boolean down) {
		return CutStorm.key(player, down, MOVE, () -> DarktideTide.drownKey(player, true));
	}
}
