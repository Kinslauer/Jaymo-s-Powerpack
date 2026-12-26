package com.jaymoskingdoms.sailing;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/** A block that can be used aboard a ship under way, when it is a piece of her and not a block of the world. */
public interface DeckUse {
	/** {@code player} uses {@code ship}'s piece {@code piece}, which is {@code state}. */
	void usedAboard(Ship ship, int piece, BlockState state, ServerPlayer player);
}
