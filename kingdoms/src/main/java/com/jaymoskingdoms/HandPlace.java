package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.HiddenBlade;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The Hands place of a player's harness, which holds whatever is worn on the hands: a pair of gauntlets (kept in
 * {@link Harness#WORN}), hidden blades (one or two, kept in {@link HiddenBlade#WORN}) and, with Jaymo's Powers, its web
 * shooters, fist weapons, claws and gloves (its {@code HandPlace}, which this hands Kingdoms' pieces to). One kind at a
 * time, but for the wrists: a blade may be on one and one of Powers' boxing pieces on the other. Nothing is kept here: it is a view over each thing's own keeping.
 */
public final class HandPlace {
	private HandPlace() {
	}

	/** Which place {@code stack} goes in, a hidden blade's counted; null for none. */
	static Harness.Slot placeOf(ItemStack stack) {
		return HiddenBlade.is(stack) ? Harness.Slot.HANDS : Harness.slotOf(stack);
	}

	// ---- Kingdoms' own -----------------------------------------------------------------------------------------------

	/** Kingdoms' own things on {@code player}'s hands. */
	public static ItemStack own(Player player) {
		ItemStack piece = Harness.get(player, Harness.Slot.HANDS);
		if (!piece.isEmpty()) {
			return piece;
		}
		int blades = Integer.bitCount(HiddenBlade.bits(player) & 3);
		return blades == 0 ? ItemStack.EMPTY : new ItemStack(HiddenBlade.ITEM, blades);
	}

	public static boolean ownFits(ItemStack stack) {
		return placeOf(stack) == Harness.Slot.HANDS;
	}

	public static boolean allows(Player player, ItemStack stack) {
		return Harness.fits(player, Harness.Slot.HANDS) && HeraldryWear.mayWear(player, stack);
	}

	/** Kingdoms' own things on {@code player}'s hands become {@code stack} (empty: none). */
	public static void setOwn(ServerPlayer player, ItemStack stack) {
		boolean blades = HiddenBlade.is(stack);
		if (player.hasAttached(Harness.WORN) || !stack.isEmpty() && !blades) {
			Harness.set(player, Harness.Slot.HANDS, blades ? ItemStack.EMPTY : stack);
		}
		HiddenBlade.wearOnly(player, blades ? stack.getCount() : 0);
	}

	// ---- the place ---------------------------------------------------------------------------------------------------

	public static ItemStack get(Player player) {
		return PowersCompat.handPlace() ? PowersCompat.handGet(player) : own(player);
	}

	static boolean fits(Player player, ItemStack stack) {
		return PowersCompat.handPlace() ? PowersCompat.handFits(player, stack) : ownFits(stack) && allows(player, stack);
	}

	static boolean locked(Player player) {
		return PowersCompat.handPlace() && PowersCompat.handLocked(player);
	}

	static void set(ServerPlayer player, ItemStack stack) {
		if (PowersCompat.handPlace()) {
			PowersCompat.handSet(player, stack);
		} else {
			setOwn(player, stack);
		}
	}

	/** Takes what is on the hands off into the pack; false if it won't come off. */
	public static boolean clear(ServerPlayer player) {
		ItemStack was = get(player);
		if (was.isEmpty()) {
			return true;
		}
		if (locked(player)) {
			return false;
		}
		was = was.copy();
		set(player, ItemStack.EMPTY);
		player.getInventory().placeItemBackInInventory(was, Prediction.SERVER_ONLY);
		return true;
	}

	/** Whoever wore both gauntlets and hidden blades before they shared a place: the blades come off into the pack. */
	static void settle(ServerPlayer player) {
		int blades = Integer.bitCount(HiddenBlade.bits(player) & 3);
		if (blades > 0 && !Harness.get(player, Harness.Slot.HANDS).isEmpty()) {
			HiddenBlade.wearOnly(player, 0);
			player.getInventory().placeItemBackInInventory(new ItemStack(HiddenBlade.ITEM, blades), Prediction.SERVER_ONLY);
			return;
		}
		// a blade on a wrist one of Powers' boxing pieces wears too: the blade comes off into the pack
		int both = HiddenBlade.bits(player) & 3 & PowersCompat.handWrists(player);
		if (both != 0) {
			HiddenBlade.strip(player, both);
			player.getInventory().placeItemBackInInventory(new ItemStack(HiddenBlade.ITEM, Integer.bitCount(both)), Prediction.SERVER_ONLY);
		}
	}

	/** Whether pieces of the harness cover {@code player}'s forearms. */
	public static boolean sleeved(Player player) {
		return !Harness.get(player, Harness.Slot.ARMS).isEmpty() || !Harness.get(player, Harness.Slot.MAIL).isEmpty()
			|| !Harness.get(player, Harness.Slot.PADDING).isEmpty();
	}

	/** Whether {@code player} hides the place's look. */
	public static boolean hidden(Player player) {
		return (player.getAttachedOrElse(HarnessWing.HIDDEN, 0) & 1 << Harness.Slot.HANDS.ordinal()) != 0;
	}

	/** Whether what they wear on the hands isn't drawn just now: hidden, or under something else (Powers' gauntlet in hand, webbed fists). */
	public static boolean unseen(Player player) {
		return hidden(player) || PowersCompat.handPlace() && PowersCompat.handCovered(player);
	}
}
