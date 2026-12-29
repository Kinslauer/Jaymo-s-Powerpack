package com.jaymospowers.tinkering;

import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.modifiers.ModifierId;

/**
 * The traits only our materials bring to a tinkers' tool. Each is a modifier in {@code data/jaymospowers/tinkering/modifiers},
 * with whatever numbers it adds; what one does to a foe is in our own events ({@link Starlit}, {@link StarMetals},
 * {@link TraitHits}, {@link ShoreTraits} and {@link SelfMending}), which ask here whether the tool has it.
 */
public enum Trait {
	/** Star metal's own. */
	STARLIT,
	/** Null iron's: a blow strips a magic boon off what it hits ({@link StarMetals#nulling}). */
	NULLING,
	/** The great ones' leavings: a dragon's bone keeps its breath (one trait a breath), a deep tooth holds in the water. */
	EMBER_MARROW, RIME_MARROW, VENOM_MARROW, STORM_MARROW, HOOKED,
	/** The Far Shore's metals, one each ({@link ShoreTraits}). */
	DUSKWARD, TIDAL, TWINNED, GATHERING, KNITTING, WOUND,
	/** Mendsteel's ({@link SelfMending}). */
	SELF_MENDING;

	public final ModifierId modifier = ToolStats.modifier(name().toLowerCase(java.util.Locale.ROOT));

	/** How much of it {@code stack} has (0: none). */
	public int level(ItemStack stack) {
		return ToolStats.level(stack, modifier);
	}
}
