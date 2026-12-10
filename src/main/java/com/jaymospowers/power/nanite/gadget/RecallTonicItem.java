package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.Txt;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/**
 * A Recall Tonic: drink it and stand still while the nanites take you apart, and they put you back together at your
 * bed (or wherever you'd wake up after dying). One use. Moving stops it (and keeps the tonic).
 */
public class RecallTonicItem extends Item {
	/** Where each player started drinking (moving away from it stops them). */
	private static final Map<UUID, Vec3> STARTED = new HashMap<>();

	public RecallTonicItem(final Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(final Level level, final Player player, final InteractionHand hand) {
		STARTED.put(player.getUUID(), player.position());
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public ItemUseAnimation getUseAnimation(final ItemStack stack) {
		return ItemUseAnimation.DRINK;
	}

	@Override
	public int getUseDuration(final ItemStack stack, final LivingEntity user) {
		return Recall.TONIC;
	}

	/** Moved: it stops (the tonic is kept). */
	@Override
	public void onUseTick(final Level level, final LivingEntity user, final ItemStack stack, final int remaining) {
		if (level.isClientSide() || !(user instanceof ServerPlayer player)) {
			return;
		}
		final Vec3 start = STARTED.get(player.getUUID());
		if (start == null) {
			STARTED.put(player.getUUID(), player.position());
			return;
		}
		final Vec3 moved = player.position().subtract(start);
		if (moved.horizontalDistance() > 0.35 || Math.abs(moved.y) > 0.6) {
			player.stopUsingItem();
			player.sendOverlayMessage(Txt.t("recall_tonic_item.stand_still_while_the_nanites", "Stand still while the nanites take you home"));
		}
	}

	@Override
	public ItemStack finishUsingItem(final ItemStack stack, final Level level, final LivingEntity user) {
		if (!(user instanceof ServerPlayer player)) {
			return stack;
		}
		STARTED.remove(player.getUUID());
		final TeleportTransition home = player.findRespawnPositionAndUseSpawnBlock(false, TeleportTransition.DO_NOTHING);
		Recall.move(player, home.newLevel(), home.position(), home.yRot(), home.xRot());
		player.sendOverlayMessage(Txt.t("recall_tonic_item.the_nanites_put_you_back", "The nanites put you back together at home"));
		if (player.getAbilities().instabuild) {
			return stack;
		}
		stack.shrink(1);
		final ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
		if (stack.isEmpty()) {
			return bottle;
		}
		player.getInventory().placeItemBackInInventory(bottle, net.minecraft.util.Prediction.SERVER_ONLY);
		return stack;
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("recall_tonic_item.drink_it_and_stand_still", "Drink it and stand still: the nanites take").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("recall_tonic_item.you_home_to_your_bed", "you home to your bed (one use).").withStyle(ChatFormatting.GRAY));
	}
}
