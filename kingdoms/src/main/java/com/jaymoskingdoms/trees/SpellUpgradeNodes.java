package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.*;

import com.jaymoskingdoms.player.skills.SpellUpgrades;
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
		SpellUpgrades.node("up_conjured_arcane_charge", EnumSet.of(MAGE), 4, 1, 39, 1, List.of("up_arcane_staff_specialisation"), List.of("up_arcane_endurance"), "jaymoskingdoms:up_conjured_arcane_charge"); // WE26
		SpellUpgrades.node("up_arcane_endurance", EnumSet.of(MAGE), 4, 1, 39, 3, List.of("up_arcane_staff_specialisation"), List.of("up_conjured_arcane_charge"), "jaymoskingdoms:up_arcane_endurance"); // WE27
		SpellUpgrades.node("up_fire_staff_specialisation", EnumSet.of(MAGE), 2, 1, 40, 2, List.of(), List.of(), "jaymoskingdoms:up_fire_staff_specialisation"); // WE28
		SpellUpgrades.node("up_blast_radius", EnumSet.of(MAGE), 4, 1, 40, 1, List.of("up_fire_staff_specialisation"), List.of("up_blast_punch"), "jaymoskingdoms:up_blast_radius"); // WE29
		SpellUpgrades.node("up_blast_punch", EnumSet.of(MAGE), 4, 1, 40, 3, List.of("up_fire_staff_specialisation"), List.of("up_blast_radius"), "jaymoskingdoms:up_blast_punch"); // WE30
		SpellUpgrades.node("up_frost_staff_specialisation", EnumSet.of(MAGE), 2, 1, 41, 2, List.of(), List.of(), "jaymoskingdoms:up_frost_staff_specialisation"); // WE31
		SpellUpgrades.node("up_frost_bounce", EnumSet.of(MAGE), 4, 1, 41, 1, List.of("up_frost_staff_specialisation"), List.of("up_lingering_chill"), "jaymoskingdoms:up_frost_bounce"); // WE32
		SpellUpgrades.node("up_lingering_chill", EnumSet.of(MAGE), 4, 1, 41, 3, List.of("up_frost_staff_specialisation"), List.of("up_frost_bounce"), "jaymoskingdoms:up_lingering_chill"); // WE33
		SpellUpgrades.node("up_concussive_shot", EnumSet.of(RANGER), 3, 1, 10, 1, List.of(), List.of("up_hunters_rhythm"), "jaymoskingdoms:up_concussive_shot"); // RA1
		SpellUpgrades.node("up_hunters_rhythm", EnumSet.of(RANGER), 3, 1, 10, 3, List.of(), List.of("up_concussive_shot"), "jaymoskingdoms:up_hunters_rhythm"); // RA2
		SpellUpgrades.node("up_quick_draw", EnumSet.of(RANGER), 8, 1, 11, 1, List.of(), List.of("up_tactical_maneuver"), "jaymoskingdoms:up_quick_draw"); // RA3
		SpellUpgrades.node("up_tactical_maneuver", EnumSet.of(RANGER), 8, 1, 11, 3, List.of(), List.of("up_quick_draw"), "jaymoskingdoms:up_tactical_maneuver"); // RA4
		SpellUpgrades.node("up_improved_power_shot", EnumSet.of(RANGER), 6, 1, 12, 2, List.of("power_shot"), List.of(), "jaymoskingdoms:up_improved_power_shot"); // RA5
		SpellUpgrades.node("up_improved_hunters_mark", EnumSet.of(RANGER), 8, 1, 12, 1, List.of("up_improved_power_shot"), List.of("up_charged_shot"), "jaymoskingdoms:up_improved_hunters_mark"); // RA6
		SpellUpgrades.node("up_charged_shot", EnumSet.of(RANGER), 8, 1, 12, 3, List.of("up_improved_power_shot"), List.of("up_improved_hunters_mark"), "jaymoskingdoms:up_charged_shot"); // RA7
		SpellUpgrades.node("up_improved_entangling_roots", EnumSet.of(RANGER), 6, 1, 13, 2, List.of("entangling_roots"), List.of(), "jaymoskingdoms:up_improved_entangling_roots"); // RA8
		SpellUpgrades.node("up_nettle_sprouts", EnumSet.of(RANGER), 8, 1, 13, 1, List.of("up_improved_entangling_roots"), List.of("up_natures_grasp"), "jaymoskingdoms:up_nettle_sprouts"); // RA9
		SpellUpgrades.node("up_natures_grasp", EnumSet.of(RANGER), 8, 1, 13, 3, List.of("up_improved_entangling_roots"), List.of("up_nettle_sprouts"), "jaymoskingdoms:up_natures_grasp"); // RA10
		SpellUpgrades.node("up_supercharge", EnumSet.of(RANGER), 14, 2, 15, 1, List.of(), List.of("up_deflection"), "jaymoskingdoms:up_supercharge"); // RA11
		SpellUpgrades.node("up_deflection", EnumSet.of(RANGER), 14, 2, 15, 3, List.of(), List.of("up_supercharge"), "jaymoskingdoms:up_deflection"); // RA12
		SpellUpgrades.node("up_improved_barrage", EnumSet.of(RANGER), 10, 1, 16, 2, List.of("barrage"), List.of(), "jaymoskingdoms:up_improved_barrage"); // RA13
		SpellUpgrades.node("up_extensive_barrage", EnumSet.of(RANGER), 12, 1, 16, 1, List.of("up_improved_barrage"), List.of("up_blood_barrage"), "jaymoskingdoms:up_extensive_barrage"); // RA14
		SpellUpgrades.node("up_blood_barrage", EnumSet.of(RANGER), 12, 1, 16, 3, List.of("up_improved_barrage"), List.of("up_extensive_barrage"), "jaymoskingdoms:up_blood_barrage"); // RA15
		SpellUpgrades.node("up_improved_spirit_wolf", EnumSet.of(RANGER), 10, 1, 17, 2, List.of("spirit_wolf"), List.of(), "jaymoskingdoms:up_improved_spirit_wolf"); // RA16
		SpellUpgrades.node("up_leader_of_the_pack", EnumSet.of(RANGER), 12, 1, 17, 1, List.of("up_improved_spirit_wolf"), List.of("up_enduring_bond"), "jaymoskingdoms:up_leader_of_the_pack"); // RA17
		SpellUpgrades.node("up_enduring_bond", EnumSet.of(RANGER), 12, 1, 17, 3, List.of("up_improved_spirit_wolf"), List.of("up_leader_of_the_pack"), "jaymoskingdoms:up_enduring_bond"); // RA18
		SpellUpgrades.node("up_improved_rain_of_arrows", EnumSet.of(RANGER), 14, 1, 18, 2, List.of("rain_of_arrows"), List.of(), "jaymoskingdoms:up_improved_rain_of_arrows"); // RA19
		SpellUpgrades.node("up_torrential_arrows", EnumSet.of(RANGER), 16, 1, 18, 1, List.of("up_improved_rain_of_arrows"), List.of("up_endless_volley"), "jaymoskingdoms:up_torrential_arrows"); // RA20
		SpellUpgrades.node("up_endless_volley", EnumSet.of(RANGER), 16, 1, 18, 3, List.of("up_improved_rain_of_arrows"), List.of("up_torrential_arrows"), "jaymoskingdoms:up_endless_volley"); // RA21
		SpellUpgrades.node("up_improved_magic_arrow", EnumSet.of(RANGER), 14, 1, 19, 2, List.of("magic_arrow"), List.of(), "jaymoskingdoms:up_improved_magic_arrow"); // RA22
		SpellUpgrades.node("up_conjured_arrow", EnumSet.of(RANGER), 16, 1, 19, 1, List.of("up_improved_magic_arrow"), List.of("up_magic_punch"), "jaymoskingdoms:up_conjured_arrow"); // RA23
		SpellUpgrades.node("up_magic_punch", EnumSet.of(RANGER), 16, 1, 19, 3, List.of("up_improved_magic_arrow"), List.of("up_conjured_arrow"), "jaymoskingdoms:up_magic_punch"); // RA24
		SpellUpgrades.node("up_coated_blades", EnumSet.of(THIEF), 3, 1, 8, 1, List.of(), List.of("up_fracture"), "jaymoskingdoms:up_coated_blades"); // TH1
		SpellUpgrades.node("up_fracture", EnumSet.of(THIEF), 3, 1, 8, 3, List.of(), List.of("up_coated_blades"), "jaymoskingdoms:up_fracture"); // TH2
		SpellUpgrades.node("up_sidestep", EnumSet.of(THIEF), 8, 1, 9, 1, List.of(), List.of("up_opportunist"), "jaymoskingdoms:up_sidestep"); // TH3
		SpellUpgrades.node("up_opportunist", EnumSet.of(THIEF), 8, 1, 9, 3, List.of(), List.of("up_sidestep"), "jaymoskingdoms:up_opportunist"); // TH4
		SpellUpgrades.node("up_improved_shock_powder", EnumSet.of(THIEF), 6, 1, 10, 2, List.of("shock_powder"), List.of(), "jaymoskingdoms:up_improved_shock_powder"); // TH5
		SpellUpgrades.node("up_explosive_powder", EnumSet.of(THIEF), 8, 1, 10, 1, List.of("up_improved_shock_powder"), List.of("up_smoke_screen"), "jaymoskingdoms:up_explosive_powder", "jaymoskingdoms:up_explosive_powder_stun"); // TH6
		SpellUpgrades.node("up_smoke_screen", EnumSet.of(THIEF), 8, 1, 10, 3, List.of("up_improved_shock_powder"), List.of("up_explosive_powder"), "jaymoskingdoms:up_smoke_screen"); // TH7
		SpellUpgrades.node("up_improved_slice_and_dice", EnumSet.of(THIEF), 6, 1, 11, 2, List.of("slice_and_dice"), List.of(), "jaymoskingdoms:up_improved_slice_and_dice"); // TH8
		SpellUpgrades.node("up_blade_fury", EnumSet.of(THIEF), 8, 1, 11, 1, List.of("up_improved_slice_and_dice"), List.of("up_fleet_footed"), "jaymoskingdoms:up_blade_fury"); // TH9
		SpellUpgrades.node("up_fleet_footed", EnumSet.of(THIEF), 8, 1, 11, 3, List.of("up_improved_slice_and_dice"), List.of("up_blade_fury"), "jaymoskingdoms:up_fleet_footed"); // TH10
		SpellUpgrades.node("up_preparation", EnumSet.of(THIEF), 14, 2, 12, 2, List.of(), List.of(), "jaymoskingdoms:up_preparation"); // TH12
		SpellUpgrades.node("up_improved_shadow_step", EnumSet.of(THIEF), 10, 1, 13, 2, List.of("shadow_step"), List.of(), "jaymoskingdoms:up_improved_shadow_step"); // TH13
		SpellUpgrades.node("up_cloak_of_shadows", EnumSet.of(THIEF), 12, 1, 13, 1, List.of("up_improved_shadow_step"), List.of("up_shadows_edge"), "jaymoskingdoms:up_cloak_of_shadows"); // TH14
		SpellUpgrades.node("up_shadows_edge", EnumSet.of(THIEF), 12, 1, 13, 3, List.of("up_improved_shadow_step"), List.of("up_cloak_of_shadows"), "jaymoskingdoms:up_shadows_edge"); // TH15
		SpellUpgrades.node("up_improved_vanish", EnumSet.of(THIEF), 14, 1, 15, 2, List.of("vanish"), List.of(), "jaymoskingdoms:up_improved_vanish"); // TH19
		SpellUpgrades.node("up_stealth_speed", EnumSet.of(THIEF), 16, 1, 15, 1, List.of("up_improved_vanish"), List.of("up_deep_stealth"), "jaymoskingdoms:up_stealth_speed"); // TH20
		SpellUpgrades.node("up_deep_stealth", EnumSet.of(THIEF), 16, 1, 15, 3, List.of("up_improved_vanish"), List.of("up_stealth_speed"), "jaymoskingdoms:up_deep_stealth"); // TH21
		SpellUpgrades.node("up_improved_mutilate", EnumSet.of(THIEF), 14, 1, 16, 2, List.of("mutilate"), List.of(), "jaymoskingdoms:up_improved_mutilate"); // TH22
		SpellUpgrades.node("up_crimson_strikes", EnumSet.of(THIEF), 16, 1, 16, 1, List.of("up_improved_mutilate"), List.of("up_envenom"), "jaymoskingdoms:up_crimson_strikes"); // TH23
		SpellUpgrades.node("up_envenom", EnumSet.of(THIEF), 16, 1, 16, 3, List.of("up_improved_mutilate"), List.of("up_crimson_strikes"), "jaymoskingdoms:up_envenom"); // TH24
		SpellUpgrades.node("up_vitality", EnumSet.of(WARLORD), 3, 1, 10, 2, List.of(), List.of(), "jaymoskingdoms:up_vitality"); // WB2
		SpellUpgrades.node("up_catch_your_breath", EnumSet.of(WARLORD), 8, 1, 11, 2, List.of(), List.of(), "jaymoskingdoms:up_catch_your_breath"); // WB4
		SpellUpgrades.node("up_improved_shout", EnumSet.of(WARLORD), 6, 1, 12, 2, List.of("shout"), List.of(), "jaymoskingdoms:up_improved_shout"); // WB16
		SpellUpgrades.node("up_battle_shout", EnumSet.of(WARLORD), 8, 1, 12, 1, List.of("up_improved_shout"), List.of("up_challenging_shout"), "jaymoskingdoms:up_battle_shout"); // WB17
		SpellUpgrades.node("up_challenging_shout", EnumSet.of(WARLORD), 8, 1, 12, 3, List.of("up_improved_shout"), List.of("up_battle_shout"), "jaymoskingdoms:up_challenging_shout"); // WB18
		SpellUpgrades.node("up_improved_mortal_strike", EnumSet.of(WARLORD, BRUTE), 14, 1, 13, 2, List.of("mortal_strike"), List.of(), "jaymoskingdoms:up_improved_mortal_strike"); // WB19
		SpellUpgrades.node("up_recklessness", EnumSet.of(WARLORD, BRUTE), 16, 1, 13, 1, List.of("up_improved_mortal_strike"), List.of("up_impaling_spikes"), "jaymoskingdoms:up_recklessness"); // WB20
		SpellUpgrades.node("up_impaling_spikes", EnumSet.of(WARLORD, BRUTE), 16, 1, 13, 3, List.of("up_improved_mortal_strike"), List.of("up_recklessness"), "jaymoskingdoms:up_impaling_spikes"); // WB21
		SpellUpgrades.node("up_killing_spree", EnumSet.of(BRUTE), 3, 1, 9, 2, List.of(), List.of(), "jaymoskingdoms:up_killing_spree"); // WB1
		SpellUpgrades.node("up_intercept", EnumSet.of(BRUTE), 8, 1, 10, 2, List.of(), List.of(), "jaymoskingdoms:up_intercept"); // WB3
		SpellUpgrades.node("up_improved_shattering_throw", EnumSet.of(BRUTE), 6, 1, 11, 2, List.of("throw"), List.of(), "jaymoskingdoms:up_improved_shattering_throw"); // WB5
		SpellUpgrades.node("up_bouncing_throw", EnumSet.of(BRUTE), 8, 1, 11, 1, List.of("up_improved_shattering_throw"), List.of("up_punching_throw"), "jaymoskingdoms:up_bouncing_throw"); // WB6
		SpellUpgrades.node("up_punching_throw", EnumSet.of(BRUTE), 8, 1, 11, 3, List.of("up_improved_shattering_throw"), List.of("up_bouncing_throw"), "jaymoskingdoms:up_punching_throw"); // WB7
		SpellUpgrades.node("up_improved_charge", EnumSet.of(BRUTE), 9, 1, 12, 2, List.of("warrior_charge"), List.of(), "jaymoskingdoms:up_improved_charge"); // WB13
		SpellUpgrades.node("up_long_charge", EnumSet.of(BRUTE), 11, 1, 12, 1, List.of("up_improved_charge"), List.of("up_concussion_blow"), "jaymoskingdoms:up_long_charge"); // WB14
		SpellUpgrades.node("up_concussion_blow", EnumSet.of(BRUTE), 11, 1, 12, 3, List.of("up_improved_charge"), List.of("up_long_charge"), "jaymoskingdoms:up_concussion_blow"); // WB15
		SpellUpgrades.node("up_enrage", EnumSet.of(BRUTE), 14, 2, 14, 1, List.of(), List.of("up_shockwave")); // WB11
		SpellUpgrades.node("up_shockwave", EnumSet.of(BRUTE), 14, 2, 14, 3, List.of(), List.of("up_enrage"), "jaymoskingdoms:up_shockwave"); // WB12
		SpellUpgrades.node("up_improved_last_stand", EnumSet.of(BRUTE), 21, 1, 15, 2, List.of("warrior_last_stand"), List.of(), "jaymoskingdoms:up_improved_last_stand"); // WB22
		SpellUpgrades.node("up_juggernaut", EnumSet.of(BRUTE), 23, 1, 15, 1, List.of("up_improved_last_stand"), List.of("up_revenge"), "jaymoskingdoms:up_juggernaut"); // WB23
		SpellUpgrades.node("up_revenge", EnumSet.of(BRUTE), 23, 1, 15, 3, List.of("up_improved_last_stand"), List.of("up_juggernaut"), "jaymoskingdoms:up_revenge"); // WB24
		SpellUpgrades.node("up_redoubt", EnumSet.of(PALADIN), 3, 1, 10, 1, List.of(), List.of("up_vengeance"), "jaymoskingdoms:up_redoubt"); // PA1
		SpellUpgrades.node("up_vengeance", EnumSet.of(PALADIN), 3, 1, 10, 3, List.of(), List.of("up_redoubt"), "jaymoskingdoms:up_vengeance"); // PA2
		SpellUpgrades.node("up_conviction", EnumSet.of(PALADIN), 8, 1, 11, 1, List.of(), List.of("up_blessing_of_freedom"), "jaymoskingdoms:up_conviction"); // PA3
		SpellUpgrades.node("up_blessing_of_freedom", EnumSet.of(PALADIN), 8, 1, 11, 3, List.of(), List.of("up_conviction"), "jaymoskingdoms:up_blessing_of_freedom"); // PA4
		SpellUpgrades.node("up_improved_lay_on_hands", EnumSet.of(PALADIN), 2, 1, 12, 2, List.of(), List.of()); // PA5
		SpellUpgrades.node("up_divine_strength", EnumSet.of(PALADIN), 4, 1, 12, 1, List.of("up_improved_lay_on_hands"), List.of("up_cleanse")); // PA6
		SpellUpgrades.node("up_cleanse", EnumSet.of(PALADIN), 4, 1, 12, 3, List.of("up_improved_lay_on_hands"), List.of("up_divine_strength")); // PA7
		SpellUpgrades.node("up_seal_of_wrath", EnumSet.of(PALADIN), 6, 1, 13, 1, List.of("pal_smite"), List.of("up_seal_of_light")); // PA9
		SpellUpgrades.node("up_seal_of_light", EnumSet.of(PALADIN), 6, 1, 13, 3, List.of("pal_smite"), List.of("up_seal_of_wrath")); // PA10
		SpellUpgrades.node("up_improved_shield_of_faith", EnumSet.of(PALADIN), 6, 1, 14, 2, List.of("pal_shield"), List.of()); // PA13
		SpellUpgrades.node("up_pursuit_of_justice", EnumSet.of(PALADIN), 8, 1, 14, 1, List.of("up_improved_shield_of_faith"), List.of("up_blessed_protection")); // PA14
		SpellUpgrades.node("up_blessed_protection", EnumSet.of(PALADIN), 8, 1, 14, 3, List.of("up_improved_shield_of_faith"), List.of("up_pursuit_of_justice")); // PA15
		SpellUpgrades.node("up_improved_judgment", EnumSet.of(PALADIN), 11, 1, 15, 2, List.of("pal_oath"), List.of()); // PA16
		SpellUpgrades.node("up_empowered_judgment", EnumSet.of(PALADIN), 13, 1, 15, 1, List.of("up_improved_judgment"), List.of()); // PA17
		SpellUpgrades.node("up_ardent_defender", EnumSet.of(PALADIN), 14, 2, 16, 2, List.of(), List.of(), "jaymoskingdoms:up_ardent_defender"); // PA11
		SpellUpgrades.node("up_protective_banner", EnumSet.of(PALADIN), 11, 1, 17, 3, List.of("pal_aura"), List.of()); // PA21
		SpellUpgrades.node("up_improved_immolation", EnumSet.of(PALADIN), 14, 1, 18, 2, List.of("pp_immolation"), List.of(), "jaymoskingdoms:up_improved_immolation"); // PA22
		SpellUpgrades.node("up_condemn", EnumSet.of(PALADIN), 16, 1, 18, 1, List.of("up_improved_immolation"), List.of("up_consecration"), "jaymoskingdoms:up_condemn"); // PA23
		SpellUpgrades.node("up_consecration", EnumSet.of(PALADIN), 16, 1, 18, 3, List.of("up_improved_immolation"), List.of("up_condemn"), "jaymoskingdoms:up_consecration"); // PA24
		SpellUpgrades.node("up_healing_focus", EnumSet.of(CLERIC), 3, 1, 10, 2, List.of(), List.of(), "jaymoskingdoms:up_healing_focus"); // CL1
		SpellUpgrades.node("up_fade", EnumSet.of(CLERIC), 8, 1, 11, 2, List.of(), List.of(), "jaymoskingdoms:up_fade"); // CL3
		SpellUpgrades.node("up_improved_holy_light", EnumSet.of(CLERIC), 6, 1, 12, 2, List.of("pp_holy_beam"), List.of(), "jaymoskingdoms:up_improved_holy_light"); // CL5
		SpellUpgrades.node("up_graceful_channeling", EnumSet.of(CLERIC), 8, 1, 12, 1, List.of("up_improved_holy_light"), List.of("up_searing_light"), "jaymoskingdoms:up_graceful_channeling"); // CL6
		SpellUpgrades.node("up_searing_light", EnumSet.of(CLERIC), 8, 1, 12, 3, List.of("up_improved_holy_light"), List.of("up_graceful_channeling"), "jaymoskingdoms:up_searing_light"); // CL7
		SpellUpgrades.node("up_improved_levitate", EnumSet.of(CLERIC), 6, 1, 13, 2, List.of("pp_levitate"), List.of(), "jaymoskingdoms:up_improved_levitate"); // CL8
		SpellUpgrades.node("up_uplift", EnumSet.of(CLERIC), 8, 1, 13, 1, List.of("up_improved_levitate"), List.of("up_serenity"), "jaymoskingdoms:up_uplift"); // CL9
		SpellUpgrades.node("up_serenity", EnumSet.of(CLERIC), 8, 1, 13, 3, List.of("up_improved_levitate"), List.of("up_uplift"), "jaymoskingdoms:up_serenity"); // CL10
		SpellUpgrades.node("up_pain_suppression", EnumSet.of(CLERIC), 14, 2, 14, 1, List.of(), List.of("up_celestial_orbs"), "jaymoskingdoms:up_pain_suppression"); // CL11
		SpellUpgrades.node("up_celestial_orbs", EnumSet.of(CLERIC), 14, 2, 14, 3, List.of(), List.of("up_pain_suppression"), "jaymoskingdoms:up_celestial_orbs"); // CL12
		SpellUpgrades.node("up_improved_healing_prayers", EnumSet.of(CLERIC), 11, 1, 15, 2, List.of("cle_healer"), List.of()); // CL13
		SpellUpgrades.node("up_mass_dispel", EnumSet.of(CLERIC), 13, 1, 15, 1, List.of("up_improved_healing_prayers"), List.of("up_sheltering_light")); // CL14
		SpellUpgrades.node("up_sheltering_light", EnumSet.of(CLERIC), 13, 1, 15, 3, List.of("up_improved_healing_prayers"), List.of("up_mass_dispel")); // CL15
		SpellUpgrades.node("up_improved_penance", EnumSet.of(CLERIC), 10, 1, 16, 2, List.of("pp_penance"), List.of(), "jaymoskingdoms:up_improved_penance"); // CL16
		SpellUpgrades.node("up_hysteria", EnumSet.of(CLERIC), 12, 1, 16, 1, List.of("up_improved_penance"), List.of("up_chastise"), "jaymoskingdoms:up_hysteria"); // CL17
		SpellUpgrades.node("up_chastise", EnumSet.of(CLERIC), 12, 1, 16, 3, List.of("up_improved_penance"), List.of("up_hysteria"), "jaymoskingdoms:up_chastise"); // CL18
		SpellUpgrades.node("up_improved_sanctify", EnumSet.of(CLERIC), 6, 1, 17, 2, List.of("cle_sanctify"), List.of()); // CL19
		SpellUpgrades.node("up_cleansing_light", EnumSet.of(CLERIC), 8, 1, 17, 1, List.of("up_improved_sanctify"), List.of("up_empowered_ground")); // CL20
		SpellUpgrades.node("up_empowered_ground", EnumSet.of(CLERIC), 8, 1, 17, 3, List.of("up_improved_sanctify"), List.of("up_cleansing_light")); // CL21
		SpellUpgrades.node("up_improved_barrier", EnumSet.of(CLERIC), 14, 1, 18, 2, List.of("pp_barrier"), List.of(), "jaymoskingdoms:up_improved_barrier"); // CL22
		SpellUpgrades.node("up_sacred_refuge", EnumSet.of(CLERIC), 16, 1, 18, 1, List.of("up_improved_barrier"), List.of("up_lasting_barrier"), "jaymoskingdoms:up_sacred_refuge"); // CL23
		SpellUpgrades.node("up_lasting_barrier", EnumSet.of(CLERIC), 16, 1, 18, 3, List.of("up_improved_barrier"), List.of("up_sacred_refuge"), "jaymoskingdoms:up_lasting_barrier"); // CL24
		SpellUpgrades.node("up_improved_bear_trap", EnumSet.of(THIEF, RANGER), 10, 1, 14, 2, List.of("bear_trap"), List.of(), "jaymoskingdoms:up_improved_bear_trap"); // TH16
		SpellUpgrades.node("up_serrated_traps", EnumSet.of(THIEF, RANGER), 12, 1, 14, 1, List.of("up_improved_bear_trap"), List.of("up_extensive_coverage"), "jaymoskingdoms:up_serrated_traps"); // TH17
		SpellUpgrades.node("up_extensive_coverage", EnumSet.of(THIEF, RANGER), 12, 1, 14, 3, List.of("up_improved_bear_trap"), List.of("up_serrated_traps"), "jaymoskingdoms:up_extensive_coverage"); // TH18
		SpellUpgrades.node("up_improved_throw_net", EnumSet.of(WARLORD, RANGER), 9, 1, 9, 2, List.of("throw_net"), List.of(), "jaymoskingdoms:up_improved_throw_net"); // WB8
		SpellUpgrades.node("up_ricocheting_net", EnumSet.of(WARLORD, RANGER), 11, 1, 9, 1, List.of("up_improved_throw_net"), List.of("up_reinforced_nets"), "jaymoskingdoms:up_ricocheting_net"); // WB9
		SpellUpgrades.node("up_reinforced_nets", EnumSet.of(WARLORD, RANGER), 11, 1, 9, 3, List.of("up_improved_throw_net"), List.of("up_ricocheting_net"), "jaymoskingdoms:up_reinforced_nets"); // WB10
		SpellUpgrades.node("up_holy_staff_specialisation", EnumSet.of(CLERIC, PALADIN), 2, 1, 19, 2, List.of(), List.of(), "jaymoskingdoms:up_holy_staff_specialisation"); // WE34
		SpellUpgrades.node("up_improved_holy_shock", EnumSet.of(CLERIC, PALADIN), 4, 1, 19, 1, List.of("up_holy_staff_specialisation"), List.of("up_holy_blast"), "jaymoskingdoms:up_improved_holy_shock"); // WE35
		SpellUpgrades.node("up_holy_blast", EnumSet.of(CLERIC, PALADIN), 4, 1, 19, 3, List.of("up_holy_staff_specialisation"), List.of("up_improved_holy_shock"), "jaymoskingdoms:up_holy_blast"); // WE36
		SpellUpgrades.node("up_incanters_cadence", EnumSet.of(MAGE), 3, 1, 42, 2, List.of(), List.of(), "jaymoskingdoms:up_incanters_cadence"); // CL2
		SpellUpgrades.node("pp_flash_heal", EnumSet.of(PALADIN), 5, 1, 0, 0, List.of(), List.of(), "paladins:flash_heal"); // pp_flash_heal
		SpellUpgrades.node("pp_blessed_strikes", EnumSet.of(PALADIN), 5, 1, 1, 0, List.of(), List.of(), "paladins:blessed_strikes"); // pp_blessed_strikes
		SpellUpgrades.node("pp_divine_protection", EnumSet.of(PALADIN), 9, 2, 2, 4, List.of(), List.of(), "paladins:divine_protection"); // pp_divine_protection
		SpellUpgrades.node("pp_battle_banner", EnumSet.of(PALADIN), 13, 2, 3, 3, List.of(), List.of(), "paladins:battle_banner"); // pp_battle_banner
		SpellUpgrades.node("pp_judgement", EnumSet.of(PALADIN), 9, 2, 4, 3, List.of(), List.of(), "paladins:judgement"); // pp_judgement
		SpellUpgrades.node("pp_immolation", EnumSet.of(PALADIN), 13, 2, 5, 3, List.of(), List.of(), "paladins:immolation"); // pp_immolation
		SpellUpgrades.node("pp_circle_of_healing", EnumSet.of(CLERIC), 9, 2, 4, 0, List.of(), List.of(), "paladins:circle_of_healing"); // pp_circle_of_healing
		SpellUpgrades.node("pp_lightwell", EnumSet.of(CLERIC), 13, 2, 2, 4, List.of(), List.of(), "paladins:lightwell"); // pp_lightwell
		SpellUpgrades.node("pp_holy_beam", EnumSet.of(CLERIC), 5, 1, 8, 0, List.of(), List.of(), "paladins:holy_beam"); // pp_holy_beam
		SpellUpgrades.node("pp_levitate", EnumSet.of(CLERIC), 5, 1, 8, 1, List.of(), List.of(), "paladins:levitate"); // pp_levitate
		SpellUpgrades.node("pp_penance", EnumSet.of(CLERIC), 9, 2, 8, 3, List.of(), List.of(), "paladins:penance"); // pp_penance
		SpellUpgrades.node("pp_barrier", EnumSet.of(CLERIC), 13, 2, 8, 4, List.of(), List.of(), "paladins:barrier"); // pp_barrier
	}
}
