package com.jaymospowers.armory;

import com.jaymospowers.combat.BladeThrow;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.TreeLocks;
import com.jaymospowers.gear.belt.Throwables;
import com.jaymospowers.power.arsenal.ArsenalAxeThrow;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.tinkering.TinkerTool;
import com.jaymospowers.tinkering.ToolStats;
import com.jaymospowers.tinkering.ranged.Ranged;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/**
 * Holding the drop key throws a weapon in earnest. Interactic Renewed (MIT, shipped unchanged) does the holding and tells
 * the server how hard on release; a weapon then flies as a {@link ThrownWeapon} at {@link ThrowPower}'s damage and speed
 * and lies where it lands for its thrower, and a belt throwable is lobbed and does its work. Anything else, a whole stack,
 * a weapon about to break, or a player without Thrower is Interactic's plain throw as before.
 */
public final class ChargedThrow {
	/** Interactic's power: below the first a press is a plain drop, at the second it's full. */
	static final float LEAST = 1.5F, FULL = 5.0F;
	/** A weapon not made for throwing: its speed at no charge (blocks a tick), and its share of the swing's damage. */
	static final float WEAPON_SPEED = 1.5F, WEAPON_SHARE = 0.7F;

	private ChargedThrow() {
	}

	/** {@code player} let go of the drop key at Interactic's {@code power}: true if what's in hand was thrown here. */
	public static boolean release(ServerPlayer player, float power) {
		// (written so a NaN from the client is refused too)
		if (!(power >= LEAST) || !player.isAlive() || player.isSpectator()) {
			return false;
		}
		ItemStack held = player.getMainHandItem();
		// twin batons in a pair: one is thrown and glances home on its own (no Thrower needed, it's the batons' own throw)
		if (TwinBatons.paired(player)) {
			return TwinBatons.throwOne(player, Math.clamp((power - LEAST) / (FULL - LEAST), 0.0F, 1.0F));
		}
		boolean lobbed = held.getItem() instanceof Throwables.ThrowableItem;
		if (held.isEmpty() || !lobbed && !weapon(held) || held.nextDamageWillBreak() || player.getCooldowns().isOnCooldown(held)
			|| held.getItem() instanceof TinkerTool && (ToolStats.isBroken(held) || Ranged.broken(held))
			|| KingdomsCompat.clings(player, held) || !TreeLocks.has(player, TreeLocks.THROWER)) {
			return false;
		}
		float charge = Math.clamp((power - LEAST) / (FULL - LEAST), 0.0F, 1.0F);
		if (!lobbed) {
			held.hurtWithoutBreaking(1, player);
		}
		Item kind = held.getItem();
		ItemStack thrown = player.getInventory().removeFromSelected(false);
		if (player.hasInfiniteMaterials() && player.getMainHandItem().isEmpty()) {
			// a creative hand keeps it; the client has already taken it out, so it's told
			player.setItemInHand(InteractionHand.MAIN_HAND, thrown.copy());
			player.inventoryMenu.sendAllDataToRemote();
		}
		if (lobbed) {
			Throwables.lob(player.level(), player, thrown, ThrowPower.speed(player, charge));
			player.getCooldowns().addCooldown(thrown, Throwables.THROW_COOLDOWN);
		} else if (kind instanceof ThrowingWeaponItem item) {
			item.throwCharged(player, thrown, charge);
		} else if (Ranged.throwable(thrown)) {
			Ranged.throwCharged(player, thrown, charge);
		} else {
			boolean home = ArsenalAxeThrow.throwable(thrown) && Powers.has(player, ArsenalPower.INSTANCE);
			BladeThrow.hurl(player, thrown, swing(player, thrown) * WEAPON_SHARE * ThrowPower.damage(player, charge),
				WEAPON_SPEED * ThrowPower.speed(player, charge), home);
		}
		player.awardStat(Stats.ITEM_USED.get(kind));
		return true;
	}

	/** Something to fight with that can leave the hand: not a trident (it has its own throw) nor a gun. */
	static boolean weapon(ItemStack stack) {
		if (stack.getItem() instanceof ThrowingWeaponItem || Ranged.throwable(stack)) {
			return true;
		}
		return !stack.is(Items.TRIDENT) && !OldGuns.is(stack) && !TaczGuns.hidden(stack)
			&& (stack.has(DataComponents.WEAPON) || stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SPEARS));
	}

	private static float swing(ServerPlayer player, ItemStack stack) {
		return (float)stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
			.compute(Attributes.ATTACK_DAMAGE, player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE), EquipmentSlot.MAINHAND);
	}
}
