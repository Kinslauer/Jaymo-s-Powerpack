package com.jaymoskingdoms.monsters.frost;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The frost anchor: a heavy melee weapon off the frost giant's chain (a slow, hard swing). Used, it is thrown
 * ({@link FrostAnchorThrown}): it leaves the hand and is the projectile, so there is only the one, and it is hauled back with
 * sneak and use (or use on it where it lies), or walked over to be picked up. Thrown from a height it lands harder.
 */
public class FrostAnchorItem extends Item {
	/** How soon (ticks) another throw is felt in the hand. */
	static final int COOLDOWN = 20;

	public FrostAnchorItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (player.isShiftKeyDown() && FrostGiants.haulBack(player)) {
			return InteractionResult.SUCCESS;
		}
		if (level instanceof ServerLevel server) {
			boolean keep = !player.hasInfiniteMaterials();
			FrostAnchorThrown thrown = new FrostAnchorThrown(server, player, stack.copyWithCount(1), keep);
			thrown.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, FrostAnchorThrown.THROW_SPEED, 0.6F);
			server.addFreshEntity(thrown);
			server.playSound(null, player.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.5F);
			player.getCooldowns().addCooldown(stack, COOLDOWN);
			if (keep) {
				stack.shrink(1);
			}
		}
		return InteractionResult.SUCCESS;
	}
}
