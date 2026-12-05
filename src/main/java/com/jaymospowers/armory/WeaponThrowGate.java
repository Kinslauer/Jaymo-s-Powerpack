package com.jaymospowers.armory;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.TreeLocks;
import com.jaymospowers.tinkering.ranged.Ranged;
import dev.kkp.holddrop.mc.Throwing;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Skill-tree gating for Hold Drop to Throw KKP: throwing general melee weapons (swords, axes, hammers, etc.) requires
 * Kingdoms' Thrower skill ({@link TreeLocks#THROWER}). Spears, knives, daggers, and weapons with their own throw mechanics
 * (as well as non-weapons like blocks, leads, food, and potions) remain throwable without the skill.
 */
public final class WeaponThrowGate {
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
			return true;
		}
		if (inherentlyThrowable(stack)) {
			return true;
		}
		return TreeLocks.has(player, TreeLocks.THROWER);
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
