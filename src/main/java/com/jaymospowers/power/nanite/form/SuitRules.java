package com.jaymospowers.power.nanite.form;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

/**
 * The suit is built around the armor you wear: every armor slot you leave empty gets a nanite piece, and real
 * pieces stay as they are. Both sides use this (the world for the protection, your game for the look).
 *
 * A slot counts as filled only when what's in it gives armor, so an elytra or a carved pumpkin still gets a
 * nanite piece under it.
 */
public final class SuitRules {
	private SuitRules() {
	}

	/** The armor slots, in the order the nanites check them. */
	public static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	/** One bit per slot, for "which pieces do the nanites build". */
	public static int bit(final EquipmentSlot slot) {
		return switch (slot) {
			case HEAD -> 1;
			case CHEST -> 2;
			case LEGS -> 4;
			case FEET -> 8;
			default -> 0;
		};
	}

	/** How much a nanite piece protects where powers are free: like iron (helmet 2, chestplate 6, leggings 5, boots 2: 15 in all). */
	public static double pieceArmor(final EquipmentSlot slot) {
		return switch (slot) {
			case HEAD, FEET -> 2.0;
			case CHEST -> 6.0;
			case LEGS -> 5.0;
			default -> 0.0;
		};
	}

	/**
	 * ...and where powers cost energy (survival, see EnergyRules.fair): like gold (helmet 2, chestplate 5, leggings 3,
	 * boots 1: 11 in all). Real armor you earn beats it, slot by slot.
	 */
	public static double pieceArmor(final EquipmentSlot slot, final boolean fair) {
		if (!fair) {
			return pieceArmor(slot);
		}
		return switch (slot) {
			case HEAD -> 2.0;
			case CHEST -> 5.0;
			case LEGS -> 3.0;
			case FEET -> 1.0;
			default -> 0.0;
		};
	}

	/** Is real armor already covering this slot (something worn there that gives armor)? */
	public static boolean covered(final LivingEntity entity, final EquipmentSlot slot) {
		final ItemStack stack = entity.getItemBySlot(slot);
		if (stack.isEmpty()) {
			return false;
		}
		final double[] armor = {0.0};
		stack.forEachModifier(slot, (attribute, modifier) -> {
			if (attribute.is(Attributes.ARMOR)) {
				armor[0] += modifier.amount();
			}
		});
		return armor[0] > 0.0;
	}

	/**
	 * Which pieces the nanites build for this player (bits from {@link #bit}): the slots real armor leaves empty, out of
	 * the pieces called on (see {@link NanoAttachments#suitPieces}, every piece unless called on one by one).
	 */
	public static int built(final LivingEntity entity) {
		final int called = NanoAttachments.available(entity);
		int bits = 0;
		for (EquipmentSlot slot : SLOTS) {
			if ((called & bit(slot)) != 0 && !covered(entity, slot)) {
				bits |= bit(slot);
			}
		}
		return bits;
	}

	/** The slots real armor leaves empty (bits from {@link #bit}), whichever pieces are called on. */
	public static int uncovered(final LivingEntity entity) {
		int bits = 0;
		for (EquipmentSlot slot : SLOTS) {
			if (!covered(entity, slot)) {
				bits |= bit(slot);
			}
		}
		return bits;
	}

	/** The protection the nanite pieces add (real pieces count for themselves, the way they always do). */
	public static double armor(final LivingEntity entity) {
		return armor(entity, false);
	}

	public static double armor(final LivingEntity entity, final boolean fair) {
		final int called = NanoAttachments.available(entity);
		double total = 0.0;
		for (EquipmentSlot slot : SLOTS) {
			if ((called & bit(slot)) != 0 && !covered(entity, slot)) {
				double armor = pieceArmor(slot, fair);
				if ((NanoAttachments.skin(entity) & (bit(slot) << 5)) != 0) armor = Math.max(0, armor - 2);
				total += armor;
			}
		}
		return (NanoAttachments.skin(entity) & 1024) != 0 ? total * 0.75 : total;
	}
}
