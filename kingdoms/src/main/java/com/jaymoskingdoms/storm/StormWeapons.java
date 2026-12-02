package com.jaymoskingdoms.storm;

import java.util.HashMap;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.CreativeModeTabs;
import net.spell_engine.api.spell.container.SpellContainers;
import net.spell_engine.rpg_series.item.Equipment;
import net.spell_engine.rpg_series.item.Weapon;
import net.spell_engine.rpg_series.item.Weapons;
import net.spell_power.api.SpellSchools;

/**
 * The lightning wand and staff and their netherite forms, made the way Wizards makes its own (Spell Engine's magic weapons,
 * lightning spell power): the wand casts Spark, the staff Lightning Bolt. Copper mends the plain ones; the netherite ones,
 * like Wizards', take no mending stuff. Ported from Stormcaller's StormcallerItems (MIT, Drehverschluss), with its art.
 * Their recipes (a grid, a smithing upgrade, melting down) are data, like Wizards'. Spell Engine only.
 */
final class StormWeapons {
	private StormWeapons() {
	}

	static void register() {
		List<Identifier> lightning = List.of(SpellSchools.LIGHTNING.id);
		Identifier spark = StormSpells.id(StormSpells.SPARK), bolt = StormSpells.id(StormSpells.LIGHTNING_BOLT);
		List<Weapon.Entry> weapons = List.of(
			Weapons.damageWand("jaymoskingdoms", "wand_lightning", Equipment.Tier.TIER_2, ItemTags.COPPER_TOOL_MATERIALS, lightning)
				.spellContainer(SpellContainers.forMagicWeapon().withSpellId(spark)),
			Weapons.damageWand("jaymoskingdoms", "wand_netherite_lightning", Equipment.Tier.TIER_3, null, lightning)
				.spellContainer(SpellContainers.forMagicWeapon().withSpellId(spark)),
			Weapons.damageStaff("jaymoskingdoms", "staff_lightning", Equipment.Tier.TIER_2, ItemTags.COPPER_TOOL_MATERIALS, lightning)
				.spellContainer(SpellContainers.forMagicWeapon().withSpellId(bolt)),
			Weapons.damageStaff("jaymoskingdoms", "staff_netherite_lightning", Equipment.Tier.TIER_3, null, lightning)
				.spellContainer(SpellContainers.forMagicWeapon().withSpellId(bolt)));
		// no config file: each weapon's own defaults
		Weapon.register(new HashMap<>(), weapons, CreativeModeTabs.COMBAT);
	}
}
