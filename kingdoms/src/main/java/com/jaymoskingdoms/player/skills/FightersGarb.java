package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;

/**
 * The light fighter's garb (RPG classes patch 4, F9; Andy, 2026-12-02: the Forcemaster "should extend out of monk"): three light sets
 * of four (head, body, legs, feet) for a fighter who wants to move, sewn at a crafting table (data recipes) from string, leather and
 * wool:
 * <ul>
 * <li>the <b>wraps</b>: cloth bound round brow, chest, shins and feet;</li>
 * <li>the <b>wanderer's robe</b>: a cowl, a long robe, loose trousers and sandals;</li>
 * <li>the <b>sashed jacket</b>: a headband, a wrapped jacket tied with a red sash, trousers and cloth shoes.</li>
 * </ul>
 * Their armour is about leather's. They are light armour ({@code jaymoskingdoms:light_armor}), never heavy, so a Monk keeps their fist
 * harm in them ({@link ClassPerks} counts a Monk's plate by {@code jaymoskingdoms:heavy_armor} alone). Their pictures, worn layers
 * and raised pieces (drawn by the client's {@code ArmoryLayer}) come from {@code tools/rpg_art/force.py}.
 */
public final class FightersGarb {
	/** The wraps: durability multiplier, defence (boots, legs, chest, helmet), enchantability (leather: 5, 1/2/3/1, 15). */
	private static final int WRAP_DURABILITY = 6, WRAP_BOOTS = 1, WRAP_LEGS = 2, WRAP_CHEST = 3, WRAP_HELMET = 1, WRAP_ENCHANT = 15;
	/** The robe: a little longer-lasting, more over the body. */
	private static final int ROBE_DURABILITY = 7, ROBE_BOOTS = 1, ROBE_LEGS = 2, ROBE_CHEST = 4, ROBE_HELMET = 1, ROBE_ENCHANT = 14;
	/** The sashed jacket: more over the legs. */
	private static final int SASH_DURABILITY = 7, SASH_BOOTS = 1, SASH_LEGS = 3, SASH_CHEST = 3, SASH_HELMET = 1, SASH_ENCHANT = 14;

	/** What mends them: string and wool. */
	public static final TagKey<Item> REPAIRS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("garb_repairs"));
	static final ArmorMaterial WRAPS = material(WRAP_DURABILITY, WRAP_BOOTS, WRAP_LEGS, WRAP_CHEST, WRAP_HELMET, WRAP_ENCHANT, "fighters_wraps");
	static final ArmorMaterial ROBE = material(ROBE_DURABILITY, ROBE_BOOTS, ROBE_LEGS, ROBE_CHEST, ROBE_HELMET, ROBE_ENCHANT, "wanderers_robe");
	static final ArmorMaterial SASH = material(SASH_DURABILITY, SASH_BOOTS, SASH_LEGS, SASH_CHEST, SASH_HELMET, SASH_ENCHANT, "sashed_jacket");

	/** Head, chest, legs, feet. */
	public static final Item[] WRAP_SET = new Item[4], ROBE_SET = new Item[4], SASH_SET = new Item[4];
	private static final ArmorType[] TYPES = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
	static final String[] WRAP_NAMES = {"brow_wrap", "chest_wraps", "shin_wraps", "foot_wraps"},
		ROBE_NAMES = {"wanderers_cowl", "wanderers_robe", "wanderers_trousers", "wanderers_sandals"},
		SASH_NAMES = {"sparring_headband", "sashed_jacket", "sashed_trousers", "sparring_shoes"};

	private FightersGarb() {
	}

	private static ArmorMaterial material(int durability, int boots, int legs, int chest, int helmet, int enchant, String asset) {
		return new ArmorMaterial(durability, ArmorMaterials.makeDefense(boots, legs, chest, helmet, chest), enchant, SoundEvents.ARMOR_EQUIP_LEATHER,
			0.0F, 0.0F, REPAIRS, ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id(asset)));
	}

	public static void register() {
		for (int i = 0; i < TYPES.length; i++) {
			WRAP_SET[i] = piece(WRAP_NAMES[i], WRAPS, TYPES[i]);
			ROBE_SET[i] = piece(ROBE_NAMES[i], ROBE, TYPES[i]);
			SASH_SET[i] = piece(SASH_NAMES[i], SASH, TYPES[i]);
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Items.LEATHER_BOOTS;
			for (Item[] set : List.of(WRAP_SET, ROBE_SET, SASH_SET)) {
				for (Item item : set) {
					output.insertAfter(after, item);
					after = item;
				}
			}
		});
	}

	private static Item piece(String id, ArmorMaterial material, ArmorType type) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).humanoidArmor(material, type)));
	}
}
