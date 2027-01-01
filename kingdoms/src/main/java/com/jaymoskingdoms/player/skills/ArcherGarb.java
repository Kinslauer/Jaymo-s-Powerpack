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
 * The archer crossroads' three sets (RPG classes patch 5, A16), one for each way ({@link ArcherWays}), four pieces each (head, body,
 * legs, feet), made at a crafting table (data recipes). Anyone may wear them; they are cut for a bow, not for the front line.
 * <ul>
 * <li>the <b>bounty hunter's leathers</b>: a wide hat, a long coat, breeches and boots. Light armour, about leather's.</li>
 * <li>the <b>frost tracker's furs</b>: a fur hood, a parka, fur-lined leggings and mukluks. Light armour, a little over leather's.</li>
 * <li>the <b>war bowman's brigandine</b>: a sallet, a studded brigandine, padded chausses and boots. Medium armour, between chainmail
 * and iron: in neither {@code jaymoskingdoms:light_armor} nor {@code jaymoskingdoms:heavy_armor}, so it neither slows like plate
 * nor counts as light for a Thief's or a Marksman's bonus.</li>
 * </ul>
 * Their pictures, worn layers and raised pieces (drawn by the client's {@code ArmoryLayer}) come from
 * {@code tools/rpg_art/archers.py}.
 */
public final class ArcherGarb {
	/** The leathers: durability multiplier, defence (boots, legs, chest, helmet), toughness, enchantability (leather: 5, 1/2/3/1, 15). */
	private static final int LEATHERS_DURABILITY = 7, LEATHERS_BOOTS = 1, LEATHERS_LEGS = 2, LEATHERS_CHEST = 3, LEATHERS_HELMET = 1,
		LEATHERS_ENCHANT = 15;
	/** The furs: a little longer-lasting, more over the body. */
	private static final int FURS_DURABILITY = 8, FURS_BOOTS = 1, FURS_LEGS = 2, FURS_CHEST = 4, FURS_HELMET = 2, FURS_ENCHANT = 13;
	/** The brigandine: between chainmail (15, 1/4/5/2) and iron (15, 2/5/6/2). */
	private static final int BRIG_DURABILITY = 15, BRIG_BOOTS = 2, BRIG_LEGS = 4, BRIG_CHEST = 5, BRIG_HELMET = 2, BRIG_ENCHANT = 11;
	private static final float BRIG_TOUGHNESS = 0.5F;

	/** What mends them: leather for the leathers, hides and wool for the furs, iron nuggets for the brigandine. */
	static final TagKey<Item> LEATHERS_REPAIRS = tag("bounty_leathers_repairs"), FURS_REPAIRS = tag("frost_furs_repairs"),
		BRIG_REPAIRS = tag("bowman_brigandine_repairs");
	static final ArmorMaterial LEATHERS = material(LEATHERS_DURABILITY, LEATHERS_BOOTS, LEATHERS_LEGS, LEATHERS_CHEST, LEATHERS_HELMET, LEATHERS_ENCHANT,
		0.0F, LEATHERS_REPAIRS, "bounty_leathers");
	static final ArmorMaterial FURS = material(FURS_DURABILITY, FURS_BOOTS, FURS_LEGS, FURS_CHEST, FURS_HELMET, FURS_ENCHANT, 0.0F, FURS_REPAIRS,
		"frost_furs");
	static final ArmorMaterial BRIG = material(BRIG_DURABILITY, BRIG_BOOTS, BRIG_LEGS, BRIG_CHEST, BRIG_HELMET, BRIG_ENCHANT, BRIG_TOUGHNESS, BRIG_REPAIRS,
		"bowman_brigandine");

	/** Head, chest, legs, feet. */
	public static final Item[] LEATHERS_SET = new Item[4], FURS_SET = new Item[4], BRIG_SET = new Item[4];
	private static final ArmorType[] TYPES = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
	static final String[] LEATHERS_NAMES = {"bounty_hat", "bounty_longcoat", "bounty_breeches", "bounty_boots"},
		FURS_NAMES = {"frost_hood", "frost_parka", "frost_leggings", "frost_mukluks"},
		BRIG_NAMES = {"bowman_sallet", "bowman_brigandine", "bowman_chausses", "bowman_boots"};

	private ArcherGarb() {
	}

	private static TagKey<Item> tag(String name) {
		return TagKey.create(Registries.ITEM, JaymosKingdoms.id(name));
	}

	private static ArmorMaterial material(int durability, int boots, int legs, int chest, int helmet, int enchant, float toughness, TagKey<Item> repairs,
		String asset) {
		return new ArmorMaterial(durability, ArmorMaterials.makeDefense(boots, legs, chest, helmet, chest), enchant,
			toughness > 0.0F ? SoundEvents.ARMOR_EQUIP_CHAIN : SoundEvents.ARMOR_EQUIP_LEATHER, toughness, 0.0F, repairs,
			ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id(asset)));
	}

	public static void register() {
		for (int i = 0; i < TYPES.length; i++) {
			LEATHERS_SET[i] = piece(LEATHERS_NAMES[i], LEATHERS, TYPES[i]);
			FURS_SET[i] = piece(FURS_NAMES[i], FURS, TYPES[i]);
			BRIG_SET[i] = piece(BRIG_NAMES[i], BRIG, TYPES[i]);
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Items.CHAINMAIL_BOOTS;
			for (Item[] set : List.of(LEATHERS_SET, FURS_SET, BRIG_SET)) {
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
