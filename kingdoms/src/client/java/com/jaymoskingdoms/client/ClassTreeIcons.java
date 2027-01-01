package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.gear.Crude;
import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.world.hunters.HunterSigns;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The picture on each perk's tile of the class trees: its skill's or spell's own picture where it has one, else an item that
 * says what the perk is about (as {@link SkillIcons} does on the skill web). A perk that only betters another (a spell's
 * upgrades) wears the picture of what it needs.
 */
final class ClassTreeIcons {
	/** What a tile shows: a picture, or an item. */
	private record Icon(@Nullable Identifier picture, ItemStack item) {
	}

	/** How many needed perks up a picture is looked for. */
	private static final int DEEP = 6;
	private static final Map<String, Icon> ICONS = new HashMap<>();

	private ClassTreeIcons() {
	}

	/** Draws {@code node}'s picture, 16 across, its corner at {@code x},{@code y}. */
	static void draw(GuiGraphicsExtractor g, ClassTrees.Node node, int x, int y) {
		Icon icon = of(node, 0);
		if (icon.picture != null) {
			g.blit(RenderPipelines.GUI_TEXTURED, icon.picture, x, y, 0.0F, 0.0F, 16, 16, 16, 16);
		} else {
			g.item(icon.item, x, y);
		}
	}

	private static Icon of(ClassTrees.Node node, int deep) {
		Icon known = ICONS.get(node.key());
		if (known == null) {
			known = find(node, deep);
			ICONS.put(node.key(), known);
		}
		return known;
	}

	private static Icon find(ClassTrees.Node node, int deep) {
		String key = node.key();
		if (HunterSigns.SIGNS.contains(key)) {
			return new Icon(JaymosKingdoms.id("textures/gui/sign/" + key.substring("hunter_".length()) + ".png"), ItemStack.EMPTY);
		}
		if (key.startsWith("school_")) {
			// (tools/gen_school_icons.py)
			return new Icon(JaymosKingdoms.id("textures/gui/school/" + key.substring("school_".length()) + ".png"), ItemStack.EMPTY);
		}
		if (key.startsWith("gkw_")) {
			// a Warlock's grave road is a Paladin's, perk for perk
			Icon same = ICONS.get("gkp_" + key.substring("gkw_".length()));
			if (same != null) {
				return same;
			}
		}
		Identifier own = spell(key);
		if (net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(own).isPresent()) {
			return new Icon(own, ItemStack.EMPTY);
		}
		if (node.perk() != null) {
			return new Icon(null, SkillIcons.of(node.perk()));
		}
		for (String need : node.requires()) {
			ClassTrees.Node m = deep < DEEP ? ClassTrees.node(need) : null;
			if (m != null) {
				return of(m, deep + 1);
			}
		}
		return new Icon(null, new ItemStack(Items.BOOK));
	}

	private static Identifier spell(String picture) {
		return JaymosKingdoms.id("textures/spell/" + picture + ".png");
	}

	private static void put(String key, Item item) {
		ICONS.put(key, new Icon(null, Crude.stack(item)));
	}

	private static void put(String key, String picture) {
		ICONS.put(key, new Icon(spell(picture), ItemStack.EMPTY));
	}

	static {
		// Thief
		put("thief_assassin", Items.IRON_SWORD);
		put("thief_acrobat", Items.FEATHER);
		put("thief_fingers", Items.TRIPWIRE_HOOK);
		put("thief_case", Items.SPYGLASS);
		put("thief_fence", Items.EMERALD);
		put("snatch", Items.FISHING_ROD);
		put("thief_storey", Items.LEATHER_BOOTS);
		put("thief_cutpurse", Items.GOLD_NUGGET);
		put("thief_shadow_blade", Items.NETHERITE_SWORD);
		put("thief_ghost", Items.PHANTOM_MEMBRANE);
		put("thief_switch", "key_swap_blades");
		put("thief_smoke_screen", "key_move_shroud");
		put("thief_cunning", Items.SUGAR);
		put("thief_flank", Items.SKELETON_SKULL);
		put("thief_uncanny", Items.ENDER_EYE);
		put("ft_evasion", Items.RABBIT_FOOT);
		// Mage
		put("storm_forked_spark", "forked_spark");
		put("storm_galvanic_rush", "galvanic_rush");
		put("storm_arc_jump", "lightning_bolt");
		put("storm_static_burst", "spark");
		put("storm_eye_of_the_storm", "eye_of_the_storm");
		put("storm_storm_ward", "storm_ward");
		put("storm_static_trap", "static_trap");
		put("storm_charged_roll", "charged_roll");
		put("mage_evoker", Items.FIRE_CHARGE);
		put("mage_warder", "key_spell_warding");
		put("mage_scholar", Items.WRITABLE_BOOK);
		put("mage_battle", Items.BLAZE_ROD);
		put("mage_recovery", Items.LAPIS_LAZULI);
		// Sorcerer
		put("sor_craft", "key_sigil");
		put("sor_imbue", "key_imbue");
		put("sor_ward", "key_ward_sigil");
		put("sor_twin", "key_swap_blades");
		put("sor_burst", Items.TNT);
		put("sor_linger", Items.CLOCK);
		put("sor_etched", Items.GOLDEN_SWORD);
		put("sor_hide", Items.TURTLE_HELMET);
		put("sor_quick", "key_sign_glyph");
		put("sor_chain", "chain_lightning");
		put("sor_memory", Items.MUSIC_DISC_13);
		put("sor_well", Items.WATER_BUCKET);
		put("sor_avatar", Items.NETHER_STAR);
		put("sor_scorching_flames", Items.BLAZE_POWDER);
		put("sor_hot_impact", Items.MAGMA_CREAM);
		put("sor_flame_trap", "key_spell_ember_field");
		put("sor_blazing_speed", "key_spell_fire");
		put("sor_eruption", "key_spell_fire_pillars");
		put("sor_flame_ward", "key_spell_fire_ring");
		put("sor_winters_chill", Items.SNOWBALL);
		put("sor_frostbite", Items.BLUE_ICE);
		put("sor_frost_trap", "key_spell_ice_field");
		put("sor_arctic_reflex", Items.POWDER_SNOW_BUCKET);
		put("sor_cold_snap", Items.ICE);
		put("sor_frost_ward", "key_spell_frost_wave");
		put("sor_flame_volley", "key_flame_volley");
		put("sor_flame_shot", "arch_fire_arrow");
		// Ranger
		put("ranger_beasts", Items.BONE);
		put("ranger_eye", Items.SPYGLASS);
		put("ranger_dress", Items.BEEF);
		put("ranger_fletch", Items.ARROW);
		put("ranger_stalker", Items.SHORT_GRASS);
		put("ranger_warden", "key_hunter_senses");
		put("ranger_heart", "ranged_deadeye");
		put("ranger_guiding_winds", "key_spell_guiding_winds");
		put("ranged_cadence", Items.CROSSBOW);
		put("ranger_bounty", Items.GOLD_INGOT);
		put("ranger_frost", "ranged_frost_shot");
		put("ranger_war", "arch_powder_keg");
		put("ranger_quick_draw", Items.BOW);
		put("ranger_ricochet", "arch_ricochet");
		put("ranger_crippling_shot", "arch_crippling_shot");
		put("ranger_vanish", "arch_vanish");
		put("ranger_chilling_shots", Items.SNOWBALL);
		put("ranger_shatter", Items.AMETHYST_SHARD);
		put("ranger_volley", "arch_volley");
		put("ranger_ice_burst", "arch_ice_burst");
		put("ranger_polar_bond", Items.POLAR_BEAR_SPAWN_EGG);
		put("ranger_point_blank", Items.TARGET);
		put("ranger_double_nock", "arch_double_nock");
		put("ranger_pinning_shot", "arch_pinning_shot");
		put("ranger_fire_arrow", "arch_fire_arrow");
		put("ranger_powder_keg", "arch_powder_keg");
		put("ranger_line_of_fire", "arch_line_of_fire");
		put("ranger_hunter", Items.CREEPER_HEAD);
		put("ranger_mark", "key_move_mark");
		// Warblade and Brute
		put("wb_measured", Items.IRON_SWORD);
		put("wb_riposte", "key_move_riposte");
		put("wb_board", Items.SHIELD);
		put("wb_two_handed", "form_wheel_cut");
		put("wb_read", Items.ENDER_EYE);
		put("wb_commander", "key_stance_command");
		put("wb_duelist", "form_cross_slash");
		put("wb_perfect", "key_perfect_form");
		put("wb_blood_up", Items.REDSTONE);
		put("wb_pain_feeds", "brute_blood_price");
		put("wb_reckless", Items.GOLDEN_AXE);
		put("wb_juggernaut", Items.NETHERITE_CHESTPLATE);
		put("wb_shrug", Items.ANVIL);
		put("wb_blackout", Items.TOTEM_OF_UNDYING);
		put("wb_bloodlust", "key_reap");
		put("wb_rampage", "key_rampage");
		put("wb_wounds", "key_hemorrhage");
		put("wb_blood_price", "brute_blood_price");
		put("wb_twin_axes", Items.IRON_AXE);
		put("wb_wild_rage", "key_flurry");
		put("wb_haul_in", "brute_haul_in");
		put("wb_reckoning", "brute_reckoning");
		put("wb_headsmans_leap", "brute_headsmans_leap");
		put("br_skull", Items.SKELETON_SKULL);
		put("br_scar", Items.LEATHER);
		put("br_danger", Items.ARROW);
		// Warlord
		put("wl_drilled", Items.IRON_HELMET);
		put("wl_wall", Items.SHIELD);
		put("wl_far", Items.GOAT_HORN);
		put("wl_wind", "key_move_stand_again");
		put("wl_inspire", "key_inspiring_word");
		put("wl_surge", "key_action_surge");
		put("wl_indom", Items.IRON_CHESTPLATE);
		put("wl_warsong", "key_war_cry");
		put("wl_wardsong", Items.BELL);
		// Marksman
		put("mm_aim", Items.SPYGLASS);
		put("mm_load", Items.GUNPOWDER);
		put("mm_called", Items.TARGET);
		put("mm_quick", Items.REPEATER);
		put("mm_precision", "ranged_deadeye");
		put("mm_powder", Items.SPONGE);
		put("mm_sharp", Items.ENDER_EYE);
		put("mm_slinger", Items.LEATHER_LEGGINGS);
		// Tinker and Artificer
		put("bench_smith", Items.SMITHING_TABLE);
		put("bench_upgrades", Items.IRON_NUGGET);
		put("bench_trick", Items.FIREWORK_ROCKET);
		put("bench_kit", "key_field_kit");
		put("tink_hands", Items.GLOWSTONE_DUST);
		put("tink_contraption", Items.TNT_MINECART);
		put("tink_dismantle", Items.SHEARS);
		put("tink_pup", Items.BONE);
		put("tink_defender", Items.WOLF_ARMOR);
		put("tink_hound", Items.WOLF_SPAWN_EGG);
		put("tink_imitation", Items.WRITABLE_BOOK);
		put("tink_implant", Items.REDSTONE_BLOCK);
		put("tink_nerves", Items.COPPER_INGOT);
		put("tink_clock", Items.CLOCK);
		put("tink_scrap", Items.IRON_NUGGET);
		put("tinker_siege_mark", "key_siege_mark");
		put("art_keen", Items.SPYGLASS);
		put("art_deep", "key_infuse");
		put("art_long", Items.GLASS_BOTTLE);
		put("art_twice", Items.BREWING_STAND);
		put("art_mending", "key_reforge");
		put("art_flash", Items.GLOWSTONE);
		// Rider
		put("rid_wind", Items.FEATHER);
		put("rid_whisper", Items.APPLE);
		put("rid_lancer", "form_couched_lance");
		put("rid_archer", Items.BOW);
		put("rid_stay", Items.SADDLE);
		put("rid_trick", "key_spur");
		put("rid_cavalier", Items.IRON_HORSE_ARMOR);
		put("rid_outrider", Items.SUGAR);
		put("rid_herd", Items.GOAT_HORN);
		put("rid_banner", Items.BANNER.pick(DyeColor.WHITE));
		put("rid_bonded", "key_move_ride");
		put("rid_legend", "key_spell_spectral_steed");
		put("rid_farrier", Items.GOLDEN_CARROT);
		put("rid_seat", Items.HAY_BLOCK);
		// Monk
		put("monk_breath", "key_ki_sense");
		put("monk_stun", "key_stunning_blow");
		put("monk_deflect", Items.ARROW);
		put("monk_flurry", "key_flurry");
		put("monk_wind", "key_wind_storm_landing");
		put("monk_open_hand", "key_move_shove");
		put("monk_iron_body", Items.IRON_BLOCK);
		put("monk_force", Items.NETHER_STAR);
		put("monk_still", "key_wheel_meditate");
		put("monk_quivering", "key_move_skull_break");
		put("monk_empty", Items.GLASS);
		put("monk_stone_fists", "force_stone_fists");
		put("monk_rushing_fists", "force_rushing_fists");
		put("monk_binding_light", "force_binding_light");
		put("monk_hundred_fists", "key_barrage");
		put("monk_great_palm", "force_great_palm");
		put("monk_force_sphere", "force_sphere");
		put("monk_step", Items.WHEAT_SEEDS);
		put("monk_palm", Items.OAK_LOG);
		put("monk_fast", Items.BOWL);
		put("monk_purity", Items.MILK_BUCKET);
		// Paladin and Cleric
		put("pal_wells", "key_lay_on_hands");
		put("pal_smite", "key_smite");
		put("pal_shield", "key_move_shared_ward");
		put("pal_aura", Items.BEACON);
		put("pal_oath", "key_move_mend");
		put("pal_sense", "key_move_sense");
		put("pal_courage", Items.GOLDEN_HELMET);
		put("pal_warding", "key_spell_warding");
		put("pal_vigil", Items.SOUL_LANTERN);
		put("pal_stead", Items.SHIELD);
		put("pal_avenger", Items.GOLDEN_SWORD);
		put("pal_redeemer", Items.WHITE_TULIP);
		put("pal_beacon", Items.LANTERN);
		put("pal_sun", "key_sun_orb");
		put("pal_health", Items.MILK_BUCKET);
		put("cle_devout", "key_move_turn_back");
		put("cle_bless", "key_bless");
		put("cle_sanctify", "key_sanctify");
		put("cle_rites", Items.WRITABLE_BOOK);
		put("cle_healer", "key_spell_healing_cloud");
		put("cle_war_priest", Items.MACE);
		put("cle_patron", "key_boon");
		put("cle_destroy", Items.WITHER_SKELETON_SKULL);
		put("cle_steady", "key_move_steady");
		put("cle_candle", Items.CANDLE);
		put("cle_shepherd", Items.WOOL.pick(DyeColor.WHITE));
		put("cle_exorcist", "key_spell_dispel");
		put("cle_inter", Items.TOTEM_OF_UNDYING);
		put("cle_sun", "key_sun_orb");
		put("pp_flash_heal", Items.GLISTERING_MELON_SLICE);
		put("pp_blessed_strikes", Items.GOLDEN_SWORD);
		put("pp_divine_protection", "key_move_aegis");
		put("pp_battle_banner", Items.BANNER.pick(DyeColor.WHITE));
		put("pp_judgement", Items.GOLDEN_AXE);
		put("pp_immolation", Items.CAMPFIRE);
		put("pp_circle_of_healing", "key_spell_restoration");
		put("pp_lightwell", "key_move_hearthlight");
		put("pp_holy_beam", "key_spell_dawn_ray");
		put("pp_levitate", "key_spell_feather_fall");
		put("pp_penance", "key_spell_dawn_wisp");
		put("pp_barrier", "key_spell_sanctuary");
		// the grave knights (a Paladin's and a Warlock's)
		put("gkp_road", Items.SOUL_LANTERN);
		put("gkp_blood", "grave_bloodtide");
		put("gkp_frost", "grave_winter_breath");
		put("gkp_plague", "grave_plague_burst");
		put("gkp_grip", "grave_grip");
		put("gkp_heartblow", "grave_heartblow");
		put("gkp_rime", "grave_rime_blow");
		put("gkp_pestilence", Items.POISONOUS_POTATO);
		put("gkp_call", "grave_call");
		put("gkp_bloodtide", "grave_bloodtide");
		put("gkp_cold", "grave_cold");
		put("gkp_bone_rend", "grave_bone_rend");
		put("gkp_ghoul", "grave_ghoul");
		// Druid
		put("dru_shapes", "key_wild_shape");
		put("dru_long", Items.CLOCK);
		put("dru_foxstag", Items.SWEET_BERRIES);
		put("dru_moon", "key_spell_moonbeam");
		put("dru_land", "key_spell_plant_growth");
		put("dru_spores", Items.RED_MUSHROOM);
		put("dru_instinct", "key_move_sense");
		put("dru_pack", Items.BONE);
		put("dru_bark", "key_barkskin");
		put("dru_elder", Items.OAK_SAPLING);
		put("dru_rites", "key_spell_wild_bloom");
		put("dru_tongue", "key_spell_speak_animals");
		put("dru_thumb", Items.WHEAT);
		put("dru_hide", Items.LEATHER);
		put("dru_paws", Items.RABBIT_FOOT);
		put("dru_heart", "key_renewal");
		put("dru_green", "key_wild_vine");
		put("dru_bloom", "key_wild_patch");
		put("dru_wood_walk", "key_wood_walk");
		put("dru_sizes", "key_size_up");
		put("dru_ray", "key_shrink_ray");
		put("dru_recovery", Items.MOSS_BLOCK);
		// Warlock
		put("wlk_slots", "key_next_shape");
		put("wlk_creditor", Items.CLOCK);
		put("wlk_bolt", "key_pact_bolt");
		put("wlk_kind", "key_settle_debt");
		put("wlk_renege", "key_renege");
		put("wlk_blade", Items.NETHERITE_SWORD);
		put("wlk_chain", "key_familiar_send");
		put("wlk_tome", Items.ENCHANTED_BOOK);
		put("wlk_arcanum", Items.NETHER_STAR);
		put("wlk_sight", "key_wheel_darkvision");
		put("wlk_time", "key_spell_deaths_door");
		put("wlk_tithe", Items.GOLD_NUGGET);
		put("wlk_usury", Items.GOLD_INGOT);
		put("wlk_hand", "key_move_far_hand");
		put("wlk_vigor", Items.REDSTONE);
		put("wlk_shadows", Items.NETHERITE_CHESTPLATE);
		put("wlk_agony", "key_spell_black_flame");
		// Hunter
		put("hunter_lunge", "hunt_lunge");
		put("hunter_overhead", "hunt_overhead");
		put("hunter_spin", "hunt_spin");
		put("hunter_trance", "hunt_trance");
		put("hunter_roll_glyph", Items.COBWEB);
		put("hunter_roll_flame", "key_spell_fire_ring");
		put("hunter_footwork", Items.LEATHER_BOOTS);
		// the schools' and roads' own betterments, which need no one perk
		put("up_arcane_staff_specialisation", Items.BREEZE_ROD);
		put("up_conjured_arcane_charge", Items.AMETHYST_CLUSTER);
		put("up_arcane_endurance", Items.AMETHYST_SHARD);
		put("up_fire_staff_specialisation", Items.BLAZE_ROD);
		put("up_blast_radius", Items.TNT);
		put("up_blast_punch", Items.WIND_CHARGE);
		put("up_frost_staff_specialisation", Items.ICE);
		put("up_frost_bounce", Items.SNOWBALL);
		put("up_lingering_chill", Items.BLUE_ICE);
		put("up_concussive_shot", Items.ARROW);
		put("up_hunters_rhythm", Items.CROSSBOW);
		put("up_quick_draw", Items.BOW);
		put("up_tactical_maneuver", Items.RABBIT_FOOT);
		put("up_supercharge", Items.SPECTRAL_ARROW);
		put("up_deflection", Items.SHIELD);
		put("up_coated_blades", Items.SPIDER_EYE);
		put("up_fracture", Items.BONE);
		put("up_sidestep", Items.FEATHER);
		put("up_opportunist", Items.IRON_SWORD);
		put("up_preparation", Items.CLOCK);
		put("up_vitality", Items.GOLDEN_APPLE);
		put("up_catch_your_breath", Items.SUGAR);
		put("up_killing_spree", Items.SKELETON_SKULL);
		put("up_intercept", "key_charge");
		put("up_enrage", Items.REDSTONE);
		put("up_shockwave", "form_ground_stomp");
		put("up_redoubt", Items.IRON_CHESTPLATE);
		put("up_vengeance", Items.GOLDEN_SWORD);
		put("up_conviction", "key_smite");
		put("up_blessing_of_freedom", Items.LEAD);
		put("up_improved_lay_on_hands", "key_lay_on_hands");
		put("up_divine_strength", Items.BLAZE_POWDER);
		put("up_cleanse", Items.MILK_BUCKET);
		put("up_ardent_defender", Items.GOLDEN_CHESTPLATE);
		put("up_healing_focus", Items.GLISTERING_MELON_SLICE);
		put("up_fade", Items.PHANTOM_MEMBRANE);
		put("up_pain_suppression", Items.HONEY_BOTTLE);
		put("up_celestial_orbs", "key_sun_orb");
		put("up_holy_staff_specialisation", Items.GLOWSTONE_DUST);
		put("up_improved_holy_shock", Items.GLOWSTONE);
		put("up_holy_blast", Items.FIREWORK_STAR);
		put("up_incanters_cadence", Items.NOTE_BLOCK);
	}
}
