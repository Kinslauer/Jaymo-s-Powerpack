package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.Classes.PlayerClass.*;

import com.jaymoskingdoms.SpellUpgrades;
import java.util.EnumSet;
import java.util.List;

/**
 * Written by tools/gen_spell_upgrades.py (edit the script, not this file): the spell upgrades on the class trees
 * ({@link SpellUpgrades}). The comment on each line is its row on Andy's Skill Tree pick page.
 */
final class SpellUpgradeNodes {
	private SpellUpgradeNodes() {
	}

	static void build() {
		SpellUpgrades.node("up_fissile_magic", EnumSet.of(MAGE), 3, 1, 12, 1, List.of("arcane_missile"), List.of("up_arcane_radiance"), "jaymoskingdoms:up_fissile_magic"); // AR1
		SpellUpgrades.node("up_arcane_radiance", EnumSet.of(MAGE), 3, 1, 12, 3, List.of("arcane_missile"), List.of("up_fissile_magic"), "jaymoskingdoms:up_arcane_radiance"); // AR2
		SpellUpgrades.node("up_arcane_trap", EnumSet.of(MAGE), 8, 1, 13, 1, List.of("arcane_missile"), List.of("up_phase_shift"), "jaymoskingdoms:up_arcane_trap"); // AR3
		SpellUpgrades.node("up_phase_shift", EnumSet.of(MAGE), 8, 1, 13, 3, List.of("arcane_missile"), List.of("up_arcane_trap"), "jaymoskingdoms:up_phase_shift"); // AR4
		SpellUpgrades.node("up_improved_arcane_missile", EnumSet.of(MAGE), 6, 1, 14, 2, List.of("arcane_missile"), List.of(), "jaymoskingdoms:up_improved_arcane_missile"); // AR5
		SpellUpgrades.node("up_conjured_missile", EnumSet.of(MAGE), 8, 1, 14, 1, List.of("up_improved_arcane_missile"), List.of("up_crippling_missiles"), "jaymoskingdoms:up_conjured_missile"); // AR6
		SpellUpgrades.node("up_crippling_missiles", EnumSet.of(MAGE), 8, 1, 14, 3, List.of("up_improved_arcane_missile"), List.of("up_conjured_missile"), "jaymoskingdoms:up_crippling_missiles"); // AR7
		SpellUpgrades.node("up_improved_arcane_explosion", EnumSet.of(MAGE), 6, 1, 15, 2, List.of("arcane_explosion"), List.of(), "jaymoskingdoms:up_improved_arcane_explosion"); // AR8
		SpellUpgrades.node("up_echoing_blast", EnumSet.of(MAGE), 8, 1, 15, 1, List.of("up_improved_arcane_explosion"), List.of("up_chain_detonation"), "jaymoskingdoms:up_echoing_blast"); // AR9
		SpellUpgrades.node("up_chain_detonation", EnumSet.of(MAGE), 8, 1, 15, 3, List.of("up_improved_arcane_explosion"), List.of("up_echoing_blast"), "jaymoskingdoms:up_chain_detonation"); // AR10
		SpellUpgrades.node("up_presence_of_mind", EnumSet.of(MAGE), 14, 2, 16, 1, List.of("arcane_missile"), List.of("up_arcane_ward"), "jaymoskingdoms:up_presence_of_mind"); // AR11
		SpellUpgrades.node("up_arcane_ward", EnumSet.of(MAGE), 14, 2, 16, 3, List.of("arcane_missile"), List.of("up_presence_of_mind"), "jaymoskingdoms:up_arcane_ward"); // AR12
		SpellUpgrades.node("up_improved_arcane_beam", EnumSet.of(MAGE), 10, 1, 17, 2, List.of("arcane_beam"), List.of(), "jaymoskingdoms:up_improved_arcane_beam"); // AR13
		SpellUpgrades.node("up_beam_exposure", EnumSet.of(MAGE), 12, 1, 17, 1, List.of("up_improved_arcane_beam"), List.of("up_beam_propulsion"), "jaymoskingdoms:up_beam_exposure"); // AR14
		SpellUpgrades.node("up_beam_propulsion", EnumSet.of(MAGE), 12, 1, 17, 3, List.of("up_improved_arcane_beam"), List.of("up_beam_exposure"), "jaymoskingdoms:up_beam_propulsion"); // AR15
		SpellUpgrades.node("up_improved_arcane_barrage", EnumSet.of(MAGE), 10, 1, 18, 2, List.of("arcane_barrage"), List.of(), "jaymoskingdoms:up_improved_arcane_barrage"); // AR16
		SpellUpgrades.node("up_arcane_battery", EnumSet.of(MAGE), 12, 1, 18, 1, List.of("up_improved_arcane_barrage"), List.of("up_attuned_emitters"), "jaymoskingdoms:up_arcane_battery"); // AR17
		SpellUpgrades.node("up_attuned_emitters", EnumSet.of(MAGE), 12, 1, 18, 3, List.of("up_improved_arcane_barrage"), List.of("up_arcane_battery"), "jaymoskingdoms:up_attuned_emitters"); // AR18
		SpellUpgrades.node("up_improved_blink", EnumSet.of(MAGE), 14, 1, 19, 2, List.of("arcane_blink"), List.of(), "jaymoskingdoms:up_improved_blink"); // AR19
		SpellUpgrades.node("up_slipstream", EnumSet.of(MAGE), 16, 1, 19, 1, List.of("up_improved_blink"), List.of("up_purge"), "jaymoskingdoms:up_slipstream"); // AR20
		SpellUpgrades.node("up_purge", EnumSet.of(MAGE), 16, 1, 19, 3, List.of("up_improved_blink"), List.of("up_slipstream"), "jaymoskingdoms:up_purge"); // AR21
		SpellUpgrades.node("up_improved_evocation", EnumSet.of(MAGE), 14, 1, 20, 2, List.of("arcane_evocation"), List.of(), "jaymoskingdoms:up_improved_evocation"); // AR22
		SpellUpgrades.node("up_rapid_evocation", EnumSet.of(MAGE), 16, 1, 20, 1, List.of("up_improved_evocation"), List.of("up_lasting_evocation"), "jaymoskingdoms:up_rapid_evocation"); // AR23
		SpellUpgrades.node("up_lasting_evocation", EnumSet.of(MAGE), 16, 1, 20, 3, List.of("up_improved_evocation"), List.of("up_rapid_evocation"), "jaymoskingdoms:up_lasting_evocation"); // AR24
		SpellUpgrades.node("up_scorching_flames", EnumSet.of(MAGE), 3, 1, 21, 1, List.of("fire_breath"), List.of("up_hot_impact"), "jaymoskingdoms:up_scorching_flames"); // FI1
		SpellUpgrades.node("up_hot_impact", EnumSet.of(MAGE), 3, 1, 21, 3, List.of("fire_breath"), List.of("up_scorching_flames"), "jaymoskingdoms:up_hot_impact"); // FI2
		SpellUpgrades.node("up_flame_trap", EnumSet.of(MAGE), 8, 1, 22, 1, List.of("fire_breath"), List.of("up_blazing_speed"), "jaymoskingdoms:up_flame_trap"); // FI3
		SpellUpgrades.node("up_blazing_speed", EnumSet.of(MAGE), 8, 1, 22, 3, List.of("fire_breath"), List.of("up_flame_trap"), "jaymoskingdoms:up_blazing_speed"); // FI4
		SpellUpgrades.node("up_improved_fire_breath", EnumSet.of(MAGE), 6, 1, 23, 2, List.of("fire_breath"), List.of(), "jaymoskingdoms:up_improved_fire_breath"); // FI5
		SpellUpgrades.node("up_explosive_breath", EnumSet.of(MAGE), 8, 1, 23, 1, List.of("up_improved_fire_breath"), List.of("up_flame_throwing"), "jaymoskingdoms:up_explosive_breath"); // FI6
		SpellUpgrades.node("up_flame_throwing", EnumSet.of(MAGE), 8, 1, 23, 3, List.of("up_improved_fire_breath"), List.of("up_explosive_breath"), "jaymoskingdoms:up_flame_throwing"); // FI7
		SpellUpgrades.node("up_improved_flame_slash", EnumSet.of(MAGE), 6, 1, 24, 2, List.of("fire_slash"), List.of(), "jaymoskingdoms:up_improved_flame_slash"); // FI8
		SpellUpgrades.node("up_towering_slash", EnumSet.of(MAGE), 8, 1, 24, 1, List.of("up_improved_flame_slash"), List.of("up_wave_after_wave"), "jaymoskingdoms:up_towering_slash"); // FI9
		SpellUpgrades.node("up_wave_after_wave", EnumSet.of(MAGE), 8, 1, 24, 3, List.of("up_improved_flame_slash"), List.of("up_towering_slash"), "jaymoskingdoms:up_wave_after_wave"); // FI10
		SpellUpgrades.node("up_eruption", EnumSet.of(MAGE), 14, 2, 25, 1, List.of("fire_breath"), List.of("up_flame_ward"), "jaymoskingdoms:up_eruption"); // FI11
		SpellUpgrades.node("up_flame_ward", EnumSet.of(MAGE), 14, 2, 25, 3, List.of("fire_breath"), List.of("up_eruption"), "jaymoskingdoms:up_flame_ward"); // FI12
		SpellUpgrades.node("up_improved_meteor", EnumSet.of(MAGE), 10, 1, 26, 2, List.of("fire_meteor"), List.of(), "jaymoskingdoms:up_improved_meteor"); // FI13
		SpellUpgrades.node("up_meteor_shower", EnumSet.of(MAGE), 12, 1, 26, 1, List.of("up_improved_meteor"), List.of("up_meteor_splash"), "jaymoskingdoms:up_meteor_shower"); // FI14
		SpellUpgrades.node("up_meteor_splash", EnumSet.of(MAGE), 12, 1, 26, 3, List.of("up_improved_meteor"), List.of("up_meteor_shower"), "jaymoskingdoms:up_meteor_splash"); // FI15
		SpellUpgrades.node("up_improved_firestorm", EnumSet.of(MAGE), 10, 1, 27, 2, List.of("fire_storm"), List.of(), "jaymoskingdoms:up_improved_firestorm"); // FI16
		SpellUpgrades.node("up_flame_whirlpool", EnumSet.of(MAGE), 12, 1, 27, 1, List.of("up_improved_firestorm"), List.of("up_raging_firestorm"), "jaymoskingdoms:up_flame_whirlpool"); // FI17
		SpellUpgrades.node("up_raging_firestorm", EnumSet.of(MAGE), 12, 1, 27, 3, List.of("up_improved_firestorm"), List.of("up_flame_whirlpool"), "jaymoskingdoms:up_raging_firestorm"); // FI18
		SpellUpgrades.node("up_improved_wall_of_flames", EnumSet.of(MAGE), 14, 1, 28, 2, List.of("fire_wall"), List.of(), "jaymoskingdoms:up_improved_wall_of_flames"); // FI19
		SpellUpgrades.node("up_great_wall", EnumSet.of(MAGE), 16, 1, 28, 1, List.of("up_improved_wall_of_flames"), List.of("up_healing_flames"), "jaymoskingdoms:up_great_wall"); // FI20
		SpellUpgrades.node("up_healing_flames", EnumSet.of(MAGE), 16, 1, 28, 3, List.of("up_improved_wall_of_flames"), List.of("up_great_wall"), "jaymoskingdoms:up_healing_flames"); // FI21
		SpellUpgrades.node("up_improved_fire_hydra", EnumSet.of(MAGE), 14, 1, 29, 2, List.of("fire_hydra"), List.of(), "jaymoskingdoms:up_improved_fire_hydra"); // FI22
		SpellUpgrades.node("up_hydra_brood", EnumSet.of(MAGE), 16, 1, 29, 1, List.of("up_improved_fire_hydra"), List.of("up_ancient_hydra"), "jaymoskingdoms:up_hydra_brood"); // FI23
		SpellUpgrades.node("up_ancient_hydra", EnumSet.of(MAGE), 16, 1, 29, 3, List.of("up_improved_fire_hydra"), List.of("up_hydra_brood"), "jaymoskingdoms:up_ancient_hydra"); // FI24
		SpellUpgrades.node("up_winters_chill", EnumSet.of(MAGE), 3, 1, 30, 1, List.of("frost_nova"), List.of("up_frostbite"), "jaymoskingdoms:up_winters_chill"); // FR1
		SpellUpgrades.node("up_frostbite", EnumSet.of(MAGE), 3, 1, 30, 3, List.of("frost_nova"), List.of("up_winters_chill"), "jaymoskingdoms:up_frostbite"); // FR2
		SpellUpgrades.node("up_frost_trap", EnumSet.of(MAGE), 8, 1, 31, 1, List.of("frost_nova"), List.of("up_arctic_reflex"), "jaymoskingdoms:up_frost_trap"); // FR3
		SpellUpgrades.node("up_arctic_reflex", EnumSet.of(MAGE), 8, 1, 31, 3, List.of("frost_nova"), List.of("up_frost_trap"), "jaymoskingdoms:up_arctic_reflex"); // FR4
		SpellUpgrades.node("up_improved_frost_nova", EnumSet.of(MAGE), 6, 1, 32, 2, List.of("frost_nova"), List.of(), "jaymoskingdoms:up_improved_frost_nova"); // FR5
		SpellUpgrades.node("up_frost_splinters", EnumSet.of(MAGE), 8, 1, 32, 1, List.of("up_improved_frost_nova"), List.of("up_deep_freeze"), "jaymoskingdoms:up_frost_splinters"); // FR6
		SpellUpgrades.node("up_deep_freeze", EnumSet.of(MAGE), 8, 1, 32, 3, List.of("up_improved_frost_nova"), List.of("up_frost_splinters"), "jaymoskingdoms:up_deep_freeze"); // FR7
		SpellUpgrades.node("up_improved_frost_spikes", EnumSet.of(MAGE), 6, 1, 33, 2, List.of("frost_spikes"), List.of(), "jaymoskingdoms:up_improved_frost_spikes"); // FR8
		SpellUpgrades.node("up_glacial_ridge", EnumSet.of(MAGE), 8, 1, 33, 1, List.of("up_improved_frost_spikes"), List.of("up_frost_fan"), "jaymoskingdoms:up_glacial_ridge"); // FR9
		SpellUpgrades.node("up_frost_fan", EnumSet.of(MAGE), 8, 1, 33, 3, List.of("up_improved_frost_spikes"), List.of("up_glacial_ridge"), "jaymoskingdoms:up_frost_fan"); // FR10
		SpellUpgrades.node("up_cold_snap", EnumSet.of(MAGE), 14, 2, 34, 1, List.of("frost_nova"), List.of("up_frost_ward"), "jaymoskingdoms:up_cold_snap"); // FR11
		SpellUpgrades.node("up_frost_ward", EnumSet.of(MAGE), 14, 2, 34, 3, List.of("frost_nova"), List.of("up_cold_snap"), "jaymoskingdoms:up_frost_ward"); // FR12
		SpellUpgrades.node("up_improved_frost_shield", EnumSet.of(MAGE), 10, 1, 35, 2, List.of("frost_shield"), List.of(), "jaymoskingdoms:up_improved_frost_shield"); // FR13
		SpellUpgrades.node("up_nimble_shield", EnumSet.of(MAGE), 12, 1, 35, 1, List.of("up_improved_frost_shield"), List.of("up_durable_shield"), "jaymoskingdoms:up_nimble_shield"); // FR14
		SpellUpgrades.node("up_durable_shield", EnumSet.of(MAGE), 12, 1, 35, 3, List.of("up_improved_frost_shield"), List.of("up_nimble_shield"), "jaymoskingdoms:up_durable_shield"); // FR15
		SpellUpgrades.node("up_improved_ice_lance", EnumSet.of(MAGE), 10, 1, 36, 2, List.of("frost_lance"), List.of(), "jaymoskingdoms:up_improved_ice_lance"); // FR16
		SpellUpgrades.node("up_colossal_lance", EnumSet.of(MAGE), 12, 1, 36, 1, List.of("up_improved_ice_lance"), List.of("up_shattering_lance"), "jaymoskingdoms:up_colossal_lance"); // FR17
		SpellUpgrades.node("up_shattering_lance", EnumSet.of(MAGE), 12, 1, 36, 3, List.of("up_improved_ice_lance"), List.of("up_colossal_lance"), "jaymoskingdoms:up_shattering_lance"); // FR18
		SpellUpgrades.node("up_improved_blizzard", EnumSet.of(MAGE), 14, 1, 37, 2, List.of("frost_blizzard"), List.of(), "jaymoskingdoms:up_improved_blizzard"); // FR19
		SpellUpgrades.node("up_hail_storm", EnumSet.of(MAGE), 16, 1, 37, 1, List.of("up_improved_blizzard"), List.of("up_snow_storm"), "jaymoskingdoms:up_hail_storm"); // FR20
		SpellUpgrades.node("up_snow_storm", EnumSet.of(MAGE), 16, 1, 37, 3, List.of("up_improved_blizzard"), List.of("up_hail_storm"), "jaymoskingdoms:up_snow_storm"); // FR21
		SpellUpgrades.node("up_improved_frost_elemental", EnumSet.of(MAGE), 14, 1, 38, 2, List.of("frost_elemental"), List.of(), "jaymoskingdoms:up_improved_frost_elemental"); // FR22
		SpellUpgrades.node("up_elemental_legion", EnumSet.of(MAGE), 16, 1, 38, 1, List.of("up_improved_frost_elemental"), List.of("up_elemental_colossus"), "jaymoskingdoms:up_elemental_legion"); // FR23
		SpellUpgrades.node("up_elemental_colossus", EnumSet.of(MAGE), 16, 1, 38, 3, List.of("up_improved_frost_elemental"), List.of("up_elemental_legion"), "jaymoskingdoms:up_elemental_colossus"); // FR24
		SpellUpgrades.node("up_arcane_staff_specialisation", EnumSet.of(MAGE), 2, 1, 39, 2, List.of(), List.of(), "jaymoskingdoms:up_arcane_staff_specialisation"); // WE25
		SpellUpgrades.node("up_conjured_arcane_charge", EnumSet.of(MAGE), 5, 1, 39, 1, List.of("up_arcane_staff_specialisation"), List.of("up_arcane_endurance"), "jaymoskingdoms:up_conjured_arcane_charge"); // WE26
		SpellUpgrades.node("up_arcane_endurance", EnumSet.of(MAGE), 5, 1, 39, 3, List.of("up_arcane_staff_specialisation"), List.of("up_conjured_arcane_charge"), "jaymoskingdoms:up_arcane_endurance"); // WE27
		SpellUpgrades.node("up_fire_staff_specialisation", EnumSet.of(MAGE), 2, 1, 40, 2, List.of(), List.of(), "jaymoskingdoms:up_fire_staff_specialisation"); // WE28
		SpellUpgrades.node("up_blast_radius", EnumSet.of(MAGE), 5, 1, 40, 1, List.of("up_fire_staff_specialisation"), List.of("up_blast_punch"), "jaymoskingdoms:up_blast_radius"); // WE29
		SpellUpgrades.node("up_blast_punch", EnumSet.of(MAGE), 5, 1, 40, 3, List.of("up_fire_staff_specialisation"), List.of("up_blast_radius"), "jaymoskingdoms:up_blast_punch"); // WE30
		SpellUpgrades.node("up_frost_staff_specialisation", EnumSet.of(MAGE), 2, 1, 41, 2, List.of(), List.of(), "jaymoskingdoms:up_frost_staff_specialisation"); // WE31
		SpellUpgrades.node("up_frost_bounce", EnumSet.of(MAGE), 5, 1, 41, 1, List.of("up_frost_staff_specialisation"), List.of("up_lingering_chill"), "jaymoskingdoms:up_frost_bounce"); // WE32
		SpellUpgrades.node("up_lingering_chill", EnumSet.of(MAGE), 5, 1, 41, 3, List.of("up_frost_staff_specialisation"), List.of("up_frost_bounce"), "jaymoskingdoms:up_lingering_chill"); // WE33
	}
}
