package com.jaymospowers.soulslike;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * A Blood Vial (Soulslike Weaponry's, after Bloodborne's): drunk at once, it heals {@link #HEAL} and gives a short
 * regeneration; the empty Glass Vial is kept. Not drunk at full health.
 */
public class BloodVial extends Item {
	/** What it heals (half hearts), and its regeneration (ticks, level from 0), as the old mod's defaults. */
	static final float HEAL = 5.0F;
	static final int REGEN_TICKS = 40, REGEN_LEVEL = 0;

	public BloodVial(Item.Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (player.getHealth() >= player.getMaxHealth()) {
			return InteractionResult.FAIL;
		}
		if (!level.isClientSide()) {
			player.heal(HEAL);
			player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, REGEN_TICKS, REGEN_LEVEL));
			if (!player.isCreative()) {
				player.awardStat(Stats.ITEM_USED.get(this));
				stack.shrink(1);
				ItemStack vial = new ItemStack(Soulslike.GLASS_VIAL);
				if (!player.getInventory().add(vial)) {
					player.drop(vial, false, net.minecraft.util.Prediction.SERVER_ONLY);
				}
			}
			level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS, 1.0F, 1.0F);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.jaymospowers.blood_vial.hint").withStyle(ChatFormatting.GRAY));
	}
}
