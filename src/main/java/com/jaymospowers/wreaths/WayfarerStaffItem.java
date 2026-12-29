package com.jaymospowers.wreaths;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * The Wayfarer's Conduit Staff: Indigo Mercy's air and aid powers in a staff you hold.
 * <ul>
 * <li><b>Use</b>: Blink along your look (up to 24 blocks where you fit).</li>
 * <li><b>Sneak + Use</b>: Solace (mends the friend you aim at, or yourself).</li>
 * <li><b>Use on a creature</b>: Exchange (swaps places with them; great ones stand).</li>
 * </ul>
 * Draws from its own starlight charge ({@link #CAPACITY}, refilled by any lit beacon, wreath beacon or Citadel Core), or
 * at half cost from a worn Indigo Mercy wreath.
 */
public final class WayfarerStaffItem extends Item {
	public static final int CAPACITY = 400;
	static final int BLINK_COST = 16, SOLACE_COST = 24, EXCHANGE_COST = 24;
	static final int COOLDOWN_TICKS = 16;
	private static final String CHARGE = "jaymos_staff_charge";

	WayfarerStaffItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!(player instanceof ServerPlayer sp)) {
			return InteractionResult.SUCCESS;
		}
		boolean solace = sp.isShiftKeyDown();
		int cost = solace ? SOLACE_COST : BLINK_COST;
		if (!canPay(sp, stack, cost)) {
			sp.sendOverlayMessage(Component.translatable("message.jaymospowers.wayfarer_staff.low").withStyle(ChatFormatting.GRAY));
			return InteractionResult.FAIL;
		}
		float strength = staffStrength(sp);
		boolean ok = solace ? MercyWreath.solaceFor(sp, strength) : MercyWreath.blinkFor(sp, strength);
		if (!ok) {
			sp.sendOverlayMessage(Component.translatable(solace ? "message.jaymospowers.sigil_wreath.no_need" : "message.jaymospowers.sigil_wreath.no_room")
				.withStyle(ChatFormatting.GRAY));
			return InteractionResult.FAIL;
		}
		pay(sp, stack, cost);
		sp.getCooldowns().addCooldown(stack, COOLDOWN_TICKS);
		return InteractionResult.SUCCESS;
	}

	@Override
	public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
		if (!(player instanceof ServerPlayer sp)) {
			return InteractionResult.SUCCESS;
		}
		if (sp.getCooldowns().isOnCooldown(stack)) {
			return InteractionResult.PASS;
		}
		if (!canPay(sp, stack, EXCHANGE_COST)) {
			sp.sendOverlayMessage(Component.translatable("message.jaymospowers.wayfarer_staff.low").withStyle(ChatFormatting.GRAY));
			return InteractionResult.FAIL;
		}
		if (!MercyWreath.exchangeWith(sp, target)) {
			return InteractionResult.FAIL;
		}
		pay(sp, stack, EXCHANGE_COST);
		sp.getCooldowns().addCooldown(stack, COOLDOWN_TICKS);
		return InteractionResult.SUCCESS;
	}

	private static float staffStrength(ServerPlayer player) {
		return SigilWreaths.working(player) == SigilWreath.MERCY ? SigilWreaths.strength(player) : SigilWreaths.share(player);
	}

	private static boolean canPay(ServerPlayer player, ItemStack staff, int cost) {
		if (player.isCreative()) {
			return true;
		}
		ItemStack mercy = SigilWreaths.worn(player, SigilWreath.MERCY);
		if (!mercy.isEmpty()) {
			int half = Math.max(1, SigilWreaths.price(player, SigilWreath.MERCY, cost / 2));
			if (SigilWreaths.charge(mercy) >= half) {
				return true;
			}
		}
		return charge(staff) >= cost;
	}

	private static void pay(ServerPlayer player, ItemStack staff, int cost) {
		if (player.isCreative()) {
			return;
		}
		ItemStack mercy = SigilWreaths.worn(player, SigilWreath.MERCY);
		if (!mercy.isEmpty()) {
			int half = Math.max(1, SigilWreaths.price(player, SigilWreath.MERCY, cost / 2));
			if (SigilWreaths.charge(mercy) >= half) {
				SigilWreaths.addCharge(mercy, -half);
				return;
			}
		}
		addCharge(staff, -cost);
	}

	public static int charge(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? CAPACITY : Mth.clamp(data.copyTag().getIntOr(CHARGE, CAPACITY), 0, CAPACITY);
	}

	public static void addCharge(ItemStack stack, int delta) {
		int was = charge(stack), now = Mth.clamp(was + delta, 0, CAPACITY);
		if (now != was) {
			CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(CHARGE, now));
		}
	}

	@Override
	public boolean isBarVisible(ItemStack stack) {
		return charge(stack) < CAPACITY;
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		return Mth.ceil(13.0F * charge(stack) / CAPACITY);
	}

	@Override
	public int getBarColor(ItemStack stack) {
		return SigilWreath.MERCY.color;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		super.appendHoverText(stack, context, display, builder, flag);
		builder.accept(Component.translatable("tooltip.jaymospowers.wayfarer_staff.use").withStyle(ChatFormatting.BLUE));
		builder.accept(Component.translatable("tooltip.jaymospowers.wayfarer_staff.refill").withStyle(ChatFormatting.GRAY));
		int pct = Mth.ceil(100.0F * charge(stack) / CAPACITY);
		builder.accept(Component.translatable("tooltip.jaymospowers.sigil_wreath.charge", pct).withStyle(ChatFormatting.GRAY));
	}
}
