package com.jaymospowers.power.xenoform;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.BaubleItem;
import com.jaymospowers.baubles.Baubles;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * The Xeno-Band: a wrist bauble of alien metal found in a broken {@link FallenStarBlock fallen star}. Wear it in the
 * wrist bauble slot (or right-click it on) to wield Xenoform. It stays on until it is mastered, or the star smith takes
 * it off ({@link XenoBands#stuck}). Someone without a power gets all of
 * it; someone with another power wears it at half charge without Ultimates, and gets their own power back when it comes off.
 */
public final class XenoBandItem extends BaubleItem {
	public static Item BAND;
	/** The rival band: the only other band in the world, dark red, worn by the band hunter. */
	public static Item RIVAL;
	/** The aliens a fresh rival band holds, darkened. */
	public static final List<String> RIVAL_ALIENS = List.of("gyre", "cortex", "locust", "croaker");

	/** Whether this is the rival band. */
	public final boolean rival;

	private XenoBandItem(Properties properties, boolean rival) {
		super(properties, Baubles.Kind.WRIST, List.of());
		this.rival = rival;
	}

	static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("xeno_band"));
		BAND = Registry.register(BuiltInRegistries.ITEM, key, new XenoBandItem(new Properties().setId(key).stacksTo(1).rarity(Rarity.EPIC).fireResistant()
			.component(DataComponents.LORE, new ItemLore(List.of(
				Component.translatable("item.jaymospowers.xeno_band.lore").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)))), false));
		ResourceKey<Item> rivalKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id("rival_band"));
		RIVAL = Registry.register(BuiltInRegistries.ITEM, rivalKey, new XenoBandItem(new Properties().setId(rivalKey).stacksTo(1).rarity(Rarity.EPIC).fireResistant()
			.component(DataComponents.LORE, new ItemLore(List.of(
				Component.translatable("item.jaymospowers.rival_band.lore").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC)))), true));
	}

	/** Whether {@code stack} is either band. */
	public static boolean isBand(ItemStack stack) {
		return stack.is(BAND) || stack.is(RIVAL);
	}

	/** An alien wrist device works as soon as it sits on the wrist; no rest or bond slot is needed. */
	@Override
	public boolean needsBond() {
		return false;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer server && isBand(Baubles.at(server, Baubles.WRIST_SLOT))) {
			server.sendOverlayMessage(Component.translatable("message.jaymospowers.xenoform.band_already").withStyle(ChatFormatting.GRAY));
			return InteractionResult.FAIL;
		}
		return super.use(level, player, hand);
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		super.appendHoverText(stack, context, display, builder, flag);
		builder.accept(Component.translatable("item.jaymospowers.xeno_band.stays").withStyle(ChatFormatting.GRAY));
		List<String> aliens = XenoBands.aliensOf(stack);
		if (!aliens.isEmpty()) {
			builder.accept(Component.translatable("item.jaymospowers.xeno_band.aliens", aliens.size())
				.withStyle(this.rival ? ChatFormatting.DARK_RED : ChatFormatting.GREEN));
		}
		BandUpgrades.Upgrades upgrades = XenoBands.upgradesOf(stack);
		if (upgrades != null && upgrades.reforged()) {
			builder.accept(Component.translatable("item.jaymospowers.xeno_band.reforged").withStyle(ChatFormatting.AQUA));
		}
	}
}
