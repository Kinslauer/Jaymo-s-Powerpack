package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;

/**
 * Northman furs (RPG classes patch 3, B9; Andy, 2026-12-02: "I intended for brute to be a berserker type"): the berserker's own
 * light armour, two sets of four (cap or helm, coat or jerkin, breeches or leggings, boots), sewn at a crafting table as the other
 * light sets and the knitted clothes are (data recipes): the <b>fur</b> set from furs and leather, the <b>bone</b> set from bone and
 * leather. Their armour sits between leather's and chainmail's. They are light armour ({@code jaymoskingdoms:light_armor}), so they
 * weigh nothing on a Brute ({@link ClassPerks}: the Brute feels heavy armour twice over); a Juggernaut keeps their plate, which the
 * rage makes weightless as before ({@link Fury#weightless}). The fur set keeps the cold off (Kitchen's {@code warm_clothing}).
 * A Brute in all four pieces (either set, or a mix) builds Rage {@link #RAGE_FILL} times as fast ({@link Fury#fillRate}).
 * Their pictures, worn layers and raised pieces (drawn by the client's {@code ArmoryLayer}) come from
 * {@code tools/rpg_art/berserker.py}.
 */
public final class NorthmanFurs {
	/** Fur: durability multiplier, defence (boots, legs, chest, helmet), enchantability (leather 5 and 1/2/3/1; chainmail 15 and 1/4/5/2). */
	private static final int FUR_DURABILITY = 8, FUR_BOOTS = 1, FUR_LEGS = 3, FUR_CHEST = 4, FUR_HELMET = 1, FUR_ENCHANT = 14;
	/** Bone: a little harder than fur, a little less kind to enchanting. */
	private static final int BONE_DURABILITY = 11, BONE_BOOTS = 1, BONE_LEGS = 3, BONE_CHEST = 5, BONE_HELMET = 2, BONE_ENCHANT = 11;
	/** Bone's toughness. */
	private static final float BONE_TOUGHNESS = 0.5F;
	/** A Brute in all four pieces: how many times as fast the Rage builds. */
	static final float RAGE_FILL = 1.2F;

	static final TagKey<Item> FURS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("furs")),
		BONE_REPAIRS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("bone_repairs"));
	static final ArmorMaterial FUR = new ArmorMaterial(FUR_DURABILITY, ArmorMaterials.makeDefense(FUR_BOOTS, FUR_LEGS, FUR_CHEST, FUR_HELMET, FUR_CHEST),
		FUR_ENCHANT, SoundEvents.ARMOR_EQUIP_LEATHER, 0.0F, 0.0F, FURS, ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id("northman_fur")));
	static final ArmorMaterial BONE = new ArmorMaterial(BONE_DURABILITY, ArmorMaterials.makeDefense(BONE_BOOTS, BONE_LEGS, BONE_CHEST, BONE_HELMET,
		BONE_CHEST), BONE_ENCHANT, SoundEvents.ARMOR_EQUIP_TURTLE, BONE_TOUGHNESS, 0.0F, BONE_REPAIRS,
		ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id("northman_bone")));

	/** Head, chest, legs, feet. */
	public static final Item[] FUR_SET = new Item[4], BONE_SET = new Item[4];
	private static final ArmorType[] TYPES = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
	private static final String[] FUR_NAMES = {"northman_fur_cap", "northman_fur_coat", "northman_fur_breeches", "northman_fur_boots"},
		BONE_NAMES = {"northman_bone_helm", "northman_bone_jerkin", "northman_bone_leggings", "northman_bone_boots"};
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private NorthmanFurs() {
	}

	public static void register() {
		for (int i = 0; i < TYPES.length; i++) {
			FUR_SET[i] = piece(FUR_NAMES[i], FUR, TYPES[i]);
			BONE_SET[i] = piece(BONE_NAMES[i], BONE, TYPES[i]);
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Items.LEATHER_BOOTS;
			for (Item[] set : List.of(FUR_SET, BONE_SET)) {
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

	/** Whether {@code item} is a piece of either set. */
	static boolean piece(Item item) {
		for (int i = 0; i < SLOTS.length; i++) {
			if (item == FUR_SET[i] || item == BONE_SET[i]) {
				return true;
			}
		}
		return false;
	}

	/** A Brute in all four Northman pieces: how many times as fast their Rage builds (1 otherwise). */
	static float rageFill(Player brute) {
		if (FUR_SET[0] == null || !Classes.is(brute, PlayerClass.BRUTE)) {
			return 1.0F;
		}
		for (EquipmentSlot slot : SLOTS) {
			if (!piece(brute.getItemBySlot(slot).getItem())) {
				return 1.0F;
			}
		}
		return RAGE_FILL;
	}
}
