package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.Txt;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * A Nanite Tag: put it on a pet (or any creature) and you see it through walls for good, wherever it wanders (only you).
 * Crouch and right-click it with an empty hand to take the tag back.
 */
public class NaniteTagItem extends Item {
	public NaniteTagItem(final Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult interactLivingEntity(final ItemStack stack, final Player player, final LivingEntity target, final InteractionHand hand) {
		if (target instanceof Player) {
			player.sendOverlayMessage(Txt.t("nanite_tag_item.tags_are_for_creatures_a", "Tags are for creatures (a Tracker Dart works on players)"));
			return InteractionResult.FAIL;
		}
		if (Trackers.until(target, player.getUUID()) == Trackers.FOREVER) {
			player.sendOverlayMessage(Txt.t("nanite_tag_item.your_tags_already_on_it", "Your tag's already on it"));
			return InteractionResult.FAIL;
		}
		if (player.level() instanceof ServerLevel level) {
			Trackers.tag(level, target, player, Trackers.FOREVER);
			stack.consume(1, player);
			if (player instanceof net.minecraft.server.level.ServerPlayer tagger) {
				com.jaymospowers.power.nanite.server.NaniteDeeds.award(tagger, "tagged");
			}
			player.sendOverlayMessage(Txt.t("nanite_tag_item.tagged", "Tagged: you'll see this %s through walls", com.jaymospowers.core.Names.of(target)));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("nanite_tag_item.put_it_on_a_pet", "Put it on a pet (or any creature): you").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("nanite_tag_item.see_it_through_walls_for", "see it through walls for good (only you).").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("nanite_tag_item.crouch_and_right_click_it", "Crouch and right-click it with an empty").withStyle(ChatFormatting.DARK_GRAY));
		builder.accept(Txt.t("nanite_tag_item.hand_to_take_the_tag", "hand to take the tag back.").withStyle(ChatFormatting.DARK_GRAY));
	}
}
