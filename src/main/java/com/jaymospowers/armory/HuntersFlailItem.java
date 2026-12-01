package com.jaymospowers.armory;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;

/**
 * (Hunter's Road, patch 8, "T-E6") The hunter's flail: a ball on a chain, whirled and slammed as Balkon's flail is ({@link Lash}:
 * hold use and the ball goes round, let go and it comes down), the chain and ball drawn by client/armory/LashRenderer (the held
 * model is ball-less on purpose). Its own is the <b>Heavy Impact</b> enchantment ({@link NamedArms#heavyImpact}).
 */
public final class HuntersFlailItem extends Item {
	public HuntersFlailItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		return Lash.use(level, player, hand, Lash.FLAIL);
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return Lash.useDuration();
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return Lash.useAnimation(Lash.FLAIL);
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remainingTime) {
		Lash.release(level, entity);
		return false;
	}
}
