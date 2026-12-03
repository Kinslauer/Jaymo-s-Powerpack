package com.jaymospowers.armory;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * The cyclebow's cartridge ({@link Cyclebow}): a clip of three bolts in a set order. Use it to put one bolt in (the stack of bolts in
 * the other hand first, else the first in your pack), so the order is yours to choose; sneak and use to take them all out again.
 * Held in the off hand, a full cartridge loads an empty cyclebow all at once ({@link CyclebowItem}).
 */
public class CartridgeItem extends Item {
	public CartridgeItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack cartridge = player.getItemInHand(hand);
		Cyclebow.Clip clip = Cyclebow.clip(cartridge);
		if (player.isShiftKeyDown()) {
			if (clip.bolts().isEmpty()) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel) {
				for (ItemStackTemplate bolt : clip.bolts()) {
					Cyclebow.giveBack(player, bolt.create());
				}
				cartridge.set(Cyclebow.CLIP, Cyclebow.Clip.EMPTY);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_START.value(), SoundSource.PLAYERS, 0.8F, 1.2F);
			}
			return InteractionResult.SUCCESS;
		}
		ItemStack source = Cyclebow.findBolts(player, player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND));
		if (clip.full() || source.isEmpty()) {
			if (player instanceof ServerPlayer server) {
				server.sendOverlayMessage(Component.translatable(clip.full() ? "message.jaymospowers.cyclebow.cartridge_full"
					: "message.jaymospowers.cyclebow.no_bolts").withStyle(ChatFormatting.GRAY));
			}
			return InteractionResult.FAIL;
		}
		if (level instanceof ServerLevel) {
			ItemStackTemplate bolt = Cyclebow.template(source);
			source.shrink(1);
			cartridge.set(Cyclebow.CLIP, new Cyclebow.Clip(Cyclebow.plus(clip.bolts(), bolt)));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS, 0.8F,
				0.9F + 0.15F * clip.bolts().size());
			player.getCooldowns().addCooldown(cartridge, Cyclebow.FILL_TICKS);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		List<ItemStackTemplate> bolts = Cyclebow.clip(stack).bolts();
		builder.accept(Component.translatable("tooltip.jaymospowers.cyclebow.cartridge", bolts.size(), Cyclebow.CHAMBERS).withStyle(ChatFormatting.GRAY));
		Cyclebow.describe(bolts, builder);
		super.appendHoverText(stack, context, display, builder, flag);
	}
}
