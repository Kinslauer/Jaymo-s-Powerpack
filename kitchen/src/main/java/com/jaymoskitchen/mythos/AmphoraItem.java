package com.jaymoskitchen.mythos;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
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
 * An amphora: a painted clay jar that holds up to {@link Mythos#AMPHORA_SERVINGS} olives.
 *
 * <p>Right-click with olives to add one at a time (up to 4). When it holds 4, it is
 * sealed: it can no longer be filled, but it can be fired in a furnace to produce
 * olive oil. When broken, it keeps its contents (the number of olives it holds).
 */
public class AmphoraItem extends Item {

	public AmphoraItem(Properties properties) {
		super(properties);
	}

	/** How many olives this amphora holds (0 to {@link Mythos#AMPHORA_SERVINGS}). */
	public static int olives(ItemStack stack) {
		Integer count = stack.get(Mythos.OLIVES);
		return count == null ? 0 : Math.max(0, Math.min(Mythos.AMPHORA_SERVINGS, count));
	}

	/** Whether this amphora is sealed (holds the maximum olives). */
	public static boolean sealed(ItemStack stack) {
		return olives(stack) >= Mythos.AMPHORA_SERVINGS;
	}

	@Override
	public Component getName(ItemStack stack) {
		int count = olives(stack);
		if (count == 0) {
			return super.getName(stack);
		}
		return Component.translatable("item.jaymoskitchen.amphora.of", count)
			.withStyle(ChatFormatting.GRAY);
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context,
		net.minecraft.world.item.component.TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		int count = olives(stack);
		if (sealed(stack)) {
			builder.accept(Component.translatable("tooltip.jaymoskitchen.amphora.sealed").withStyle(ChatFormatting.GOLD));
		} else {
			builder.accept(Component.translatable("tooltip.jaymoskitchen.amphora.holds", count, Mythos.AMPHORA_SERVINGS)
				.withStyle(ChatFormatting.GRAY));
		}
		super.appendHoverText(stack, context, display, builder, flag);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		if (!sealed(held)) {
			ItemStack offHand = player.getItemInHand(InteractionHand.OFF_HAND);
			if (offHand.is(Mythos.OLIVE)) {
				if (!level.isClientSide()) {
					int current = olives(held);
					if (current < Mythos.AMPHORA_SERVINGS) {
						offHand.shrink(1);
						held.set(Mythos.OLIVES, current + 1);
						level.playSound(null, player.getX(), player.getY(), player.getZ(),
							SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 0.6F, 0.8F);
					} else {
						player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.amphora.full"));
					}
				}
				return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
			}
		}
		return super.use(level, player, hand);
	}

	@Override
	public InteractionResult useOn(net.minecraft.world.item.context.UseOnContext context) {
		return InteractionResult.PASS;
	}
}
