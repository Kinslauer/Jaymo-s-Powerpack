package com.jaymospowers.rings;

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

/** One of the nine rings as an item ({@link WatchRings}): its bar and tooltip show the charge it carries. */
public final class WatchRingItem extends BaubleItem {
	public final WatchRing ring;

	WatchRingItem(Properties properties, WatchRing ring) {
		super(properties, Baubles.Kind.RING, List.of());
		this.ring = ring;
	}

	/** Never made or sold, so what it does shows only once it's studied or worn a while. */
	@Override
	public boolean found() {
		return true;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (WatchRings.refused(player, this.ring)) {
			if (player instanceof ServerPlayer server) {
				HeavyBlood.tell(server);
			}
			return InteractionResult.FAIL;
		}
		return super.use(level, player, hand);
	}

	@Override
	public boolean isBarVisible(ItemStack stack) {
		return WatchRings.charge(stack) < WatchRings.CAPACITY;
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		return Mth.ceil(13.0F * WatchRings.charge(stack) / WatchRings.CAPACITY);
	}

	@Override
	public int getBarColor(ItemStack stack) {
		return this.ring.color;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		super.appendHoverText(stack, context, display, builder, flag);
		if (Bonds.has(stack, WatchRings.SPARE)) {
			builder.accept(Component.translatable("tooltip.jaymospowers.watch_ring.spare").withStyle(ChatFormatting.DARK_GRAY));
			return;
		}
		if (!Bonds.hiddenInTooltip(stack)) {
			builder.accept(Component.translatable("tooltip.jaymospowers.watch_ring." + this.ring.id).withStyle(ChatFormatting.BLUE));
		}
		builder.accept(Component.translatable("tooltip.jaymospowers.watch_ring.charge", percent(stack)).withStyle(ChatFormatting.GRAY));
	}

	/** The charge in hundredths of a full ring, never 0 while there is any. */
	static int percent(ItemStack stack) {
		return Mth.ceil(100.0F * WatchRings.charge(stack) / WatchRings.CAPACITY);
	}
}
