package com.jaymoskingdoms.seas;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** The anchor in hand ({@link BosunAnchor}): hold use to swing it back, let go to throw it out on its chain. */
public final class BosunAnchorItem extends Item {
	/** Held this long (ticks) before it can be thrown. */
	static final int DRAW = 16;

	public BosunAnchorItem(Properties properties) {
		super(properties);
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return ItemUseAnimation.TRIDENT;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return APPROXIMATELY_INFINITE_USE_DURATION;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		// (too heavy to throw from the off hand)
		if (hand != InteractionHand.MAIN_HAND || BosunAnchor.out(player.getItemInHand(hand))) {
			return InteractionResult.PASS;
		}
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int remainingTime) {
		return this.getUseDuration(stack, user) - remainingTime >= DRAW && BosunAnchor.cast(user, user.getXRot(), user.getYRot());
	}

	/** One whose throw was cut short (its holder left, it changed hands) is whole again. */
	@Override
	public void inventoryTick(ItemStack stack, ServerLevel level, Entity holder, @Nullable EquipmentSlot slot) {
		if (BosunAnchor.out(stack) && !(slot == EquipmentSlot.MAINHAND && holder instanceof LivingEntity who && BosunAnchor.hasOut(who))) {
			BosunAnchor.home(stack);
		}
	}
}
