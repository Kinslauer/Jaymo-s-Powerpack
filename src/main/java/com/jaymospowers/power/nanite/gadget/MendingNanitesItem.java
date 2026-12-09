package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.Txt;
import java.util.function.Consumer;
import com.jaymospowers.power.nanite.NanoSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * A vial of Mending Nanites: hold it in one hand and something worn out in the other (a tool, a weapon, armor, an elytra,
 * a shield), and hold right-click: the nanites crawl over it and knit it back together. The vial runs dry as it goes.
 */
public class MendingNanitesItem extends Item {
	/** How much it mends each tick it's held (points of durability; the vial loses one use per tick). */
	public static final int POINTS = 5;
	/** Uses in a full vial: {@code USES * POINTS} points of mending, about one diamond tool's worth. */
	public static final int USES = 300;

	public MendingNanitesItem(final Properties properties) {
		super(properties);
	}

	/** Can these nanites mend that: something that wears out, and has? */
	public static boolean mendable(final ItemStack stack) {
		return !stack.isEmpty() && stack.isDamageableItem() && stack.isDamaged() && !(stack.getItem() instanceof MendingNanitesItem);
	}

	private static InteractionHand other(final InteractionHand hand) {
		return hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
	}

	@Override
	public InteractionResult use(final Level level, final Player player, final InteractionHand hand) {
		final ItemStack target = player.getItemInHand(other(hand));
		if (!mendable(target)) {
			if (!level.isClientSide()) {
				player.sendOverlayMessage((target.isEmpty() ? Txt.t("mending.hold_something", "Hold something to mend in your other hand")
					: target.isDamageableItem() && !target.is(this) ? Txt.t("mending.not_worn", "That isn't worn") : Txt.t("mending.cant_mend", "Nanites can't mend that")));
			}
			return InteractionResult.FAIL;
		}
		if (com.jaymospowers.core.ArmourWear.inCombat(player)) {
			// no mending in a fight, as with any repair (Andy's nanite pick H6, the armour rule)
			if (!level.isClientSide()) {
				player.sendOverlayMessage(Txt.t("mending.not_in_a_fight", "No mending in a fight"));
			}
			return InteractionResult.FAIL;
		}
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public int getUseDuration(final ItemStack stack, final LivingEntity user) {
		return 72000;
	}

	@Override
	public ItemUseAnimation getUseAnimation(final ItemStack stack) {
		return ItemUseAnimation.BRUSH;
	}

	@Override
	public void onUseTick(final Level level, final LivingEntity entity, final ItemStack stack, final int ticksRemaining) {
		if (!(entity instanceof Player player) || !(level instanceof ServerLevel)) {
			return;
		}
		final InteractionHand hand = player.getUsedItemHand();
		final ItemStack target = player.getItemInHand(other(hand));
		if (!mendable(target) || com.jaymospowers.core.ArmourWear.inCombat(player)) {
			player.stopUsingItem();
			return;
		}
		target.setDamageValue(target.getDamageValue() - Math.min(target.getDamageValue(), POINTS));
		final int age = this.getUseDuration(stack, entity) - ticksRemaining;
		if (age % 4 == 0) {
			level.playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), SoundEvents.AMETHYST_CLUSTER_STEP, SoundSource.PLAYERS, 0.5F,
				1.6F + level.getRandom().nextFloat() * 0.3F);
		}
		if (!target.isDamaged()) {
			// good as new
			level.playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.4F);
			level.playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), NanoSounds.GATHER, SoundSource.PLAYERS, 0.4F, 1.5F);
			player.stopUsingItem();
		}
		if (!player.getAbilities().instabuild) {
			stack.hurtAndBreak(1, player, hand);
		}
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("mending_nanites_item.hold_something_worn_in_your", "Hold something worn in your other hand").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("mending_nanites_item.and_hold_right_click_the", "and hold right-click: the nanites knit it").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("mending_nanites_item.back_together", "back together.").withStyle(ChatFormatting.GRAY));
	}
}
