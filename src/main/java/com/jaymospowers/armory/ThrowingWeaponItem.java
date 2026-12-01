package com.jaymospowers.armory;

import com.jaymospowers.gear.SeekingChip;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * A weapon you can throw. Held ones (daggers, hatchets, spears, the throwing stick, the harpoon) are drawn back like a
 * trident and thrown on release, and lie where they land to be picked up. Kunai and throwing stars fly at a flick of
 * the wrist, one from the stack.
 */
public class ThrowingWeaponItem extends Item {
	/** Held back at least this long (ticks) to throw. */
	static final int HOLD_TICKS = 8;
	/** Throw speeds (blocks/tick): a held weapon, a flicked one. */
	static final float HELD_SPEED = 2.2F, FLICK_SPEED = 2.0F;
	/** A flicked one can't be thrown again for this long (ticks). */
	static final int FLICK_COOLDOWN = 5;

	private final float thrownDamage;
	private final boolean spins;
	private final boolean held;

	public ThrowingWeaponItem(Properties properties, float thrownDamage, boolean spins, boolean held) {
		super(properties);
		this.thrownDamage = thrownDamage;
		this.spins = spins;
		this.held = held;
	}

	/** What it does when it hits, thrown. */
	public float thrownDamage() {
		return this.thrownDamage;
	}

	/** It tumbles end over end in flight (hatchets, sticks, stars) rather than flying point first. */
	public boolean spins() {
		return this.spins;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!com.jaymospowers.core.TreeLocks.check(player, com.jaymospowers.core.TreeLocks.THROWER)) {
			// (Andy's skill-tree locks) throwing weapons is learned: Thrower
			return InteractionResult.FAIL;
		}
		if (!this.held) {
			if (level instanceof ServerLevel serverLevel) {
				ItemStack thrown = stack.consumeAndReturn(1, player);
				throwFrom(serverLevel, player, thrown, FLICK_SPEED, 0.0F);
			}
			player.getCooldowns().addCooldown(stack, FLICK_COOLDOWN);
			player.awardStat(Stats.ITEM_USED.get(this));
			return InteractionResult.SUCCESS;
		}
		if (stack.nextDamageWillBreak()) {
			return InteractionResult.FAIL;
		}
		player.startUsingItem(hand);
		return InteractionResult.CONSUME;
	}

	/** A lodestone chip clicked onto it in the inventory is set in it (a seeking blade: {@link SeekingChip}). */
	@Override
	public boolean overrideOtherStackedOnMe(ItemStack self, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess carried) {
		if (action == ClickAction.PRIMARY && SeekingChip.chip(other) && slot.allowModification(player) && SeekingChip.set(self, other)) {
			player.playSound(net.minecraft.sounds.SoundEvents.SMITHING_TABLE_USE, 0.6F, 1.6F);
			return true;
		}
		return false;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		if (SeekingChip.seeking(stack)) {
			builder.accept(Component.translatable("tooltip.jaymospowers.seeking_chip").withStyle(ChatFormatting.AQUA));
		}
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return this.held ? ItemUseAnimation.TRIDENT : ItemUseAnimation.NONE;
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity user) {
		return this.held ? 72000 : 0;
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int remainingTime) {
		if (!(user instanceof Player player) || this.getUseDuration(stack, user) - remainingTime < HOLD_TICKS || stack.nextDamageWillBreak()) {
			return false;
		}
		if (level instanceof ServerLevel serverLevel) {
			stack.hurtWithoutBreaking(1, player);
			throwFrom(serverLevel, player, stack.consumeAndReturn(1, player), HELD_SPEED,
				ThrowPower.charge(this.getUseDuration(stack, user) - remainingTime, HOLD_TICKS));
		}
		player.awardStat(Stats.ITEM_USED.get(this));
		return true;
	}

	@Override
	public void onUseTick(Level level, LivingEntity user, ItemStack stack, int ticksRemaining) {
		super.onUseTick(level, user, stack, ticksRemaining);
		if (this.held) {
			ThrowPower.drawing(user, this.getUseDuration(stack, user) - ticksRemaining, HOLD_TICKS);
		}
	}

	/** Thrown by the drop key ({@link ChargedThrow}): {@code thrown} has left the hand already. */
	void throwCharged(net.minecraft.server.level.ServerPlayer player, ItemStack thrown, float charge) {
		throwFrom(player.level(), player, thrown, this.held ? HELD_SPEED : FLICK_SPEED, charge);
		player.getCooldowns().addCooldown(thrown, FLICK_COOLDOWN);
	}

	private static void throwFrom(ServerLevel level, Player player, ItemStack thrown, float speed, float charge) {
		ThrownWeapon weapon = Projectile.spawnProjectileFromRotation(
			(l, owner, stack) -> new ThrownWeapon(l, owner, stack), level, thrown, player, 0.0F,
			speed * ThrowPower.speed(player, charge), 1.0F);
		weapon.power(ThrowPower.damage(player, charge));
		if (player.hasInfiniteMaterials()) {
			weapon.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
		}
		level.playSound(null, weapon, SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.8F, 1.3F);
		if (player instanceof net.minecraft.server.level.ServerPlayer server) {
			// a Z Fighter's ki may be in it
			com.jaymospowers.power.zfighter.ZFighterKiThrow.thrown(server, weapon, ItemStack.EMPTY);
		}
	}
}
