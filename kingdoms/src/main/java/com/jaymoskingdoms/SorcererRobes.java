package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.FightersGarb;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import org.jspecify.annotations.Nullable;

/**
 * The element robes (RPG classes patch 8, E22: "a light robe set per element"): a light set of four (a hood, a robe, trousers and
 * shoes) for each of the Sorcerer's nine elements with a staff: the Tideweave (water), Loamweave (earth), Windweave (air),
 * Emberweave (fire), Rimeweave (ice), Thunderweave (lightning), Dawnweave (restoration), Graveweave (death) and Bloodweave
 * (blood). Thirty-six pieces.
 * <ul>
 * <li><b>Light armour</b> ({@code jaymoskingdoms:light_armor}), about leather's (1/3/2/1), cloth that mends with string or
 * wool. Sewn at a crafting table from wool and the element's token (the same tokens as its wooden staff: a prismarine shard, a
 * blaze powder...), never from iron.</li>
 * <li><b>A full set of your own element</b> ({@link #full}): a Sorcerer of that element casts its arts {@link #SET_POWER} times
 * as hard and they come back {@link #SET_WAIT} times as soon ({@link ElementArts#castKey}). A wild Sorcerer, whose element
 * changes with every cast, counts any one element's full set.</li>
 * <li>They sit beside the storm's lightning robes ({@code storm.StormGear}): those are a Mage's (lightning spell power, sewn by a
 * tailor), these a Sorcerer's, and their names keep apart (no Stormweave here).</li>
 * </ul>
 * Their pictures, worn layers and raised pieces are {@code tools/rpg_art/robes.py}'s.
 */
public final class SorcererRobes {
	/** The elements with a robe: those with a staff ({@link ElementStaves#ELEMENTS}). */
	static final List<String> ELEMENTS = ElementStaves.ELEMENTS;
	/** The pieces, head to feet. */
	static final String[] PIECES = {"hood", "robe", "trousers", "shoes"};
	private static final ArmorType[] TYPES = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	/** Durability multiplier, defence (boots, legs, chest, helmet) and enchantability: leather's, a little longer-lasting. */
	private static final int DURABILITY = 7, BOOTS = 1, LEGS = 2, CHEST = 3, HELMET = 1, ENCHANT = 15;
	/** A full set of the Sorcerer's own element: how much harder their arts hit, and how much sooner they come back. */
	static final float SET_POWER = 1.1F, SET_WAIT = 0.9F;

	/** Each element's pieces, head to feet. */
	static final Map<String, Item[]> SETS = new LinkedHashMap<>();

	private SorcererRobes() {
	}

	/** {@code <element>_weave_<piece>}. */
	static String name(String element, String piece) {
		return element + "_weave_" + piece;
	}

	static void register() {
		for (String element : ELEMENTS) {
			ArmorMaterial material = new ArmorMaterial(DURABILITY, ArmorMaterials.makeDefense(BOOTS, LEGS, CHEST, HELMET, CHEST), ENCHANT,
				SoundEvents.ARMOR_EQUIP_LEATHER, 0.0F, 0.0F, FightersGarb.REPAIRS,
				ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id(element + "_weave")));
			Item[] set = new Item[PIECES.length];
			for (int i = 0; i < PIECES.length; i++) {
				ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name(element, PIECES[i])));
				set[i] = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).humanoidArmor(material, TYPES[i])));
			}
			SETS.put(element, set);
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Items.LEATHER_BOOTS;
			for (Item[] set : SETS.values()) {
				for (Item item : set) {
					output.insertAfter(after, item);
					after = item;
				}
			}
		});
	}

	/** The element whose full set {@code player} wears, or null. */
	static @Nullable String full(Player player) {
		for (Map.Entry<String, Item[]> e : SETS.entrySet()) {
			boolean all = true;
			for (int i = 0; i < SLOTS.length && all; i++) {
				ItemStack worn = player.getItemBySlot(SLOTS[i]);
				all = worn.is(e.getValue()[i]);
			}
			if (all) {
				return e.getKey();
			}
		}
		return null;
	}

	/** Whether {@code player}, a Sorcerer, wears the full set that answers their {@code element} arts. */
	static boolean dressed(Player player, String element) {
		if (!Classes.is(player, PlayerClass.SORCERER)) {
			return false;
		}
		String set = full(player);
		if (set == null) {
			return false;
		}
		String mine = Classes.optionOf(player, PlayerClass.SORCERER);
		return mine.equals(WildMagic.WILD) ? element.equals(WildMagic.WILD) : set.equals(element) && mine.equals(element);
	}

	/** How much harder {@code player}'s {@code element} arts hit in their robes (1 without). */
	static float power(Player player, String element) {
		return dressed(player, element) ? SET_POWER : 1.0F;
	}

	/** How much sooner they come back (1 without). */
	static float waits(Player player, String element) {
		return dressed(player, element) ? SET_WAIT : 1.0F;
	}
}
