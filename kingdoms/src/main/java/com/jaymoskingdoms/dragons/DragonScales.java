package com.jaymoskingdoms.dragons;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;

/**
 * Dragon scales and the armour made of them (otherworld-5, after the idea of Ice and Fire's dragon scale armour: the idea
 * only, our own build). A wild dragon that falls leaves a few scales of its breath's family, the same families as its
 * bones ({@link Family#of}): ember (fire), rime (frost), venom (acid) and storm (lightning and stone). Four scales make a
 * set of four pieces with the diamond armour's numbers; each piece worn turns a share of its family's breath
 * ({@link #hurt}) and a full set turns it altogether. Ember scales do not burn ("Dragon hide does not burn").
 * The weapons stay the dragon bone tools of Jaymo's Powers. The art is {@code tools/gen_dragon_scales.py}'s.
 */
public final class DragonScales {
	// ================================================================================================================
	// Tuning
	/** What a wild dragon leaves: this many scales at least, and up to this many more. */
	static final int SCALES_LEAST = 3, SCALES_MORE = 2;
	/** The share of its family's breath that each piece worn turns (four pieces turn all of it, and a full set turns it altogether). */
	static final float RESIST_PER_PIECE = 0.15F;
	// ================================================================================================================

	/** The four breath families, as the dragon bones group the species. */
	public enum Family {
		EMBER("ember"), RIME("rime"), VENOM("venom"), STORM("storm");

		public final String id;

		Family(String id) {
			this.id = id;
		}

		/** The family a species' bones and scales belong to: the dragon bones' own grouping (the wyvern breathes acid, so it is venom), the storm one the rest. */
		public static Family of(String species) {
			return switch (species) {
				case "notus", "ignivorus" -> EMBER;
				case "boreas", "atroxiia" -> RIME;
				case "zephyrus", "varasuchus", "wyvern" -> VENOM;
				default -> STORM;
			};
		}
	}

	private static final ArmorType[] TYPES = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	/** The scale of each family. */
	public static final Map<Family, Item> SCALES = new EnumMap<>(Family.class);
	/** The pieces of each family, by type. */
	public static final Map<Family, Map<ArmorType, Item>> PIECES = new EnumMap<>(Family.class);
	/** The family of each piece of armour. */
	private static final Map<Item, Family> FAMILY_OF = new LinkedHashMap<>();

	private DragonScales() {
	}

	static void register() {
		for (Family family : Family.values()) {
			TagKey<Item> mends = TagKey.create(Registries.ITEM, JaymosKingdoms.id(family.id + "_dragon_scales"));
			// (the diamond armour's numbers, its own look: equipment/<family>_scale.json)
			ArmorMaterial material = new ArmorMaterial(ArmorMaterials.DIAMOND.durability(), ArmorMaterials.DIAMOND.defense(),
				ArmorMaterials.DIAMOND.enchantmentValue(), ArmorMaterials.DIAMOND.equipSound(), ArmorMaterials.DIAMOND.toughness(),
				ArmorMaterials.DIAMOND.knockbackResistance(), mends, ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id(family.id + "_scale")));
			SCALES.put(family, item(family.id + "_dragon_scale", props(family)));
			Map<ArmorType, Item> pieces = new LinkedHashMap<>();
			for (ArmorType type : TYPES) {
				Item piece = item(family.id + "_scale_" + type.getName(), props(family).humanoidArmor(material, type));
				pieces.put(type, piece);
				FAMILY_OF.put(piece, family);
			}
			PIECES.put(family, pieces);
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			Item after = Items.NETHERITE_SCRAP;
			for (Item scale : SCALES.values()) {
				output.insertAfter(after, scale);
				after = scale;
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Items.NETHERITE_BOOTS;
			for (Map<ArmorType, Item> set : PIECES.values()) {
				for (Item piece : set.values()) {
					output.insertAfter(after, piece);
					after = piece;
				}
			}
		});
	}

	/** Dragon scale is rare; ember's does not burn in fire or lava. */
	private static Item.Properties props(Family family) {
		Item.Properties properties = new Item.Properties().rarity(Rarity.UNCOMMON);
		return family == Family.EMBER ? properties.fireResistant() : properties;
	}

	private static Item item(String name, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}

	/** How many pieces of {@code family}'s scale armour {@code wearer} has on (0 to 4). */
	public static int worn(LivingEntity wearer, Family family) {
		int n = 0;
		for (EquipmentSlot slot : SLOTS) {
			if (FAMILY_OF.get(wearer.getItemBySlot(slot).getItem()) == family) {
				n++;
			}
		}
		return n;
	}

	/**
	 * A dragon's breath of {@code family} on {@code victim}: hurts as {@link LivingEntity#hurtServer} does, less by each piece
	 * of that family's scale armour worn, and not at all (false, so nothing that goes with the hurt follows: no burning,
	 * chill, poison or shove) if all four are.
	 */
	public static boolean hurt(ServerLevel level, LivingEntity victim, DamageSource source, float damage, Family family) {
		int worn = worn(victim, family);
		if (worn >= SLOTS.length) {
			return false;
		}
		return victim.hurtServer(level, source, damage * (1.0F - RESIST_PER_PIECE * worn));
	}
}
