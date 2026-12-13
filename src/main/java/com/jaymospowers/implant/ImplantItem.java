package com.jaymospowers.implant;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * A brass implant as an item ({@link ImplantKind}). Used, it opens your fitting menu ({@link Fitting#openSelf}); used on
 * another player who holds still (downed, asleep, crawling, sneaking or sat), it opens theirs, with you fitting.
 */
public class ImplantItem extends Item {
	final ImplantKind kind;

	ImplantItem(Item.Properties properties, ImplantKind kind) {
		super(properties);
		this.kind = kind;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer server) {
			Fitting.openSelf(server);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
		if (!(target instanceof Player)) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer fitter && target instanceof ServerPlayer patient) {
			return Fitting.openOn(fitter, patient) ? InteractionResult.SUCCESS_SERVER : InteractionResult.FAIL;
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> builder,
		TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.jaymospowers.implant." + this.kind.key()).withStyle(ChatFormatting.GRAY));
		if (this.kind == ImplantKind.MORTAR || this.kind == ImplantKind.KEY) {
			builder.accept(Component.translatable("tooltip.jaymospowers.implant.arm_click").withStyle(ChatFormatting.GRAY));
		}
		builder.accept(Component.translatable("tooltip.jaymospowers.implant.slot", Component.translatable("implant.jaymospowers.place." + this.kind.place.name()
			.toLowerCase(java.util.Locale.ROOT)), this.kind.strain).withStyle(ChatFormatting.GOLD));
		Finish finish = Finish.byIndex(stack.getOrDefault(Implants.FINISH, 0));
		builder.accept(Component.translatable("tooltip.jaymospowers.implant.finish", finish.label()).withStyle(ChatFormatting.DARK_GRAY));
		builder.accept(Component.translatable("tooltip.jaymospowers.implant.fit").withStyle(ChatFormatting.DARK_GRAY));
	}
}
