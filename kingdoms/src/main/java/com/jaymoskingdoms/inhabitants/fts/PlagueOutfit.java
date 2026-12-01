package com.jaymoskingdoms.inhabitants.fts;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;

/**
 * The plague doctor's outfit (Hunter's Road, patch 8, "T-E1"): hood, coat, leggings and boots of toxin-hardened leather, worn
 * as the same hooded, beaked look as the plague doctor's mask ({@link PlagueDoctorMask}), drawn by GeckoLib's armour renderer
 * from {@code geckolib/models/item/plague_doctor_armor.geo.json} (our own models: the mask's art is From the Shadows
 * Reborn's, AGPL v3, see licenses/from-the-shadows/). "Bad effects shorter per piece worn": each piece cuts the time of every
 * harmful effect that is put on its wearer by {@link #LEATHER_CUT}, the netherite-grade set ({@code _netherite}, a smithing
 * upgrade of each piece with a netherite ingot) by {@link #NETHERITE_CUT} (a mixed set adds each piece's own share; see
 * {@code PlagueOutfitEffectMixin}). The leather pieces are made from vanilla leather armour and suspicious cloth.
 */
public final class PlagueOutfit {
	// ---- tuning ----
	/** The share of a bad effect's time each piece worn cuts: toxin-hardened leather's and the netherite grade's. */
	public static final float LEATHER_CUT = 0.10F, NETHERITE_CUT = 0.15F;
	/** Durability factor (times the slot's vanilla factor), armour points helmet/chest/leggings/boots and toughness: leather grade, netherite grade. */
	static final int LEATHER_DURABILITY = 12, NETHERITE_DURABILITY = 37;
	static final int[] LEATHER_ARMOR = {2, 4, 3, 2}, NETHERITE_ARMOR = {3, 8, 6, 3};
	static final float LEATHER_TOUGHNESS = 0.0F, NETHERITE_TOUGHNESS = 3.0F, NETHERITE_KNOCKBACK = 0.1F;
	static final int LEATHER_ENCHANTABILITY = 15, NETHERITE_ENCHANTABILITY = 15;
	/** The vanilla durability factors: helmet, chestplate, leggings, boots. */
	static final int[] SLOT_FACTOR = {11, 16, 15, 13};
	static final String[] NAMES = {"hood", "coat", "leggings", "boots"};
	static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	/** The four leather-grade pieces and the four netherite-grade ones: hood, coat, leggings, boots. */
	public static final GearArmour[] LEATHER = new GearArmour[4], NETHERITE = new GearArmour[4];
	private static final Map<Item, Float> CUTS = new HashMap<>();

	private PlagueOutfit() {
	}

	static void register() {
		for (int i = 0; i < 4; i++) {
			LEATHER[i] = piece("plague_doctor_" + NAMES[i], "plague_doctor_armor", i, LEATHER_ARMOR[i], LEATHER_DURABILITY, LEATHER_TOUGHNESS, 0.0F,
				LEATHER_ENCHANTABILITY, false, SoundEvents.ARMOR_EQUIP_LEATHER, Fts.SUSPICIOUS_CLOTH);
			NETHERITE[i] = piece("plague_doctor_" + NAMES[i] + "_netherite", "plague_doctor_armor_netherite", i, NETHERITE_ARMOR[i], NETHERITE_DURABILITY,
				NETHERITE_TOUGHNESS, NETHERITE_KNOCKBACK, NETHERITE_ENCHANTABILITY, true, SoundEvents.ARMOR_EQUIP_NETHERITE, Items.NETHERITE_INGOT);
			CUTS.put(LEATHER[i], LEATHER_CUT);
			CUTS.put(NETHERITE[i], NETHERITE_CUT);
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Fts.PLAGUE_DOCTOR_MASK;
			for (int i = 0; i < 4; i++) {
				output.insertAfter(after, LEATHER[i]);
				after = LEATHER[i];
			}
			for (int i = 0; i < 4; i++) {
				output.insertAfter(after, NETHERITE[i]);
				after = NETHERITE[i];
			}
		});
	}

	private static GearArmour piece(String name, String asset, int index, int armor, int durability, float toughness, float knockback, int enchantability,
		boolean fireproof, net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound, Item repair) {
		Identifier id = JaymosKingdoms.id(name);
		EquipmentSlot slot = SLOTS[index];
		EquipmentSlotGroup group = EquipmentSlotGroup.bySlot(slot);
		ItemAttributeModifiers.Builder attributes = ItemAttributeModifiers.builder()
			.add(Attributes.ARMOR, new AttributeModifier(id, armor, AttributeModifier.Operation.ADD_VALUE), group);
		if (toughness > 0.0F) {
			attributes.add(Attributes.ARMOR_TOUGHNESS, new AttributeModifier(id, toughness, AttributeModifier.Operation.ADD_VALUE), group);
		}
		if (knockback > 0.0F) {
			attributes.add(Attributes.KNOCKBACK_RESISTANCE, new AttributeModifier(id, knockback, AttributeModifier.Operation.ADD_VALUE), group);
		}
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
		Item.Properties props = new Item.Properties().setId(key).rarity(fireproof ? Rarity.RARE : Rarity.UNCOMMON).durability(durability * SLOT_FACTOR[index])
			.enchantable(enchantability).attributes(attributes.build())
			.component(DataComponents.EQUIPPABLE, Equippable.builder(slot).setEquipSound(sound)
				.setAsset(ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id(asset))).build())
			.repairable(repair);
		if (fireproof) {
			props.fireResistant();
		}
		return Registry.register(BuiltInRegistries.ITEM, key, new GearArmour(props, "tooltip.jaymoskingdoms." + (fireproof ? "plague_outfit_netherite" : "plague_outfit")));
	}

	/** The share of a bad effect's time {@code body}'s plague doctor's outfit cuts (0 to 0.6): each piece worn, whole, its own cut. */
	public static float cut(LivingEntity body) {
		float cut = 0.0F;
		for (EquipmentSlot slot : SLOTS) {
			ItemStack stack = body.getItemBySlot(slot);
			Float piece = stack.isEmpty() ? null : CUTS.get(stack.getItem());
			if (piece != null && !stack.isBroken()) {
				cut += piece;
			}
		}
		return cut;
	}

	/** {@code effect} as it goes on {@code body}: a harmful one with a set time is shortened by the outfit ({@link #cut}). */
	public static MobEffectInstance shortened(LivingEntity body, MobEffectInstance effect) {
		if (effect.isInfiniteDuration() || effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL) {
			return effect;
		}
		float cut = cut(body);
		return cut <= 0.0F ? effect : effect.withScaledDuration(1.0F - cut);
	}
}
