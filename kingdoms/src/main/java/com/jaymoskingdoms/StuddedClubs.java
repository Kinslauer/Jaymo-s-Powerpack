package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.RaidingAxes;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ToolMaterial;

/**
 * Studded clubs (Andy's pick fg-clubs, from Tanner Staheli's Feudal Chronicles, ported by permission: its kanabo, model and
 * art): long clubs of hard wood bound in iron, in stone, iron, gold, steel, diamond and netherite. They fight as maces (the
 * pack's fighting sorts them by their tags: blunt, two-handed, bone-breaking), and every blow of one goes through a
 * guard ({@code jaymospowers:through_guard}): it beats a held guard or a raised shield down and lands, though a guard
 * raised in time still parries it, and a dodge still slips it. Feudal's kanabo slows what it lands on; ours does as every
 * mace does (Powers' {@code ArmoryHits}). Two-headed ogres carry one ({@code monsters.Ogre}).
 * <p>
 * Stone at the bench; iron, gold and steel on Jaymo's Powers' smithing anvil (its {@code HeraldryForging} finds them by
 * their ids); netherite from steel at a smithing table. Diamond ones, like all diamond gear, are never made or found.
 */
public final class StuddedClubs {
	/** A club over its material: this much more damage, and this attack speed. As Feudal Chronicles' kanabo. */
	static final float DAMAGE = 4.0F, SPEED = -3.0F;
	/** The materials, by the word their ids begin with. */
	static final String[] TIERS = {"stone", "iron", "golden", "steel", "diamond", "netherite"};
	public static final TagKey<Item> CLUBS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("studded_clubs"));

	private StuddedClubs() {
	}

	static void register() {
		List<Item> clubs = new ArrayList<>();
		for (String tier : TIERS) {
			ToolMaterial material = switch (tier) {
				case "stone" -> ToolMaterial.STONE;
				case "iron" -> ToolMaterial.IRON;
				case "golden" -> ToolMaterial.GOLD;
				case "steel" -> RaidingAxes.STEEL;
				case "diamond" -> ToolMaterial.DIAMOND;
				default -> ToolMaterial.NETHERITE;
			};
			ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(tier + "_kanabo"));
			Item.Properties properties = new Item.Properties().setId(key).sword(material, DAMAGE, SPEED);
			clubs.add(Registry.register(BuiltInRegistries.ITEM, key, new Item(material == ToolMaterial.NETHERITE ? properties.fireResistant() : properties)));
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Items.MACE;
			for (Item club : clubs) {
				output.insertAfter(after, club);
				after = club;
			}
		});
	}

	/** A studded club by its material's word ("iron"), or empty. */
	public static ItemStack club(String tier) {
		return BuiltInRegistries.ITEM.getOptional(JaymosKingdoms.id(tier + "_kanabo")).map(ItemStack::new).orElse(ItemStack.EMPTY);
	}
}
