package com.jaymospowers.baubles.rings;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.baubles.artifacts.ArtifactItem;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** One of the twenty rings of power as an item ({@link PowerRings}). */
public final class PowerRingItem extends ArtifactItem {
	public final PowerRing ring;

	PowerRingItem(Properties properties, PowerRing ring) {
		super(properties, ring.id, Baubles.Kind.RING, new Baubles.Kind[0], ring.bonuses());
		this.ring = ring;
	}

	/** A likeness of the one ring gives nothing. */
	@Override
	public List<Bonus> bonuses(ItemStack stack) {
		return Bonds.has(stack, PowerRings.SPARE) ? List.of() : super.bonuses(stack);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		if (Bonds.has(stack, PowerRings.SPARE)) {
			builder.accept(Component.translatable("tooltip.jaymospowers.sigil_wreath.spare").withStyle(ChatFormatting.DARK_GRAY));
			return;
		}
		super.appendHoverText(stack, context, display, builder, flag);
		if (!Bonds.hiddenInTooltip(stack)) {
			builder.accept(Component.translatable("tooltip.jaymospowers.power_ring.wakes").withStyle(ChatFormatting.GRAY));
		}
	}
}
