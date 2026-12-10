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

/**
 * Seed Nanites: use one on a block to put nanites into it, or on water to put them into the whole pond (see SeedRules).
 * Anyone can put them in; only someone with nanites in them can then move what they're in.
 */
public class SeedNanitesItem extends Item {
	public SeedNanitesItem(final Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult useOn(final UseOnContext context) {
		final Player player = context.getPlayer();
		final Level level = context.getLevel();
		if (player == null) {
			return InteractionResult.PASS;
		}
		// into a Nanite Digger (crouching gets here: it fills it with as many as fit)
		if (level.getBlockEntity(context.getClickedPos()) instanceof com.jaymospowers.power.nanite.gadget.NaniteDiggerBlockEntity digger) {
			if (level instanceof net.minecraft.server.level.ServerLevel server) {
				digger.fill(server, player, context.getItemInHand(), context.getHand());
			}
			return InteractionResult.SUCCESS;
		}
		// aiming at water in front of the block (the bottom of a pond, say): that's the water, see use(). Not when you're
		// in the water yourself: then it's the block you're looking at (the water you're in isn't in front of anything)
		if (!player.isInWater()) {
			final BlockHitResult water = look(level, player, ClipContext.Fluid.SOURCE_ONLY);
			if (water.getType() == HitResult.Type.BLOCK && !water.getBlockPos().equals(context.getClickedPos())
				&& SeedRules.seedableWater(level.getBlockState(water.getBlockPos()))) {
				return InteractionResult.PASS;
			}
		}
		if (player instanceof ServerPlayer serverPlayer) {
			return SeedServer.seedBlock(serverPlayer, context.getClickedPos(), context.getClickedFace(), context.getItemInHand());
		}
		return SeedRules.seedableBlock(level, context.getClickedPos(), level.getBlockState(context.getClickedPos())) ? InteractionResult.SUCCESS
			: InteractionResult.PASS;
	}

	/** What you're looking at within reach, water too (past leaves your head is in: see SeedRules.aim). */
	private static BlockHitResult look(final Level level, final Player player, final ClipContext.Fluid fluid) {
		final net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
		return SeedRules.aim(level, player, eye, eye.add(player.getLookAngle().scale(player.blockInteractionRange())), fluid);
	}

	@Override
	public InteractionResult use(final Level level, final Player player, final InteractionHand hand) {
		final BlockHitResult hit = look(level, player, ClipContext.Fluid.SOURCE_ONLY);
		if (hit.getType() != HitResult.Type.BLOCK || !SeedRules.seedableWater(level.getBlockState(hit.getBlockPos()))) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer serverPlayer) {
			return SeedServer.seedWater(serverPlayer, hit.getBlockPos(), player.getItemInHand(hand));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(final ItemStack stack, final Item.TooltipContext context, final TooltipDisplay display, final Consumer<Component> builder,
		final TooltipFlag flag) {
		builder.accept(Txt.t("seed_nanites_item.use_on_a_block_one", "Use on a block (one each) or on water (one for the whole pond).").withStyle(ChatFormatting.GRAY));
		builder.accept(Txt.t("seed_nanites_item.with_nanites_in_you_you", "With nanites in you, you can then lift it, carry it, set it down, pour it or throw it.")
			.withStyle(ChatFormatting.GRAY));
	}
}
