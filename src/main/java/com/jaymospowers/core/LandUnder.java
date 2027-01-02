package com.jaymospowers.core;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/**
 * The server never stops for the land under a flying player. The game reads the blocks a player is in on every tick and
 * every move, and where that chunk isn't made yet the read waits for it: a player at the edge of new land held the whole
 * server still for seconds at a time (over half of its time on a test flight into new land, the worst single wait 9.9 s).
 * Instead a player over land that isn't made doesn't tick until it is ({@code LandUnderTickMixin}), and a move onto such
 * land isn't taken ({@code LandUnderMoveMixin}): they stay at its edge for the server, while the land is made on the
 * worker threads. Their own game stops them at the same edge ({@code TerrainAhead}).
 * The game asks for the land round a player only as it takes a move of theirs, so someone sent a long way off within one
 * world, onto land that isn't made, is asked for here as they wait ({@link #ask}), or it would never come.
 */
public final class LandUnder {
	/** blocks round a player's box that are read with it (the game looks one block out for collisions) */
	private static final double MARGIN = 1.0;

	private LandUnder() {
	}

	/** every chunk that {@code box}, or one block round it, touches is made and loaded */
	public static boolean made(ServerLevel level, AABB box) {
		return Loaded.made(level, Mth.floor(box.minX - MARGIN), Mth.floor(box.minZ - MARGIN), Mth.floor(box.maxX + MARGIN), Mth.floor(box.maxZ + MARGIN));
	}

	/**
	 * Lets go of the block {@code player} was last standing on, if its land isn't there any more. The game keeps that place
	 * until their next step and {@code Entity.getOnPos} reads it, so a player carried a long way off held the whole server
	 * still for the land they had left (one stop of 119 s, as another mod asked what they stood on). Their next move finds
	 * the block under them again.
	 */
	public static void letGo(ServerPlayer player) {
		BlockPos on = player.mainSupportingBlockPos.orElse(null);
		if (on != null && !Loaded.made(player.level(), on.getX(), on.getZ())) {
			player.mainSupportingBlockPos = Optional.empty();
		}
	}

	/** Asks for the land round {@code player}, who waits for it, if the game still keeps the land where they were before. */
	public static void ask(ServerPlayer player) {
		if (!SectionPos.of(player).equals(player.getLastSectionPos())) {
			player.level().getChunkSource().move(player);
		}
	}

	/** {@code box} may go from {@code x, z} to {@code toX, toZ}: every chunk under it on the way is made */
	public static boolean mayMove(ServerPlayer player, AABB box, double x, double z, double toX, double toZ) {
		return player.isSpectator() || made(player.level(), box.expandTowards(toX - x, 0, toZ - z));
	}
}
