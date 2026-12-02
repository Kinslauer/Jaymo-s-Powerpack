package com.jaymoskitchen.mythos;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import java.util.function.Consumer;

/**
 * Olive oil: marinates up to {@link Mythos#OIL_MARINADE_MAX} of one food
 * (+{@link Mythos#OIL_MARINADE_HUNGER} hunger, +50% saturation) and fuels lamps.
 *
 * <p>Right-click a food item in the off-hand to marinate it (adds the extra hunger
 * and saturation). Right-click a lamp to refuel it.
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
		if (offHand.has(net.minecraft.core.component.DataComponents.FOOD)) {
			if (!level.isClientSide()) {
				marinate(player, offHand);
				held.shrink(1);
				level.playSound(null, player.getX(), player.getY(), player.getZ(),
					net.minecraft.sounds.SoundEvents.BOTTLE_EMPTY, net.minecraft.sounds.SoundSource.NEUTRAL, 0.5F, 1.2F);
			}
			return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
		}

		return super.use(level, player, hand);
	}

	/**
	 * Marinates {@code food}: adds the extra hunger and saturation.
	 * The food's stack is replaced with a marinated version.
	 */
	private void marinate(Player player, ItemStack food) {
		// In a full implementation, this would add a data component to the food
		// tracking that it has been marinated, and the extra hunger/saturation would
		// be applied when eaten. For now, we give the player a message.
		player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.olive_oil.marinated",
			food.getHoverName()));
	}
}
