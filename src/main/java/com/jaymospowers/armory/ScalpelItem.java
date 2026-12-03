package com.jaymospowers.armory;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * (Hunter's Road, patch 8, "T-D3") The injecting scalpel: a small blade with a hollow edge. Held in one hand with a brew (a
 * potion) in the other, a cut with it ({@link #interactLivingEntity}: use it on a creature) puts the whole brew into that
 * creature, and use in the air puts it into you. The bottle comes back empty. In the hand it is a short, quick blade.
 */
public class ScalpelItem extends Item {
	/** What the prick itself does (health points). */
	public static final float PRICK = 1.0F;

	public ScalpelItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
		return inject(player, target, hand);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		InteractionResult done = inject(player, player, hand);
		return done == InteractionResult.PASS ? super.use(level, player, hand) : done;
	}

	private static InteractionResult inject(Player player, LivingEntity target, InteractionHand hand) {
		ItemStack brew = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
		PotionContents contents = brew.get(DataComponents.POTION_CONTENTS);
		if (brew.isEmpty() || contents == null || !contents.hasEffects()) {
			return InteractionResult.PASS;
		}
		if (!(player.level() instanceof ServerLevel level)) {
			return InteractionResult.SUCCESS;
		}
		for (MobEffectInstance effect : contents.getAllEffects()) {
			target.addEffect(new MobEffectInstance(effect), player);
		}
		if (target != player) {
			target.hurtServer(level, level.damageSources().playerAttack(player), PRICK);
		}
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.BOTTLE_EMPTY, SoundSource.PLAYERS, 0.7F, 1.4F);
		if (!player.hasInfiniteMaterials()) {
			brew.shrink(1);
			ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
			if (brew.isEmpty()) {
				player.setItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, bottle);
			} else {
				player.getInventory().placeItemBackInInventory(bottle, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.jaymospowers.injecting_scalpel").withStyle(ChatFormatting.GRAY));
		super.appendHoverText(stack, context, display, builder, flag);
	}
}
