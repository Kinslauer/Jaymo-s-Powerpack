package com.jaymoskingdoms;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/**
 * Jaymo's flintlocks on TaCZ: a gunpack Jaymo's Powers ships (its armory/TaczGuns and TaczFlintlocks: the musket and the
 * blunderbuss, the bayonet muskets, the musketoon, and the handgonne and arquebus of {@link EarlyGuns}). TaCZ guns and ammo are one item each, told apart by an id in their custom data, so they're made
 * and recognised here by item id: nothing of TaCZ (or Powers) is compiled against. Empty stacks when TaCZ isn't in.
 */
public final class TaczGuns {
	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded("tacz") && FabricLoader.getInstance().isModLoaded("jaymospowers");
	/** Powers' namespace, which our guns' ids are in ({@code jaymospowers:musket}). */
	static final String OURS = "jaymospowers:";

	private TaczGuns() {
	}

	/** One of our guns ({@code musket}, {@code blunderbuss}), loaded and ready. */
	public static ItemStack gun(String name) {
		CompoundTag tag = new CompoundTag();
		tag.putString("GunId", OURS + name);
		tag.putString("GunFireMode", "SEMI");
		tag.putInt("GunCurrentAmmoCount", 1);
		return make("modern_kinetic_gun", 1, tag);
	}

	/** Whether {@code stack} is our gun {@code name} ({@code musket}). */
	public static boolean is(ItemStack stack, String name) {
		if (!LOADED || stack.isEmpty() || !stack.is(item("modern_kinetic_gun"))) {
			return false;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && (OURS + name).equals(data.copyTag().getStringOr("GunId", ""));
	}

	/** Whether {@code stack} is one of our bayonet muskets ({@code musket_bayonet_iron}), of any metal. */
	public static boolean bayonet(ItemStack stack) {
		return name(stack).startsWith("musket_bayonet_");
	}

	/** Our gun's name ({@code musket}), or "" for anything else. */
	public static String name(ItemStack stack) {
		if (!LOADED || stack.isEmpty() || !stack.is(item("modern_kinetic_gun"))) {
			return "";
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		String id = data == null ? "" : data.copyTag().getStringOr("GunId", "");
		return id.startsWith(OURS) ? id.substring(OURS.length()) : "";
	}

	/** Rounds in a TaCZ gun {@code stack}: its magazine and the one in its barrel. */
	public static int rounds(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return 0;
		}
		CompoundTag tag = data.copyTag();
		return tag.getIntOr("GunCurrentAmmoCount", 0) + (tag.getBooleanOr("HasBulletInBarrel", false) ? 1 : 0);
	}

	/** Sets the rounds in a TaCZ gun {@code stack}'s magazine to {@code n} (none in its barrel). */
	public static void setRounds(ItemStack stack, int n) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			tag.putInt("GunCurrentAmmoCount", Math.max(0, n));
			tag.remove("HasBulletInBarrel");
		});
	}

	private static ItemStack make(String id, int n, CompoundTag tag) {
		Item item = LOADED ? item(id) : Items.AIR;
		if (item == Items.AIR) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = new ItemStack(item, n);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return stack;
	}

	private static Item item(String id) {
		return BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("tacz", id));
	}
}
