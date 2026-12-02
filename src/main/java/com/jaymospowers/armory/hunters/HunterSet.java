package com.jaymospowers.armory.hunters;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.ArmourWear;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;

/**
 * The three hunter's armour sets (Hunter's Road, patch 8, "E4"), four pieces each: light hunter's leathers, the alchemist's
 * coat and heavy hunter's mail. Each set's bonus grows with how many of its pieces are worn ({@link #worn}); what each gives
 * is in {@link HuntersGear}. Armour points, durability, toughness and enchantability here are the pieces' own; every piece also
 * keeps {@code ArmourWear}'s share of its durability like any armour.
 */
public enum HunterSet {
	// ---- tuning (durability, helmet, chestplate, leggings, boots, enchantability, toughness) ----
	/** Light: a little over studded leather. */
	LEATHERS("hunters_leathers", 12, 1, 4, 3, 1, 15, 0.5F, SoundEvents.ARMOR_EQUIP_LEATHER),
	/** Cloth and hide: thin, but it takes enchanting well. */
	COAT("alchemists_coat", 9, 1, 3, 2, 1, 20, 0.0F, SoundEvents.ARMOR_EQUIP_LEATHER),
	/** Heavy: a little over iron. */
	MAIL("hunters_mail", 24, 3, 7, 5, 2, 10, 1.0F, SoundEvents.ARMOR_EQUIP_CHAIN);

	/** The four slots, in the order {@link #pieces} lists them. */
	public static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	public static final ArmorType[] TYPES = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
	public static final String[] NAMES = {"helmet", "chestplate", "leggings", "boots"};

	public final String id;
	/** What mends it at an anvil: the tag {@code jaymospowers:repairs_<id>_armor}. */
	public final TagKey<Item> repairs;
	public final ArmorMaterial material;
	/** Helmet, chestplate, leggings, boots (set by {@link HuntersGear#init}). */
	public final Item[] pieces = new Item[4];

	HunterSet(String id, int durability, int helmet, int chest, int legs, int boots, int enchantability, float toughness,
		Holder<SoundEvent> sound) {
		this.id = id;
		this.repairs = TagKey.create(Registries.ITEM, JaymosPowers.id("repairs_" + id + "_armor"));
		Map<ArmorType, Integer> defense = new EnumMap<>(ArmorType.class);
		defense.put(ArmorType.HELMET, helmet);
		defense.put(ArmorType.CHESTPLATE, chest);
		defense.put(ArmorType.LEGGINGS, legs);
		defense.put(ArmorType.BOOTS, boots);
		defense.put(ArmorType.BODY, chest);
		ResourceKey<EquipmentAsset> asset = ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosPowers.id(id));
		this.material = new ArmorMaterial(durability, defense, enchantability, sound, toughness, 0.0F, this.repairs, asset);
	}

	/** How many pieces of this set {@code entity} wears whole (0 to 4); a worn-out piece does nothing. */
	public int worn(LivingEntity entity) {
		int count = 0;
		for (int i = 0; i < 4; i++) {
			Item piece = this.pieces[i];
			ItemStack stack = entity.getItemBySlot(SLOTS[i]);
			if (piece != null && stack.is(piece) && !ArmourWear.broken(stack)) {
				count++;
			}
		}
		return count;
	}
}
