# Mebahel's quests in Kingdoms

Reviewed [Mebahel's Villager Quests and Companions](https://www.curseforge.com/minecraft/mc-mods/mebahels-rpg-villager-quests-and-companions/files/10634512), Fabric 26.3 release 5.1.2, against Kingdoms at f7dc4842ef. These are adaptation estimates from the released data and decompiled logic. No source files or dialogue were imported. Keep [Mebahel's profile](https://www.curseforge.com/members/mebahel/projects) and the project link in each relevant changelog, as requested on Discord.

## Kingdoms adaptations

The table links each original group to its playable definition. The 89 entries became 23 branching tales and seven repeatable jobs. Another 87 board configurations became repeatable notices. These adaptations combine chapters, rewrite dialogue, rename the cast and use Kingdoms objectives and rewards. Two Knocks and The Last Fare remain separate.

### Where to meet the six potential companions

Ask villagers in these trades for a story. The offer to join comes at the end of a surviving route. A spared fighter stays in the story without triggering the usual delayed recruitment visit.

| Companion | Story | Villager trades |
|---|---|---|
| Sovren Mere | The Watch at Low Water | armorer, weaponsmith, cleric |
| Issen Pennant | The Extra Chair | librarian, cartographer |
| Branik Sedge | An Axe on the Step | fletcher, farmer, butcher |
| Veska Flint | The Bent Medal | armorer, toolsmith, cartographer |
| Keth Orven | The Tax on Names | cleric, librarian, mason |
| Dovel Marran | His Own Spade | cleric, mason |

### Differences to playtest

Expeditions count a visit during the active step and check inventory on return. Proof can be carried in advance. Companions stay in the home world, including the undertaker at the kiln. Structure searches fall back to a wilderness site. The ten optional dragon hunts use local enemies. Books, settlement construction, escorts and battles use the pack’s existing systems. Test surrender, reloads, declined offers and portal travel in a world before release.

## Original assessment

### Inventory and fit

The 89 distinct definitions group into 15 multi-part stories (74 definitions) and 15 single entries. The grouping follows quest links, delayed offers, trait gates and recurring characters. It is an editorial grouping. All 89 can supply material for adaptation. Individual files include alternate endings, so adding the file counts overstates the number of independent adventures.

- **Story** covers 18 groups (62 entries). Adapt with [Kingdoms tales](StoryQuests-Plan.md), including investigations, conditional dialogue, letters, timed visits, staged battles and building. Substitute local places and objectives where exact upstream triggers differ.
- **Travel** covers five groups (20 entries). Preserving their routes calls for dimension-aware goals, return locations and, in some cases, transferring a companion. Test death and reconnects on both sides of a portal.
- **Job** covers seven single entries. Fold these into local work and board contracts to avoid duplicate errands.

The mercy and recruit columns give the numbered entries in the index below, not a required play order. Mercy marks 19 definitions across 14 groups where a threat allows sparing, including the witch using the loader default. Some choices are negotiations. Five definitions set a quest-wide recruitment flag. Ledger Without Chains sets one on a specific threat. Recruitment availability depends on the chosen route.

| Group | Fit | Files | Mercy | Recruit | Proposed Kingdoms treatment | Kingdoms adaptation |
|---|---|---:|---|---|---|---|
| The Armed Dead | Story | 6 | 1 | 6 | Hollow guard. Let players hear him before combat. Preserve both the sealed gate and the memorial route. Recruit after the oath. | [The Watch at Low Water](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/the_watch_at_low_water.json) |
| Blackthorn | Story | 4 | 2 | 4 | Skeleton Hollow steward. Link the courier to the book in the house. Stage a place at dinner, a vigil and a defence. | [The Extra Chair](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/the_extra_chair.json) |
| No Banner | Story | 6 | 2 | 6 | Vile Soul illager. Let testimony change the trial and earn an ally after the last stand. | [An Axe on the Step](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/an_axe_on_the_step.json) |
| False Hero | Story | 7 | 2, 6 | 7 | Vile Soul witness. Tie the later courier and escort to the spared witness. Let the lord keep his public reputation if the witness dies. | [The Bent Medal](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/the_bent_medal.json) |
| The Last Heat | Story | 3 | - | - | Use a village forge and a Hollow smith. Keep the dead miners separate from the named smith. | [Embers in the Tongs](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/embers_in_the_tongs.json) |
| Mad Scientist | Story | 6 | 4 | - | A Hollow patient can testify. Preserve the two distinct finales even though their display titles match. | [The Thirteenth Cup](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/the_thirteenth_cup.json) |
| The Witch at the Hut | Story | 4 | 1 | - | Keep the healer and use a Vile Soul conspirator. Let mercy open the brewing and investigation route. | [Bitter in the Cup](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/bitter_in_the_cup.json) |
| The Captain's Share | Story | 2 | 1 | - | A drowned Hollow collects the unpaid crew shares. Tie the reckoning to a delayed visit. | [Twelve Empty Hammocks](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/twelve_empty_hammocks.json) |
| Instructions for My Own Funeral | Story | 3 | 2 | - | Use a returning Hollow and delayed letters. Carry the player's first decision through later funerals. | [Bury Me on a Tuesday](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/bury_me_on_a_tuesday.json) |
| Among the Dead | Story | 1 | 1 | - | Make recognition matter. Keep the disguised researcher distinct from genuinely turned Hollows. | [A Poor Imitation](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/a_poor_imitation.json) |
| Please Return the Ship | Story | 1 | 1 | - | Use the wreck as a salvage dispute with a drowned Hollow who can answer for the missing ship. | [Overdue by a Tide](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/overdue_by_a_tide.json) |
| A Very Reasonable Treasure Map | Story | 1 | - | - | Keep the absurd errands and map clues. Place the encounter at a known ruin. | [The Cod Clause](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/the_cod_clause.json) |
| The House That Owes Me Money | Story | 1 | - | - | Use a vacant village house, records and Vile Soul debt collectors. | [Rent from the Roof](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/rent_from_the_roof.json) |
| The Man Who Buried Himself | Story | 1 | - | - | Use a mine rescue with a blocked passage and a timed search. | [Behind Four Stones](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/behind_four_stones.json) |
| The Mine That Listens | Story | 1 | - | - | Use the blast step at a marked obstruction. Exact spawner destruction needs a more specific check. | [Under the Echo](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/under_the_echo.json) |
| Village Arrival | Story | 3 | - | - | Preserve a household across three commissions. Let its requests change as it settles in. | [A Clock Above the Door](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/a_clock_above_the_door.json) |
| Most Important Cow | Story | 6 | 4 | - | Keep the cow. Use a Vile Soul negotiator and diverge into escort or village defence. | [Her Grace of the Briar](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/her_grace_of_the_briar.json) |
| Village Defence | Story | 6 | - | - | Use the watch and a staged defence, then investigate the bounty. Substitute a funded guard muster for counting newly created golems. | [The Bell Has Two Clappers](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/the_bell_has_two_clappers.json) |
| Ash Court | Travel | 9 | 7, 8, 9 | 9 | Use a skeletal Hollow court and a conditional recruit. Track the Nether crossings and who still owes a debt. | [The Tax on Names](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/the_tax_on_names.json) |
| Undertaker of Red Sand | Travel | 4 | 1 | 4 | Use a husk-like Hollow. Keep the same escort through the Nether and back. The final entry has objectives and recruitment. | [His Own Spade](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/his_own_spade.json) |
| The Fourth Member | Travel | 5 | 2, 3, 5 | - | Link a remembered companion across deaths, delayed encounters and the End. Preserve the conditional order. | [The Spare Bedroll](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/the_spare_bedroll.json) |
| The Ash Merchant | Travel | 1 | - | - | Use Hornkin traders. Track the trip through the portal and the bastion search. | [Receipts in Soot](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/receipts_in_soot.json) |
| The Man Who Came Back Warm | Travel | 1 | - | - | Tie the written trail to travel into the Nether, a fortress and the return journey. | [Snow on a Hot Coat](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/snow_on_a_hot_coat.json) |
| Flame in the Mineshaft | Job | 1 | - | - | A mine clearance job. Keep the blaze as a hazard. | [A Hot Seam](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/posting_hot_seam.json) |
| Stone and Timber | Job | 1 | - | - | A delivery to another settlement, with a named recipient. | [Roof Beams for the Neighbours](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/posting_roof_beams.json) |
| Skeleton Patrol | Job | 1 | - | - | Fold into a patrol contract. | [Bent Arrows](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/posting_bent_arrows.json) |
| Zombie Cleanup | Job | 1 | - | - | Use hostile dead for the quota. Exclude named and recruited Hollows. | [Cold Hands](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/posting_cold_hands.json) |
| Creeper Problem | Job | 1 | - | - | A settlement defence bounty. | [Broken Wall](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/posting_broken_wall.json) |
| Room for New Neighbors | Job | 1 | - | - | A construction commission. Check the completed home. | [Another Place at Table](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/posting_new_hearth.json) |
| A Pen for the First Herd | Job | 1 | - | - | An enclosure and livestock delivery. Validate that the animals arrive alive. | [The First Litter](../kingdoms/src/main/resources/data/jaymoskingdoms/tales/posting_first_litter.json) |

## Repeatable board work

The board manager pools seven categories separately from the story loader. The release contains 87 rows across 33 elite hunts, 19 deliveries, 18 enemy groups, five ordinary hunts, four escorts, four incursions and four protection jobs. Ten elite rows reference Ice and Fire or Saints Dragons. Substitute pack creatures or gate those entries on the relevant content. The other 77 rows have no such direct dependency. Availability still depends on loaded entities, structures, board level and reward tables.

## How the count was checked

Vineflower 1.12.0 decompiled the Fabric jar, SHA-256 `6c15f34c54e9252e96620a129a38e8b9be85b4e9d611138341f1189649c37e78`. QuestManager scans the quests tree, taking each filename as its identifier. All 89 JSON files parsed with unique names, including 11 quest books and seven delayed entries already counted in their groups. QuestBoardKillQuestManager.contractChoices supplies the seven board categories. Checked the recruitment flags against QuestCompanionManager and the six named dialogue profiles. Static inspection cannot confirm every offer is reachable in play. No dev client or server was run.

## Source IDs by group

All IDs use the `mebahelrpgrquest` namespace. Each appears once.

- **The Armed Dead** 1. `armed_zombie_chain_1_ruined_portal`, 2. `armed_zombie_chain_kill_2_seal_the_gate`, 3. `armed_zombie_chain_kill_3_ashes_at_the_frame`, 4. `armed_zombie_chain_spare_2_forgotten_road`, 5. `armed_zombie_chain_spare_3_name_in_iron`, 6. `armed_zombie_chain_spare_4_oath_of_ash`

- **Blackthorn** 1. `blackthorn_chain_1_the_courier_who_never_returned`, 2. `blackthorn_chain_2_a_place_set_for_no_one`, 3. `blackthorn_chain_3_the_final_guest`, 4. `blackthorn_chain_4_a_seat_for_the_dead`

- **No Banner** 1. `no_banner_vindicator_chain_1_bread_at_the_shrine`, 2. `no_banner_vindicator_chain_2_the_no_banner_axe`, 3. `no_banner_vindicator_chain_kill_3_ashes_without_witness`, 4. `no_banner_vindicator_chain_spare_3_names_in_ash`, 5. `no_banner_vindicator_chain_spare_4_trial_by_bell`, 6. `no_banner_vindicator_chain_spare_5_oath_without_banner`

- **False Hero** 1. `false_hero_chain_1_a_hero_trophy`, 2. `false_hero_chain_2_the_last_witness`, 3. `false_hero_chain_kill_3_convenient_silence`, 4. `false_hero_chain_spare_3_name_beneath_medal`, 5. `false_hero_chain_spare_4_the_false_hero`, 6. `false_hero_rusk_debt_of_breath`, 7. `false_hero_rusk_no_banner_behind_me`

- **The Last Heat** 1. `smith_last_heat_chain_1_coals_for_the_cold_forge`, 2. `smith_last_heat_chain_2_the_hammer_remembers`, 3. `smith_last_heat_chain_3_the_burnt_smith`

- **Mad Scientist** 1. `mad_scientist_chain_1_a_cure_for_the_common_death`, 2. `mad_scientist_chain_2_the_control_group`, 3. `mad_scientist_chain_3_the_assistants_last_notes`, 4. `mad_scientist_chain_4_patient_thirteen`, 5. `mad_scientist_chain_kill_5_the_grand_demonstration`, 6. `mad_scientist_chain_spare_5_the_grand_demonstration`

- **The Witch at the Hut** 1. `witch_chain_1_hut_threat`, 2. `witch_chain_2_healing_brews`, 3. `witch_chain_3_thorns_brothers`, 4. `witch_chain_4_evoker_conspiracy`

- **The Captain's Share** 1. `questbook_the_captains_share`, 2. `captains_share_return_the_shares`

- **Instructions for My Own Funeral** 1. `questbook_instructions_for_my_own_funeral`, 2. `garrick_second_funeral`, 3. `garrick_third_funeral`

- **Among the Dead** 1. `zombie_disguise_friend`

- **Please Return the Ship** 1. `questbook_please_return_the_ship`

- **A Very Reasonable Treasure Map** 1. `questbook_a_very_reasonable_treasure_map`

- **The House That Owes Me Money** 1. `questbook_the_house_that_owes_me_money`

- **The Man Who Buried Himself** 1. `questbook_the_man_who_buried_himself`

- **The Mine That Listens** 1. `sculk_mineshaft_investigation`

- **Village Arrival** 1. `village_arrival_1_clock`, 2. `village_arrival_2_armour_stand`, 3. `village_arrival_3_fireplace_supplies`

- **Most Important Cow** 1. `most_important_cow_chain_1_an_audience_with_her_majesty`, 2. `most_important_cow_chain_2_the_cow_has_spoken`, 3. `most_important_cow_chain_3_the_woman_who_knew_the_bell`, 4. `most_important_cow_chain_4_the_price_of_a_queen`, 5. `most_important_cow_chain_bargain_5_a_quiet_road`, 6. `most_important_cow_chain_refuse_5_long_live_the_queen`

- **Village Defence** 1. `village_defense_chain_1_iron_for_the_watch`, 2. `village_defense_chain_2_raise_the_iron_golems`, 3. `village_defense_chain_3_the_bell_and_the_raid`, 4. `village_defense_chain_4_the_road_remembers`, 5. `village_defense_chain_5_smoke_on_the_milestones`, 6. `village_defense_chain_6_the_second_bell`

- **Ash Court** 1. `ash_court_chain_1_bones_beneath_the_village`, 2. `ash_court_chain_2_the_bone_anchor`, 3. `ash_court_chain_3_a_skull_for_proof`, 4. `ash_court_chain_4_the_warm_skull`, 5. `ash_court_chain_5_black_glass_road`, 6. `ash_court_chain_6_the_court_answers`, 7. `ash_court_chain_7_names_under_stone`, 8. `ash_court_chain_8_the_last_debt`, 9. `ash_court_orr_veyl_ledger_without_chains`

- **Undertaker of Red Sand** 1. `undertaker_chain_1_graves_without_names`, 2. `undertaker_chain_2_the_grave_he_cannot_fill`, 3. `undertaker_chain_3_where_the_dead_were_sent`, 4. `undertaker_chain_4_not_currently_available`

- **The Fourth Member** 1. `questbook_the_fourth_member`, 2. `merrick_remembers_you`, 3. `merrick_a_place_you_remember`, 4. `merrick_the_end_remembers`, 5. `the_sixth_voice`

- **The Ash Merchant** 1. `questbook_the_ash_merchant`

- **The Man Who Came Back Warm** 1. `questbook_the_man_who_came_back_warm`

- **Flame in the Mineshaft** 1. `blaze_mineshaft_threat`

- **Stone and Timber** 1. `delivery_cobblestone_oak_log_other_village`

- **Skeleton Patrol** 1. `kill_10_skeletons`

- **Zombie Cleanup** 1. `kill_10_zombies`

- **Creeper Problem** 1. `kill_5_creepers`

- **Room for New Neighbors** 1. `village_new_home`

- **A Pen for the First Herd** 1. `village_pig_enclosure`
