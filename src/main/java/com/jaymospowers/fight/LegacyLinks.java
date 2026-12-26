package com.jaymospowers.fight;

import java.util.HashMap;
import java.util.Map;

/** Only the old stable group/name hashes survive in saves. Resolve them to the closest normal ability press. */
final class LegacyLinks {
	private static final Map<Integer, Integer> KEYS = new HashMap<>();

	static {
		// The old quick techniques tapped G. From Ki Wave on, they charged on V.
		for (String name : java.util.List.of("ki_blast", "ki_disc", "homing_volley", "solar_flash", "ring_of_orbs", "rising_dome", "ki_rain", "rage_scream",
			"thunderclap_ki", "aerial_charge", "dragon_rush", "pack_fang", "hammerlock", "skyward_chase", "rift_fist", "sticky_bind", "ki_weapon")) {
			add(1, "zfighter/" + name);
		}
		for (String name : java.util.List.of("ki_wave", "ki_bomb", "drill_beam", "triangle_cannon", "nova_sphere", "eye_beams", "great_breath", "twin_discs", "ring_beam",
			"purging_beam", "self_destruct")) {
			add(2, "zfighter/" + name);
		}
		for (String form : java.util.List.of("asterion", "billow", "blight", "blur", "bulwark", "cortex", "croaker", "duplex",
		"fuse", "gnasher", "gorger", "gremlin", "gyre", "hive", "howl", "keen", "knell", "locust", "lumen", "lurk", "marrow", "mirage", "murk",
		"nadir", "polestar", "prism", "prowl", "pyre", "rime", "rivet", "shade", "skitter", "slipfin", "swathe", "talon", "thornwild", "towerback",
		"tusk", "wisp", "wyrm")) {
			for (int key = 0; key < 4; key++) {
				add(key, "xenoform:" + form + "/ability_" + (key + 1));
			}
		}
		add(2, "arsenal/barrage");
		add(3, "arsenal/damocles");
		add(0, "arsenal/rack_swap");
		add(0, "arsenal/reach_through");
		add(3, "arsenal/rift_chains");
		add(0, "arsenal/stances");
		add(2, "chrono/decoys");
		add(2, "chrono/skip_behind");
		add(1, "chrono/stasis_field");
		add(3, "cryo/big_spike");
		add(1, "cryo/cold_gaze");
		add(3, "cryo/flash_freeze");
		add(1, "cryo/frost_breath");
		add(3, "cryo/ice_ball");
		add(2, "cryo/ice_javelin");
		add(2, "cryo/ice_shards");
		add(1, "cryo/ice_throw");
		add(2, "cryo/icicle_volley");
		add(2, "cryo/slide_kick");
		add(2, "darktide/black_tide");
		add(1, "darktide/crescent");
		add(3, "darktide/devouring_pit");
		add(0, "darktide/geyser");
		add(3, "darktide/stillwater_riptide");
		add(2, "darktide/strangling_lift");
		add(0, "darktide/undertow");
		add(3, "gravity/comet_ram");
		add(3, "gravity/crush");
		add(2, "gravity/fall_kick");
		add(1, "gravity/gravity_well");
		add(3, "gravity/inversion");
		add(3, "gravity/juggle_slam");
		add(0, "gravity/lift");
		add(1, "resonance/barrier_punch");
		add(0, "resonance/gauge_shriek");
		add(0, "resonance/pulse");
		add(1, "resonance/shatter");
		add(3, "smoke/banish");
		add(2, "smoke/smoke_bomb");
		add(1, "smoke/smoke_double");
		add(3, "smoke/smother");
		add(3, "web/rising_drop_kick");
		add(2, "web/v_wheel_moves");
		add(3, "web/yank");
		add(1, "wind/air_artillery");
		add(2, "wind/bolt_clap");
		add(1, "wind/bolt_rush");
		add(3, "wind/bolt_slam");
		add(3, "wind/call_lightning");
		add(1, "wind/gust_blast");
		add(2, "wind/gust_step");
		add(3, "zfighter/flash_step");
		add(1, "zfighter/great_ape_moves");
		add(2, "zfighter/ki_barrage");
		add(1, "zfighter/legend_moves");
		add(0, "zfighter/stretch_grab");
	}

	private static void add(int key, String name) {
		KEYS.put(0x20000000 + (name.hashCode() & 0x0FFFFFFF), key);
	}

	static int key(int pick) {
		return KEYS.getOrDefault(pick, Strings.NONE);
	}
}
