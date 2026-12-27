package com.jaymospowers.power.web;

import com.jaymospowers.core.CutStorm;
import com.jaymospowers.core.GodTier;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Training;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * <b>Red Harvest</b>, the red symbiote's god-tier ultimate (Andy: "give a variation to the red symbiote with tendril swipes"): for a host
 * of any blood, at the last rank, whose red symbiote is awake. Its flesh goes out through the ground and tendrils come up out of it at
 * whatever stands there; C, or the end of it, is the Reaping ({@link CutStorm}). A tap of Sneak + C is still the Web Blossom.
 */
final class WebRedHarvest {
	static final GodTier.Move MOVE = GodTier.register(new GodTier.Move("red_harvest", "power.jaymospowers.web.red_harvest.name",
		WebRedHarvest::host, player -> CutStorm.busy(player, CutStorm.Kind.FLESH), CutStorm.Kind.FLESH.edge, 0.0, 6.0,
		(player, at, first) -> CutStorm.open(player, at, first, CutStorm.Kind.FLESH)));

	private WebRedHarvest() {
	}

	private static boolean host(Player player) {
		return WebSymbiote.isBonded(player) && WebSymbioteStrains.of(player) == WebSymbioteStrain.RED && !WebSymbioteBond.dormant(player)
			&& WebPower.mastered(player) && Mastery.rank(player) >= Training.RANKS;
	}

	static boolean key(ServerPlayer player, boolean down) {
		return CutStorm.key(player, down, MOVE, () -> {
			if (WebPower.mastered(player)) {
				WebBlossom.use(player);
			}
		});
	}
}
