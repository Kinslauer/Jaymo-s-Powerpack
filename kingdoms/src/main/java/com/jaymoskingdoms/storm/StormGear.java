package com.jaymoskingdoms.storm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SmithingTemplateItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.spell_engine.api.spell.SpellDataComponents;
import net.spell_engine.api.spell.container.SpellContainers;
import net.spell_engine.rpg_series.config.ArmorSetConfig;
import net.spell_engine.rpg_series.item.Armor;
import net.spell_engine.rpg_series.item.Equipment;
import net.spell_engine.rpg_series.item.Weapon;
import net.spell_engine.rpg_series.item.Weapons;
import net.spell_power.api.SpellSchools;
import org.jspecify.annotations.Nullable;

/**
 * The storm's robes and its two great staves. Ported from Stormcaller's StormcallerItems (MIT, Drehverschluss), with its
 * art and numbers. Spell Engine only.
 * <ul>
 * <li><b>Lightning robes</b> and <b>netherite lightning robes</b>: each piece +25% (+30%) lightning spell power and +2%
 * (+3%) shock chance, armour 1/3/2/1. A tailor sews the plain ones ({@code TailorWear}), with copper for thread; the
 * netherite ones are a smithing upgrade.</li>
 * <li><b>Fulgurite</b> and <b>Stormweave robes</b>: +35% and +4% a piece, and a set bonus each
 * ({@code data/jaymoskingdoms/equipment_set}): Fulgurite's 2 pieces +10% lightning spell power, 4 pieces Chain Lightning one
 * more jump and 10% harder; Stormweave's 2 pieces +5% shock chance, 4 pieces Thunderstorm 2 seconds longer and a block
 * wider. Smithed from a lightning robe with the Stormbringer upgrade template and a Stormbringer's lost (Fulgurite) or
 * forgotten (Stormweave) crystal, which are only found ({@link StormLoot}).</li>
 * <li><b>Stormbringer Staff</b>: tier 5, +10 lightning spell power, Lightning Bolt and Ball Lightning
 * ({@link BallLightning}), and the passive Skyfall (a bolt from the sky on a shocked foe). One a world
 * ({@link StormLoot}).</li>
 * <li><b>Amber Lightning Staff</b>: tier 4, Lightning Bolt and the passive Stored Charge ({@link StoredCharge}); made of
 * amber and aeternium ({@link Amber}).</li>
 * </ul>
 * The robes' looks are Stormcaller's geo models, drawn by the Armor Model API ({@code client.storm.StormClient}).
 */
public final class StormGear {
	public static final String STORMBRINGER = "staff_stormbringer", AMBER_STAFF = "staff_amber_lightning";
	static final String[] ROBES = {"lightning_robe", "netherite_lightning_robe", "fulgurite_robe", "stormweave_robe"};
	/** Each robe's lightning spell power and shock chance a piece. */
	static final float[] ROBE_POWER = {0.25F, 0.3F, 0.35F, 0.35F}, ROBE_SHOCK = {0.02F, 0.03F, 0.04F, 0.04F};
	static final int[] ROBE_DURABILITY = {20, 30, 40, 40}, ROBE_ENCHANTABILITY = {10, 15, 18, 18};
	/** Armour of the hat, the top, the bottom and the boots. */
	static final int HEAD = 1, CHEST = 3, LEGS = 2, FEET = 1;
	static final float STORMBRINGER_POWER = 10.0F;
	public static final TagKey<Item> AMBER_REPAIR = TagKey.create(Registries.ITEM, StormSpells.id("repairs_amber_staff"));

	private static final Map<String, Weapon.Entry> STAVES = new HashMap<>();
	private static final List<Armor.Set<?>> SETS = new ArrayList<>();
	public static @Nullable Item TEMPLATE, LOST_CRYSTAL, FORGOTTEN_CRYSTAL;

	private StormGear() {
	}

	static void register() {
		List<Identifier> lightning = List.of(SpellSchools.LIGHTNING.id);
		Identifier bolt = StormSpells.id(StormSpells.LIGHTNING_BOLT);
		Weapon.Entry amber = Weapons.damageStaff("jaymoskingdoms", AMBER_STAFF, Equipment.Tier.TIER_4, AMBER_REPAIR, lightning)
			.spellContainer(SpellContainers.forMagicWeapon().withSpellId(bolt))
			.withAdditionalSpell(StormSpells.id("stored_charge").toString());
		Weapon.Entry stormbringer = Weapons.damageStaff("jaymoskingdoms", STORMBRINGER, Equipment.Tier.TIER_5, ItemTags.NETHERITE_TOOL_MATERIALS, lightning)
			.spellContainer(SpellContainers.forMagicWeapon().withSpellId(bolt))
			.withAdditionalSpell(StormSpells.id(BallLightning.STAFF_SPELL).toString())
			.withAdditionalSpell(StormSpells.id("skyfall").toString());
		for (net.spell_engine.rpg_series.config.AttributeModifier attribute : stormbringer.defaults().attributes) {
			if (SpellSchools.LIGHTNING.id.toString().equals(attribute.attribute)) {
				attribute.value = STORMBRINGER_POWER;
			}
		}
		stormbringer.rarity = Rarity.RARE;
		Weapon.register(new HashMap<>(), List.of(amber, stormbringer), CreativeModeTabs.COMBAT);
		STAVES.put(AMBER_STAFF, amber);
		STAVES.put(STORMBRINGER, stormbringer);

		Holder<SoundEvent> sound = BuiltInRegistries.SOUND_EVENT.get(Identifier.fromNamespaceAndPath("wizards", "wizard_robes_equip"))
			.<Holder<SoundEvent>>map(h -> h).orElse(SoundEvents.ARMOR_EQUIP_LEATHER);
		List<Armor.Entry> robes = new ArrayList<>();
		for (int i = 0; i < ROBES.length; i++) {
			TagKey<Item> repair = i == 0 ? ItemTags.WOOL : ItemTags.REPAIRS_NETHERITE_ARMOR;
			ArmorMaterial material = material(ROBES[i], ROBE_DURABILITY[i], ROBE_ENCHANTABILITY[i], sound, repair);
			Identifier id = StormSpells.id(ROBES[i]);
			Armor.Entry entry = i < 2
				? Armor.Entry.create(material, id, ROBE_DURABILITY[i], Armor.CustomItem::new, defaults(i), Equipment.LootProperties.EMPTY)
				: Armor.Entry.create(material, id, ROBE_DURABILITY[i], Armor.CustomItem::new, defaults(i), Equipment.LootProperties.EMPTY,
					setOf(StormSpells.id(i == 2 ? "fulgurite" : "stormweave")));
			robes.add(entry);
		}
		Armor.register(new HashMap<>(), robes, CreativeModeTabs.COMBAT);
		for (Armor.Entry entry : robes) {
			SETS.add(entry.armorSet());
		}
		// the robes' spell power is Spell Power's attribute, which it may register after this: set again once all is started
		ServerLifecycleEvents.SERVER_STARTING.register(server -> reapply());

		TEMPLATE = item("stormbringer_upgrade_smithing_template", properties -> new SmithingTemplateItem(
			text("applies_to", ChatFormatting.BLUE), text("ingredients", ChatFormatting.BLUE), text("base_slot_description", null),
			text("additions_slot_description", null),
			List.of(Identifier.withDefaultNamespace("container/slot/helmet"), Identifier.withDefaultNamespace("container/slot/chestplate"),
				Identifier.withDefaultNamespace("container/slot/leggings"), Identifier.withDefaultNamespace("container/slot/boots")),
			List.of(Identifier.withDefaultNamespace("container/slot/amethyst_shard")), properties.rarity(Rarity.UNCOMMON)));
		LOST_CRYSTAL = item("stormbringers_lost_crystal", properties -> new Item(properties.rarity(Rarity.EPIC).fireResistant()));
		FORGOTTEN_CRYSTAL = item("stormbringers_forgotten_crystal", properties -> new Item(properties.rarity(Rarity.EPIC).fireResistant()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.accept(TEMPLATE);
			output.accept(LOST_CRYSTAL);
			output.accept(FORGOTTEN_CRYSTAL);
		});
	}

	/** The registered staff {@code name} ({@link #STORMBRINGER}, {@link #AMBER_STAFF}), or null. */
	public static @Nullable Item staff(String name) {
		Weapon.Entry entry = STAVES.get(name);
		return entry == null ? null : entry.item();
	}

	/** Every robe piece, all four sets. */
	public static List<Item> robes() {
		List<Item> out = new ArrayList<>();
		for (Armor.Set<?> set : SETS) {
			out.addAll(set.pieces());
		}
		return out;
	}

	/** The pieces of robe {@code name} (one of {@link #ROBES}), head to feet, or empty. */
	public static List<Item> robe(String name) {
		for (Armor.Set<?> set : SETS) {
			if (set.name.equals(name)) {
				return new ArrayList<Item>(set.pieces());
			}
		}
		return List.of();
	}

	private static ArmorMaterial material(String name, int durability, int enchantability, Holder<SoundEvent> sound, TagKey<Item> repair) {
		ResourceKey<EquipmentAsset> asset = ResourceKey.create(EquipmentAssets.ROOT_ID, StormSpells.id(name));
		return new ArmorMaterial(durability, Map.of(ArmorType.HELMET, HEAD, ArmorType.CHESTPLATE, CHEST, ArmorType.LEGGINGS, LEGS,
			ArmorType.BOOTS, FEET), enchantability, sound, 0.0F, 0.0F, repair, asset);
	}

	private static ArmorSetConfig defaults(int robe) {
		return ArmorSetConfig.with(piece(HEAD, robe), piece(CHEST, robe), piece(LEGS, robe), piece(FEET, robe));
	}

	private static ArmorSetConfig.Piece piece(int armor, int robe) {
		return new ArmorSetConfig.Piece(armor).addAll(List.of(
			net.spell_engine.rpg_series.config.AttributeModifier.multiply(SpellSchools.LIGHTNING.id, ROBE_POWER[robe]),
			net.spell_engine.rpg_series.config.AttributeModifier.multiply(StormSpells.id("shock_chance"),
				ROBE_SHOCK[robe])));
	}

	private static Armor.ItemSettingsTweaker setOf(Identifier set) {
		return Armor.ItemSettingsTweaker.standard(settings -> settings.component(SpellDataComponents.EQUIPMENT_SET, set)
			.component(DataComponents.RARITY, Rarity.RARE));
	}

	/**
	 * Every robe piece's attributes, built again: its armour, its lightning spell power and its shock chance. Spell Engine
	 * built them as the robes were registered, which may have been before Spell Power's attribute was there.
	 */
	static void reapply() {
		Holder<Attribute> power = StormSpells.lightningPower();
		for (int i = 0; i < SETS.size() && i < ROBES.length; i++) {
			for (Item item : SETS.get(i).pieces()) {
				if (!(item instanceof Armor.CustomItem piece)) {
					continue;
				}
				EquipmentSlotGroup slot = EquipmentSlotGroup.bySlot(piece.getSlotType());
				int armor = switch (piece.getType()) {
					case HELMET -> HEAD;
					case CHESTPLATE -> CHEST;
					case LEGGINGS -> LEGS;
					default -> FEET;
				};
				String key = ROBES[i] + "_" + piece.getType().getName();
				ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder()
					.add(Attributes.ARMOR, new AttributeModifier(StormSpells.id(key + "_armor"), armor, AttributeModifier.Operation.ADD_VALUE), slot)
					.add(StormAttributes.SHOCK_CHANCE, new AttributeModifier(StormSpells.id(key + "_shock"), ROBE_SHOCK[i],
						AttributeModifier.Operation.ADD_MULTIPLIED_BASE), slot);
				if (power != null) {
					builder.add(power, new AttributeModifier(StormSpells.id(key + "_lightning"), ROBE_POWER[i], AttributeModifier.Operation.ADD_MULTIPLIED_BASE), slot);
				}
				piece.setAttributes(builder.build());
			}
		}
	}

	private static Item item(String name, java.util.function.Function<Item.Properties, Item> make) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, StormSpells.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(new Item.Properties().setId(key)));
	}

	/** {@code item.jaymoskingdoms.smithing_template.stormbringer_upgrade.<part>}, as the netherite template's. */
	private static Component text(String part, @Nullable ChatFormatting style) {
		Component text = Component.translatable("item.jaymoskingdoms.smithing_template.stormbringer_upgrade." + part);
		return style == null ? text : text.copy().withStyle(style);
	}
}
