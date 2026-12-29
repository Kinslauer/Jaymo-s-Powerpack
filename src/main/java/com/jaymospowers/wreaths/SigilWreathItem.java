package com.jaymospowers.wreaths;

import com.jaymospowers.baubles.BaubleItem;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.core.HeavyBlood;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/** One of the nine wreaths as an item ({@link SigilWreaths}): its bar and tooltip show the charge it carries. */
public final class SigilWreathItem extends BaubleItem {
	public final SigilWreath wreath;

	SigilWreathItem(Properties properties, SigilWreath wreath) {
		super(properties, Baubles.Kind.AMULET, List.of());
		this.wreath = wreath;
	}

	/** Never made or sold, so what it does shows only once it's studied or worn a while. */
	@Override
	public boolean found() {
		return true;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (SigilWreaths.refused(player, this.wreath)) {
			if (player instanceof ServerPlayer server) {
				if (this.wreath == SigilWreath.DAWN) {
					server.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.not_yet", player.getItemInHand(hand).getHoverName()).withColor(this.wreath.color));
				} else {
					HeavyBlood.tell(server);
				}
			}
			return InteractionResult.FAIL;
		}
		return super.use(level, player, hand);
	}

	@Override
	public boolean isBarVisible(ItemStack stack) {
		return SigilWreaths.charge(stack) < SigilWreaths.CAPACITY;
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		return Mth.ceil(13.0F * SigilWreaths.charge(stack) / SigilWreaths.CAPACITY);
	}

	@Override
	public int getBarColor(ItemStack stack) {
		return this.wreath.color;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		super.appendHoverText(stack, context, display, builder, flag);
		if (Bonds.has(stack, SigilWreaths.SPARE)) {
			builder.accept(Component.translatable("tooltip.jaymospowers.sigil_wreath.spare").withStyle(ChatFormatting.DARK_GRAY));
			return;
		}
		if (!Bonds.hiddenInTooltip(stack)) {
			builder.accept(Component.translatable("tooltip.jaymospowers.sigil_wreath." + this.wreath.id).withStyle(ChatFormatting.BLUE));
			builder.accept(Component.translatable("tooltip.jaymospowers.sigil_wreath.breath").withStyle(ChatFormatting.BLUE));
			builder.accept(Component.translatable("tooltip.jaymospowers.sigil_wreath.suit").withStyle(ChatFormatting.BLUE));
			builder.accept(Component.translatable("tooltip.jaymospowers.sigil_wreath.flight").withStyle(ChatFormatting.BLUE));
		}
		builder.accept(Component.translatable("tooltip.jaymospowers.sigil_wreath.charge", percent(stack)).withStyle(ChatFormatting.GRAY));
		builder.accept(Component.translatable("tooltip.jaymospowers.sigil_wreath.hand_over").withStyle(ChatFormatting.DARK_GRAY));
		Player looking = Bonds.viewer.get();
		if (looking != null && Bonds.bonded(looking, stack)) {
			builder.accept(Component.translatable(WreathRanks.name(looking, this.wreath)).withStyle(ChatFormatting.GRAY));
		}
	}

	/** The charge in hundredths of a full wreath, never 0 while there is any. */
	static int percent(ItemStack stack) {
		return Mth.ceil(100.0F * SigilWreaths.charge(stack) / SigilWreaths.CAPACITY);
	}
}
