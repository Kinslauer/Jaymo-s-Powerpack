package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.Txt;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * The Nanite Brush: with a dye in your other hand, hold right-click on wool, carpet, concrete, terracotta, glass or a
 * candle, and the nanites repaint it in that color, a three-by-three patch at a time (see NanitePaint). A dye paints a
 * patch; the brush wears a little with each one.
 */
public class NaniteBrushItem extends Item {
	/** How long a patch takes to paint (ticks of brushing). */
	public static final int PATCH = 10;

	public NaniteBrushItem(final Properties properties) {
		super(properties);
	}

	/** The dye in the hand that isn't holding the brush (null if none). */
	public static @Nullable DyeColor dye(final LivingEntity user, final InteractionHand brushHand) {
		final ItemStack other = user.getItemInHand(brushHand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
		return other.get(DataComponents.DYE);
	}

	@Override
	public InteractionResult useOn(final UseOnContext context) {
		final Player player = context.getPlayer();
		if (player == null) {
			return InteractionResult.PASS;
		}
		if (!NanitePaint.paintable(context.getLevel().getBlockState(context.getClickedPos()))) {
			if (!context.getLevel().isClientSide()) {
				player.sendOverlayMessage(Txt.t("nanite_brush_item.nanite_paint_takes_on_wool", "Nanite Paint takes on wool, carpet, concrete, terracotta, glass and candles"));
			}
			return InteractionResult.FAIL;
		}
		if (dye(player, context.getHand()) == null) {
			if (!context.getLevel().isClientSide()) {
				player.sendOverlayMessage(Txt.t("nanite_brush_item.hold_a_dye_in_your", "Hold a dye in your other hand"));
			}
			return InteractionResult.FAIL;
		}
		player.startUsingItem(context.getHand());
		return InteractionResult.CONSUME;
	}

	@Override
	public ItemUseAnimation getUseAnimation(final ItemStack stack) {
		return ItemUseAnimation.BRUSH;
	}

	@Override
	public int getUseDuration(final ItemStack stack, final LivingEntity user) {
		return 72000;
	}

	/** Every so often while brushing: the patch you're brushing takes the dye's color. */
	@Override
	public void onUseTick(final Level level, final LivingEntity user, final ItemStack stack, final int remaining) {
		final int used = this.getUseDuration(stack, user) - remaining;
		if (used <= 0 || used % PATCH != 0 || !(user instanceof Player player) || !(level instanceof ServerLevel server)) {
			return;
		}
		final InteractionHand hand = player.getUsedItemHand();
		final DyeColor dye = dye(player, hand);
		final HitResult hit = player.pick(player.blockInteractionRange(), 0.0F, false);
		if (dye == null || !(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) {
			player.stopUsingItem();
			return;
		}
		final int painted = NanitePaint.paint(server, block.getBlockPos(), block.getDirection(), dye, pos -> level.mayInteract(player, pos));
		if (painted <= 0) {
			return;
		}
		server.playSound(null, block.getBlockPos(), SoundEvents.DYE_USE, SoundSource.BLOCKS, 0.8F, 1.1F + level.getRandom().nextFloat() * 0.2F);
		server.playSound(null, block.getBlockPos(), SoundEvents.BRUSH_GENERIC, SoundSource.PLAYERS, 0.6F, 1.3F);
		if (!player.getAbilities().instabuild) {
			player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND).shrink(1);
			stack.hurtAndBreak(1, player, hand);
		}
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("nanite_brush_item.with_a_dye_in_your", "With a dye in your other hand, hold").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("nanite_brush_item.right_click_on_wool_carpet", "right-click on wool, carpet, concrete,").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("nanite_brush_item.terracotta_glass_or_candles_they", "terracotta, glass or candles: they take").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("nanite_brush_item.its_color_3_by_3", "its color, 3 by 3 at a time (a dye each).").withStyle(ChatFormatting.GRAY));
	}
}
