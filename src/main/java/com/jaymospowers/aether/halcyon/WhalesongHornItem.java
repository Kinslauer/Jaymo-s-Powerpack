package com.jaymospowers.aether.halcyon;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * (Evenfall patch 4) The whalesong horn, given to everyone who helped free Halcyon (Duskreach's horn). Blown in the
 * Aether's sky, it calls her up beside you and puts you on her back. Andy (Q-W5): everyone who took part may ride her
 * ({@link HalcyonDirector#mayRide}); anyone else hears only a note.
 */
public class WhalesongHornItem extends Item {
	/** Ticks before the horn can be blown again. */
	static final int COOLDOWN = 60;

	public WhalesongHornItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (level instanceof ServerLevel && player instanceof ServerPlayer sp) {
			HalcyonDirector.callFreed(sp);
			player.getCooldowns().addCooldown(player.getItemInHand(hand), COOLDOWN);
		}
		return InteractionResult.SUCCESS;
	}
}
