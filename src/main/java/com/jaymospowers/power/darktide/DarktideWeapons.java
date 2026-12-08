package com.jaymospowers.power.darktide;

import com.jaymospowers.power.arsenal.ArsenalPool;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Balkon's WeaponMod (optional), the only place Darktide looks at its items: katanas ({@code weaponmod:katana.<tier>})
 * and knives ({@code weaponmod:knife.<tier>}), every tier, found by registry id at runtime (no compile dependency, the
 * same way {@link ArsenalPool} finds them). Sora's Daggers are Wind's and never count. Without WeaponMod everything
 * here says "unarmed".
 */
public final class DarktideWeapons {
	/** What the hands hold, as far as Darktide cares. */
	public enum Kit { UNARMED, KATANA, KNIFE, OTHER }

	/** Balkon's tiers, weakest to strongest (fallbacks step down this list). */
	static final String[] TIERS = {"wood", "gold", "stone", "copper", "iron", "diamond", "netherite"};
	/** The last fallback when a tier has no blade of the other kind. */
	static final String DEFAULT_TIER = "iron";

	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded(ArsenalPool.WEAPON_MOD);

	private DarktideWeapons() {
	}

	public static boolean loaded() {
		return LOADED;
	}

	/** A Balkon katana, or the blade of dark water ({@link DarktideBlade}), which needs no WeaponMod. */
	public static boolean isKatana(ItemStack stack) {
		return DarktideBlade.is(stack) || LOADED && is(stack, "katana.");
	}

	/** A Balkon blade of the user's own (not the blade of dark water): what Tide Arms works from. */
	static boolean isBalkon(ItemStack stack) {
		return LOADED && (is(stack, "katana.") || is(stack, "knife."));
	}

	public static boolean isKnife(ItemStack stack) {
		return LOADED && is(stack, "knife.");
	}

	private static boolean is(ItemStack stack, String prefix) {
		if (stack.isEmpty()) {
			return false;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return ArsenalPool.WEAPON_MOD.equals(id.getNamespace()) && id.getPath().startsWith(prefix);
	}

	/**
	 * Whether {@code player} holds {@code stack} as a blade of dark water (Andy, 2026-12-03: "every katana or dagger or
	 * trident"): a Darktide user's katana, knife or trident, drawn in hand with ink and moving water over it
	 * ({@code client.fx.ImbuedItems}). Both sides.
	 */
	public static boolean inked(Player player, ItemStack stack) {
		return !stack.isEmpty() && DarktidePower.has(player)
			&& (isKatana(stack) || isKnife(stack) || stack.getItem() instanceof net.minecraft.world.item.TridentItem
				|| com.jaymospowers.power.arsenal.Summoned.is(stack));
	}

	/** The main hand's kit (both sides). */
	public static Kit kit(Player player) {
		ItemStack main = player.getItemInHand(InteractionHand.MAIN_HAND);
		if (main.isEmpty()) {
			return Kit.UNARMED;
		}
		if (isKatana(main)) {
			return Kit.KATANA;
		}
		if (isKnife(main)) {
			return Kit.KNIFE;
		}
		return Kit.OTHER;
	}

	/** Whether the hands can raise a Darktide guard: main hand empty, a katana or a knife; off hand empty or a blade too. */
	public static boolean canGuard(Player player) {
		if (kit(player) == Kit.OTHER) {
			return false;
		}
		ItemStack off = player.getItemInHand(InteractionHand.OFF_HAND);
		return off.isEmpty() || isKnife(off) || isKatana(off);
	}

	/** The tier of a Balkon katana or knife ({@code katana.<tier>} / {@code knife.<tier>}), or null for anything else. */
	static @Nullable String tierOf(ItemStack stack) {
		if (!isBalkon(stack)) {
			return null;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		int dot = path.indexOf('.');
		return dot < 0 || dot == path.length() - 1 ? null : path.substring(dot + 1);
	}

	/** How strong a tier is (its place in {@link #TIERS}; -1 for an unknown one or null). */
	static int tierRank(@Nullable String tier) {
		return tier == null ? -1 : java.util.Arrays.asList(TIERS).indexOf(tier);
	}

	/**
	 * A conjurable Balkon blade ({@code "katana"} or {@code "knife"}) of {@code tier} (null: {@link #DEFAULT_TIER}); if
	 * that tier has none of this kind, the nearest lower tier that does, then {@link #DEFAULT_TIER}. Empty without WeaponMod.
	 */
	static ItemStack conjure(String kind, @Nullable String tier) {
		if (!LOADED) {
			return ItemStack.EMPTY;
		}
		String wanted = tier == null ? DEFAULT_TIER : tier;
		ItemStack exact = blade(kind, wanted);
		if (!exact.isEmpty()) {
			return exact;
		}
		for (int i = java.util.Arrays.asList(TIERS).indexOf(wanted) - 1; i >= 0; i--) {
			ItemStack lower = blade(kind, TIERS[i]);
			if (!lower.isEmpty()) {
				return lower;
			}
		}
		return blade(kind, DEFAULT_TIER);
	}

	private static ItemStack blade(String kind, String tier) {
		Identifier id = Identifier.tryParse(ArsenalPool.WEAPON_MOD + ":" + kind + "." + tier);
		Item item = id == null ? null : BuiltInRegistries.ITEM.getValue(id);
		return item == null || item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
	}
}
