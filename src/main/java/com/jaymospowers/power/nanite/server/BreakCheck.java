package com.jaymospowers.power.nanite.server;

import com.jaymospowers.combat.CombatStance;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * May this player's power break the block here, as if they broke it themselves? Spawn protection, adventure mode, and
 * whatever protects land on a server (claim mods listen for the game's own "a player is about to break a block" check).
 * Combat mode keeps a swing from digging; a power's own blow isn't a swing, so it doesn't count here.
 */
public final class BreakCheck {
	private BreakCheck() {
	}

	public static boolean mayBreak(final ServerPlayer player, final ServerLevel level, final BlockPos pos, final BlockState state) {
		return level.mayInteract(player, pos) && !player.blockActionRestricted(level, pos, player.gameMode())
			&& CombatStance.byPower(() -> PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, state, level.getBlockEntity(pos)));
	}
}
