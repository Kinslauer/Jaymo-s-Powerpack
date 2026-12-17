package com.jaymospowers.combat;

import com.jaymospowers.armory.Lash;
import com.jaymospowers.compat.KingdomsCompat;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/**
 * A weapon in each hand (Andy, 2026-12-12: "you should also be able to dual wield any one handed weapon except flails",
 * and "switching grips with weapons too light to hold should dual wield"). Any two one-handed weapons pair, alike or not
 * (a sword and a dagger, two axes, a mace and a hatchet), as long as neither is a flail or the chain axe, whose chain
 * wants a free hand to swing it ({@link Lash#isFlail}).
 * <p>
 * The grip switch on a weapon too light to take in both hands (a dagger, a claw, fists: {@link Grip#canTwoHand}) draws a
 * partner for the off hand from the inventory instead ({@link #draw}), one of the same kind first; switching again puts
 * it back ({@link #stow}). A pair swings hand about in a string, the off hand's blows landing for {@link #OFF_SHARE} of
 * the main hand's, scaled by how hard each weapon hits ({@link #offShare}).
 */
public final class DualWield {
	/** An off-hand blow's share of a main-hand blow with the same weapon in both hands. */
	public static final float OFF_SHARE = 0.8F;
	/** The least and most an off-hand blow lands for, against the main hand's, whatever the pair. */
	static final float OFF_LEAST = 0.35F, OFF_MOST = 1.0F;
	/** Set by {@link #draw}: it found partners but the pair would ask more than its wielder has (the grip switch says so). */
	static boolean shortOfAll;
	/** What a bare hand adds to an attack (vanilla's base attack damage), so a pair's ratio never divides by nothing. */
	static final double BARE = 1.0;

	private DualWield() {
	}

	/** Whether {@code stack} can be held as one of a pair: a one-handed weapon, not a flail. */
	public static boolean pairs(ItemStack stack) {
		return Armed.kind(stack) == Armed.Kind.ONE_HAND && !Lash.isFlail(stack);
	}

	/** Whether {@code body} holds a pair just now (the same answer on both sides). */
	public static boolean pair(LivingEntity body) {
		return pairs(body.getMainHandItem()) && pairs(body.getOffhandItem());
	}

	/** How hard an off-hand blow lands against the main hand's, for {@code body}'s pair (1 for no pair). */
	public static float offShare(LivingEntity body) {
		if (!pair(body)) {
			return 1.0F;
		}
		double ratio = (BARE + damage(body.getOffhandItem())) / (BARE + damage(body.getMainHandItem()));
		return (float) Math.clamp(ratio * OFF_SHARE, OFF_LEAST, OFF_MOST);
	}

	/** The attack damage {@code stack} adds in the hand (its flat attack-damage modifiers). */
	static double damage(ItemStack stack) {
		double total = 0.0;
		for (ItemAttributeModifiers.Entry entry : stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
			if (entry.attribute().is(Attributes.ATTACK_DAMAGE) && entry.modifier().operation() == AttributeModifier.Operation.ADD_VALUE) {
				total += entry.modifier().amount();
			}
		}
		return total;
	}

	/**
	 * Takes a partner for {@code player}'s main-hand weapon from their inventory into the empty off hand: one of the same
	 * kind if there is one, else any weapon that pairs. False if there's none to take.
	 */
	static boolean draw(ServerPlayer player) {
		shortOfAll = false;
		if (!player.getOffhandItem().isEmpty()) {
			return false;
		}
		boolean passedOver = false;
		Inventory inventory = player.getInventory();
		WeaponKind kind = WeaponKind.of(player.getMainHandItem());
		int best = -1;
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			if (i == inventory.getSelectedSlot()) {
				continue;
			}
			ItemStack stack = inventory.getItem(i);
			if (!pairs(stack)) {
				continue;
			}
			// (Andy's weapon requirements, 2026-12-17, r-dual) only a partner the pair asks no more of than they have
			if (!player.isCreative() && KingdomsCompat.pairShort(player, player.getMainHandItem(), stack)) {
				passedOver = true;
				continue;
			}
			if (kind != null && WeaponKind.of(stack) == kind) {
				best = i;
				break;
			}
			if (best < 0) {
				best = i;
			}
		}
		if (best < 0) {
			shortOfAll = passedOver;
			return false;
		}
		ItemStack taken = inventory.getItem(best);
		inventory.setItem(best, ItemStack.EMPTY);
		player.setItemInHand(InteractionHand.OFF_HAND, taken);
		return true;
	}

	/** Puts {@code player}'s off-hand weapon back in an empty inventory slot. False if there's no room for it. */
	static boolean stow(ServerPlayer player) {
		ItemStack off = player.getOffhandItem();
		if (off.isEmpty()) {
			return true;
		}
		Inventory inventory = player.getInventory();
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			if (i != inventory.getSelectedSlot() && inventory.getItem(i).isEmpty()) {
				inventory.setItem(i, off);
				player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
				return true;
			}
		}
		return false;
	}

	/**
	 * (2026-12-17) A pair's own string (Andy's pick, from the showcase clip: "hand about hand, ending in an X cross cut and a
	 * double sweep"; strings stay the player's to change, so a pick in the Within or a steered blow still wins): the light
	 * blows go right, left, right..., cutting diagonally then level; the third blow is the X cross, both blades at once; the
	 * finisher the double sweep. Clips keyed in {@code tools/gen_weapon_stances.py}, the left hand's played mirrored.
	 */
	public static final String CLIPS = "jaymospowers:fiery_dual_pair_";
	public static final String CUT = CLIPS + "slash_vertical", LEVEL = CLIPS + "slash_horizontal_right",
		CROSS = CLIPS + "cross_vertical", SWEEP = CLIPS + "sweep_horizontal_right";
	/** Each blade's share of a two-blade blow (the X cross, the double sweep) against one main-hand blow. */
	public static final float BOTH_EACH = 0.6F;

	/** The clip for the {@code blow}th blow of a pair's string (from 1), the finisher's if {@code finisher}. */
	public static String clip(int blow, boolean finisher) {
		if (finisher) {
			return SWEEP;
		}
		if (blow == 3) {
			return CROSS;
		}
		return Math.floorMod((blow - 1) / 2, 2) == 0 ? CUT : LEVEL;
	}

	/** Whether the {@code blow}th light blow of a pair's string is the off hand's (the even ones). */
	public static boolean offTurn(int blow) {
		return blow % 2 == 0;
	}

	/** Whether {@code clip} swings both blades together. */
	public static boolean both(String clip) {
		return clip.equals(CROSS) || clip.equals(SWEEP);
	}

	/** How hard a two-blade blow lands against one main-hand blow, for {@code body}'s pair. */
	public static float bothShare(LivingEntity body) {
		return BOTH_EACH * (1.0F + offShare(body));
	}

	/** Whether {@code animation} is one of a pair's own swings. */
	public static boolean ours(String animation) {
		return animation.startsWith(CLIPS);
	}
}
