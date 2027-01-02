package com.jaymoskingdoms.seas;

import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

/**
 * The captains' cocked hats: a navy captain's in blue, a pirate's in black, a merchant's or whaler's master's in brown. They used to
 * be painted on their clothes; now each wears one on the head, so it can be knocked off and picked up (Powers' {@code Hats}), and yours
 * to wear once it is. Made with their models by {@code kingdoms/tools/gen_captains_hats.py}.
 */
public final class ShipHats {
	/** On a captain who has had their hat: one who loses it goes without until they pick it up. */
	static final String TAG = "jaymoskingdoms.captains_hat";

	public static Item SEA_CAPTAIN, PIRATE_CAPTAIN, MASTER;

	private ShipHats() {
	}

	public static void register() {
		SEA_CAPTAIN = hat("sea_captains_hat");
		PIRATE_CAPTAIN = hat("pirate_captains_hat");
		MASTER = hat("masters_hat");
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			output.accept(SEA_CAPTAIN);
			output.accept(PIRATE_CAPTAIN);
			output.accept(MASTER);
		});
	}

	private static Item hat(String id) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1).component(DataComponents.EQUIPPABLE,
			Equippable.builder(EquipmentSlot.HEAD).setEquipSound(SoundEvents.ARMOR_EQUIP_LEATHER).build())));
	}

	/** {@code who} is in {@code clothes} ({@code Uniforms}): a captain's go with a captain's hat, the once. */
	public static void fit(Mob who, String clothes) {
		Item hat = clothes == null ? null : clothes.contains("crew/sea_captain") ? SEA_CAPTAIN : clothes.contains("crew/pirate_captain") ? PIRATE_CAPTAIN
			: clothes.contains("crew/master") ? MASTER : null;
		if (hat != null && who.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && who.addTag(TAG)) {
			who.setItemSlot(EquipmentSlot.HEAD, new ItemStack(hat));
		}
	}
}
