package com.jaymospowers.soulslike;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * The moonlight swords (their ModdedSword with ShootSmallMoonlight or ShootMoonlight): a swing looses a small blade of
 * moonlight (with its own cooldown), or a held swing let go looses the great blades, a few degrees apart. Each costs mana
 * ({@link SoulsMagic}). The Bluemoon Greatsword must first gather essence by striking (its look brightens when it's full),
 * and a loosing spends it.
 */
public class MoonlightSword extends Item {
	/** A small blade loosed on a swing: its damage, speed (blocks a tick), cooldown (ticks) and mana. */
	public record Swing(float damage, float speed, int cooldown, float mana) {
	}

	/** Great blades loosed on letting go of a held swing: how many, their damage, speed and mana, and the essence it needs. */
	public record Charge(int blades, float damage, float speed, float mana, int essence) {
	}

	/** How long the swing must be held to loose (ticks), as the old mod's. */
	static final int CHARGE_TICKS = 10;
	/** How long it can be held. */
	static final int HOLD = 72000;
	/** The wear on the blade for a loosing, and for a strike with a swing shot. */
	static final int CHARGE_WEAR = 3, SWING_WEAR = 1;
	/** The degrees between the great blades. */
	static final float SPREAD = 5.0F;
	/** The cooldown in creative (ticks). */
	static final int CREATIVE_COOLDOWN = 5;

	private final @Nullable Swing swing;
	private final @Nullable Charge charge;

	public MoonlightSword(Properties properties, @Nullable Swing swing, @Nullable Charge charge) {
		super(properties);
		this.swing = swing;
		this.charge = charge;
	}

	/** A swing (at something or at the air): looses the small blade, if this sword has one and it's ready. */
	public void swung(ServerPlayer player, ItemStack stack) {
		if (this.swing == null || player.getCooldowns().isOnCooldown(stack) || !SoulsMagic.canPay(player, this.swing.mana())) {
			return;
		}
		if (SoulsMagic.pay(player, this.swing.mana())
			&& SoulsMagic.shoot(player, "moonlight_small", this.swing.damage(), 0.0F, this.swing.speed())) {
			player.getCooldowns().addCooldown(stack, player.isCreative() ? CREATIVE_COOLDOWN : this.swing.cooldown());
		}
	}

	@Override
	public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
		super.postHurtEnemy(stack, target, attacker);
		if (this.swing != null) {
			stack.hurtAndBreak(SWING_WEAR, attacker, EquipmentSlot.MAINHAND);
		}
		if (this.charge != null && this.charge.essence() > 0) {
			Essence.add(stack, 1, this.charge.essence());
		}
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (this.charge == null || this.charge.essence() > 0 && Essence.of(stack) < this.charge.essence()) {
			return InteractionResult.PASS;
		}
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return this.charge != null ? ItemUseAnimation.TRIDENT : super.getUseAnimation(stack);
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return this.charge != null ? HOLD : super.getUseDuration(stack, user);
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int remainingUseTicks) {
		if (this.charge == null || !(user instanceof ServerPlayer player) || this.getUseDuration(stack, user) - remainingUseTicks < CHARGE_TICKS) {
			return false;
		}
		if (!SoulsMagic.pay(player, this.charge.mana())) {
			return false;
		}
		for (int i = 0; i < this.charge.blades(); i++) {
			// the first straight on, then one to each side by turns
			int pair = (i + 1) / 2;
			float yaw = i == 0 ? 0.0F : (i % 2 == 1 ? -pair : pair) * SPREAD;
			SoulsMagic.shoot(player, "moonlight", this.charge.damage(), yaw, this.charge.speed());
		}
		stack.hurtAndBreak(CHARGE_WEAR, player, player.getUsedItemHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
		if (this.charge.essence() > 0) {
			Essence.spend(stack);
		}
		return true;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder,
		TooltipFlag flag) {
		if (this.swing != null) {
			builder.accept(Component.translatable("tooltip.jaymospowers.soulslike.moonlight_swing", fmt(this.swing.mana())).withStyle(ChatFormatting.AQUA));
		}
		if (this.charge != null) {
			builder.accept(Component.translatable("tooltip.jaymospowers.soulslike.moonlight_charge", this.charge.blades(), fmt(this.charge.mana()))
				.withStyle(ChatFormatting.AQUA));
			if (this.charge.essence() > 0) {
				builder.accept(Component.translatable("tooltip.jaymospowers.soulslike.essence", Essence.of(stack), this.charge.essence())
					.withStyle(ChatFormatting.GRAY));
			}
		}
		SoulsLore.lore(this, builder);
	}

	static String fmt(float mana) {
		return mana == Math.round(mana) ? Integer.toString(Math.round(mana)) : Float.toString(mana);
	}
}
