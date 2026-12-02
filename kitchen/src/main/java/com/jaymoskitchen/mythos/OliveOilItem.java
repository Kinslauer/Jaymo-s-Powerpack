package com.jaymoskitchen.mythos;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import java.util.function.Consumer;

/**
 * Olive oil: marinates food (+{@link Mythos#OIL_MARINADE_HUNGER} hunger, +50% saturation)
 * and fuels lamps.
 *
 * <p>Right-click with a food in the off-hand to marinate it: the food gains extra
 * hunger and saturation. The oil is consumed per marination.
 */
public class OliveOilItem extends Item {

	public OliveOilItem(Properties properties) {
		super(properties);
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context,
			net.minecraft.world.item.component.TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.jaymoskitchen.olive_oil.marinate")
				.withStyle(ChatFormatting.GRAY));
		builder.accept(Component.translatable("tooltip.jaymoskitchen.olive_oil.lamp")
				.withStyle(ChatFormatting.GRAY));
		super.appendHoverText(stack, context, display, builder, flag);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		ItemStack offHand = player.getItemInHand(InteractionHand.OFF_HAND);

		// marinate: right-click with a food in the off-hand
		FoodProperties food = offHand.get(DataComponents.FOOD);
		if (food != null) {
			if (!level.isClientSide()) {
				// create enhanced food properties: +2 hunger, +50% saturation
				int newNutrition = food.nutrition() + Mythos.OIL_MARINADE_HUNGER;
				float newSaturation = food.saturation() * 1.5F;
				offHand.set(DataComponents.FOOD, new FoodProperties(newNutrition, newSaturation, food.canAlwaysEat()));
				held.shrink(1);
				level.playSound(null, player.getX(), player.getY(), player.getZ(),
						SoundEvents.BOTTLE_EMPTY, SoundSource.NEUTRAL, 0.5F, 1.2F);
			}
			return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
		}

		return super.use(level, player, hand);
	}
}
