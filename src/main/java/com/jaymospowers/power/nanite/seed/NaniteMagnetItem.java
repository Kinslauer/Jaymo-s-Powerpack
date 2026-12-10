package com.jaymospowers.power.nanite.seed;

import com.jaymospowers.power.nanite.Txt;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** The Nanite Magnet: pulls Seed Nanites back out of a block, or out of a whole pond (see SeedMagnet). */
public class NaniteMagnetItem extends Item {
	public NaniteMagnetItem(final Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult useOn(final UseOnContext context) {
		final Player player = context.getPlayer();
		final Level level = context.getLevel();
		if (player == null) {
			return InteractionResult.PASS;
		}
		// aiming at water in front of the block (the bottom of a pond, say): that's the water, see use()
		final BlockHitResult water = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
		if (water.getType() == HitResult.Type.BLOCK && !water.getBlockPos().equals(context.getClickedPos())
			&& SeedRules.seedableWater(level.getBlockState(water.getBlockPos()))) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer serverPlayer) {
			return SeedMagnet.pullBlock(serverPlayer, context.getClickedPos(), context.getClickedFace(), context.getHand());
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public InteractionResult use(final Level level, final Player player, final InteractionHand hand) {
		final BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
		if (hit.getType() != HitResult.Type.BLOCK || !SeedRules.seedableWater(level.getBlockState(hit.getBlockPos()))) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer serverPlayer) {
			return SeedMagnet.pullWater(serverPlayer, hit.getBlockPos(), hand);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("nanite_magnet_item.use_on_a_block_or", "Use on a block or water with Seed Nanites in it").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("nanite_magnet_item.to_pull_them_back_out", "to pull them back out (a little of what").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("nanite_magnet_item.they_were_made_of_comes", "they were made of comes back with them).").withStyle(ChatFormatting.GRAY));
	}
}
