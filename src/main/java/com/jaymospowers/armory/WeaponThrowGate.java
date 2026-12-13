package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.TreeLocks;
import com.jaymospowers.gear.belt.Throwables;
import com.jaymospowers.tinkering.ranged.Ranged;
import dev.kkp.holddrop.mc.Throwing;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Skill-tree gating for Hold Drop to Throw KKP: throwing general melee weapons (swords, axes, hammers, etc.) requires
 * Kingdoms' Thrower skill ({@link TreeLocks#THROWER}). Spears, knives, daggers, and weapons with their own throw mechanics
 * remain throwable without the skill.
 * <p>
 * Only solid things are thrown at all (Dege, a clip, 2026-12-12: "weapons, arrows, sticks bones, solid throwable items
 * should be accessed by q, throwing slime shouldnt be possible nor should it deal any worth it damage"): weapons, arrows
 * and bolts, belt throwables, the {@link #SOLID} tag (sticks, bones, tools, rocks, flint, bricks, ingots, leads and the
 * lasso), and solid blocks for KKP to set down where they land, less the {@link #SOFT_BLOCKS} tag (slime, honey, wool).
 * Anything else (slimeballs, food, potions, plants, string) is dropped as the game drops it: no wind-up, no hit.
 */
public final class WeaponThrowGate {
	/** Items that are solid enough to throw with a held Q, beyond weapons, arrows, belt throwables and solid blocks. */
	public static final TagKey<Item> SOLID = TagKey.create(Registries.ITEM, JaymosPowers.id("q_throwables"));
	/** Blocks too soft to throw, though solid to stand on (slime, honey, wool, hay). */
	public static final TagKey<Item> SOFT_BLOCKS = TagKey.create(Registries.ITEM, JaymosPowers.id("q_soft_blocks"));

	private static final String[] INHERENT_WORDS = {
		"spear", "javelin", "knife", "knives", "dagger", "kunai", "shuriken",
		"throwing", "chakram", "boomerang", "tomahawk", "dart", "harpoon", "bolas"
	};

	private WeaponThrowGate() {
	}

	/** Whether {@code player} may throw {@code stack} through Hold Drop to Throw KKP. */
	public static boolean mayThrow(Player player, ItemStack stack) {
		if (stack.isEmpty()) {
			return true;
		}
		if (KingdomsCompat.clings(player, stack)) {
			return false;
		}
		if (TwinBatons.paired(player)) {
			return true;
		}
		if (Throwing.kindOf(stack) != Throwing.Kind.WEAPON) {
			return inherentlyThrowable(stack) || solid(stack);
		}
		if (inherentlyThrowable(stack)) {
			return true;
		}
		return TreeLocks.has(player, TreeLocks.THROWER);
	}

	/** Whether {@code stack} is hard enough to throw: a slimeball, a loaf or a flower is only dropped. */
	public static boolean solid(ItemStack stack) {
		Item item = stack.getItem();
		if (stack.is(SOLID) || item instanceof ArrowItem || item instanceof Throwables.ThrowableItem) {
			return true;
		}
		return item instanceof BlockItem block && !stack.is(SOFT_BLOCKS) && block.getBlock().defaultBlockState().isSolid();
	}

	/** Spears, knives, daggers, and other weapons with their own throw skill stay throwable without Thrower. */
	private static boolean inherentlyThrowable(ItemStack stack) {
		if (stack.getItem() instanceof ThrowingWeaponItem
			|| Ranged.throwable(stack)
			|| TwinBatons.is(stack)
			|| KnifeGuard.isKnife(stack.getItem())
			|| KnifeGuard.isSpear(stack.getItem())
			|| stack.is(ItemTags.SPEARS)) {
			return true;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		for (String word : INHERENT_WORDS) {
			if (path.contains(word)) {
				return true;
			}
		}
		return false;
	}
}
