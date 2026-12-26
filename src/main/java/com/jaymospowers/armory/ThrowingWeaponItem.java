package com.jaymospowers.armory;

import com.jaymospowers.gear.SeekingChip;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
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
 * <p>
 * Andy (2026-12-21, fighting a froglin with an iron hatchet): "block button isnt working". A held one had no guard at
 * all, so the guard key (F) raised nothing with it in hand. It guards now like any weapon ({@code combat/Guard}): F
 * raises it as a guard, and letting go throws nothing; right click still draws it back to throw. Which one a raise is
 * gets decided as it starts ({@link #GUARD_RAISE}).
 */
public class ThrowingWeaponItem extends Item {
	/**
	 * On a player: their raise of a held throwing weapon is the guard key's guard, not a throw's draw. Set by the server and
	 * seen by everyone (the arm pose); the local player's own is {@link #localGuard}, set as the raise starts on this side.
	 */
	public static final AttachmentType<Boolean> GUARD_RAISE = AttachmentRegistry.create(com.jaymospowers.JaymosPowers.id("throw_weapon_guard"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** The local player's {@link #GUARD_RAISE}, on the client. */
	private static boolean localGuard;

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

	/** Held in the hand, drawn back and thrown (daggers, hatchets, spears), rather than flicked from the stack. */
	public boolean held() {
		return this.held;
	}

	/** {@code player}'s raise starting now (both sides) is the guard key's guard ({@code guard}) or a throw's draw. */
	public static void raising(Player player, boolean guard) {
		if (player.level().isClientSide()) {
			if (player.isLocalPlayer()) {
				localGuard = guard;
			}
		} else if (guard) {
			player.setAttached(GUARD_RAISE, true);
		} else {
			player.removeAttached(GUARD_RAISE);
		}
	}

	/** {@code entity}'s last raise of a held throwing weapon was the guard key's guard (anyone else's use of one is a guard). */
	public static boolean raisedAsGuard(LivingEntity entity) {
		if (!(entity instanceof Player player)) {
			// (one of the Solmeri with a javelin drawn back: SolmereThrows)
			return !entity.hasAttached(com.jaymospowers.ground.ThrownRocks.THROW);
		}
		return player.level().isClientSide() && player.isLocalPlayer() ? localGuard : Boolean.TRUE.equals(player.getAttached(GUARD_RAISE));
	}

	/** {@code entity} holds a throwing weapon up as a guard. */
	public static boolean guarding(LivingEntity entity) {
		return entity.isUsingItem() && entity.getUseItem().getItem() instanceof ThrowingWeaponItem && raisedAsGuard(entity);
	}

	/** {@code entity} draws a throwing weapon back to throw it: no guard, whatever the item carries. */
	public static boolean drawing(LivingEntity entity) {
		return entity.isUsingItem() && entity.getUseItem().getItem() instanceof ThrowingWeaponItem && !raisedAsGuard(entity);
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
		raising(player, false);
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
		if (!(user instanceof Player player) || raisedAsGuard(user) || this.getUseDuration(stack, user) - remainingTime < HOLD_TICKS
			|| stack.nextDamageWillBreak()) {
			// (a guard let down throws nothing)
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
		if (this.held && !raisedAsGuard(user)) {
			ThrowPower.drawing(user, this.getUseDuration(stack, user) - ticksRemaining, HOLD_TICKS);
		}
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
