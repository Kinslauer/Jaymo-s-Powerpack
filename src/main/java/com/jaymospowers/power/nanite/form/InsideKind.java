package com.jaymospowers.power.nanite.form;

import com.jaymospowers.combat.WeaponKind;
import com.jaymospowers.power.arsenal.ArsenalRelics;
import com.jaymospowers.power.arsenal.Summoned;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import org.jspecify.annotations.Nullable;

/**
 * The kinds of thing your nanites can take in (see {@link Inside}): one of each. A second of a kind swaps with the one
 * inside. The pack's own weapons go in as the nearest of these.
 */
public enum InsideKind {
	PICKAXE("pickaxe", "Pickaxe"),
	AXE("axe", "Axe"),
	SHOVEL("shovel", "Shovel"),
	HOE("hoe", "Hoe"),
	SHEARS("shears", "Shears"),
	SWORD("sword", "Sword"),
	MACE("mace", "Mace"),
	SPEAR("spear", "Spear"),
	TRIDENT("trident", "Trident"),
	BOW("bow", "Bow"),
	CROSSBOW("crossbow", "Crossbow"),
	SHIELD("shield", "Shield"),
	SHULKER_BOX("shulker_box", "Shulker box"),
	/** With one inside, the glider flies the way it does (see {@link FormRules#elytraInside}). */
	ELYTRA("elytra", "Elytra"),
	/** Any of its copper looks: in a storm it draws the lightning to you, and grounds it (see server.LightningRodServer). */
	LIGHTNING_ROD("lightning_rod", "Lightning rod");

	public static final int COUNT = values().length;

	/** Its name when saved. */
	public final String id;
	/** Its name in English (the language files have the rest). */
	public final String english;

	InsideKind(final String id, final String english) {
		this.id = id;
		this.english = english;
	}

	public static @Nullable InsideKind byId(final String id) {
		for (InsideKind kind : values()) {
			if (kind.id.equals(id)) {
				return kind;
			}
		}
		return null;
	}

	public static InsideKind byOrdinal(final int ordinal) {
		final InsideKind[] all = values();
		return all[Math.floorMod(ordinal, all.length)];
	}

	/**
	 * Which kind this is (null: the nanites can't take it in). The first that fits wins, so a tool that's two kinds at once
	 * goes in as the first. Never what a power conjured, an Arsenal relic, or gear strapped to a fist.
	 */
	public static @Nullable InsideKind of(final ItemStack stack) {
		if (stack.isEmpty() || Summoned.is(stack) || ArsenalRelics.is(stack)) {
			return null;
		}
		if (stack.is(ItemTags.PICKAXES)) {
			return PICKAXE;
		}
		if (stack.is(ItemTags.AXES)) {
			return AXE;
		}
		if (stack.is(ItemTags.SHOVELS)) {
			return SHOVEL;
		}
		if (stack.is(ItemTags.HOES)) {
			return HOE;
		}
		if (stack.is(Items.SHEARS) || stack.getItem() instanceof ShearsItem) {
			return SHEARS;
		}
		if (stack.is(ItemTags.SWORDS)) {
			return SWORD;
		}
		if (stack.is(Items.MACE) || stack.getItem() instanceof MaceItem) {
			return MACE;
		}
		if (stack.is(ItemTags.SPEARS)) {
			return SPEAR;
		}
		if (stack.is(Items.TRIDENT) || stack.getItem() instanceof TridentItem) {
			return TRIDENT;
		}
		if (stack.is(Items.BOW) || stack.getItem() instanceof BowItem) {
			return BOW;
		}
		if (stack.is(Items.CROSSBOW) || stack.getItem() instanceof CrossbowItem) {
			return CROSSBOW;
		}
		if (stack.is(Items.SHIELD) || stack.getItem() instanceof ShieldItem) {
			return SHIELD;
		}
		if (stack.is(ItemTags.SHULKER_BOXES) || Block.byItem(stack.getItem()) instanceof ShulkerBoxBlock) {
			return SHULKER_BOX;
		}
		if (stack.is(Items.ELYTRA) || stack.has(DataComponents.GLIDER)) {
			return ELYTRA;
		}
		if (Block.byItem(stack.getItem()).defaultBlockState().is(BlockTags.LIGHTNING_RODS)) {
			return LIGHTNING_ROD;
		}
		// the pack's own weapons that carry none of the game's tags (a stack of throwing knives isn't one thing: it stays out)
		final WeaponKind weapon = stack.getMaxStackSize() == 1 ? WeaponKind.of(stack) : null;
		return weapon == null ? null : switch (weapon) {
			case DAGGER, CLAW, SWORD, RAPIER, GREATSWORD -> SWORD;
			case AXE -> AXE;
			case MACE, HAMMER, STAFF -> MACE;
			case POLEARM, POLEHAMMER, SPEAR -> SPEAR;
			case FIST -> null;
		};
	}

	/** Can it form in your hand (not the pocket's box, which opens instead, nor what works from inside you)? */
	public boolean forms() {
		return this != SHULKER_BOX && this != ELYTRA && this != LIGHTNING_ROD;
	}
}
