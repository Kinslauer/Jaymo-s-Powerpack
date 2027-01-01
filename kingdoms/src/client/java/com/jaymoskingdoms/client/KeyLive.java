package com.jaymoskingdoms.client;

import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.night.vampires.NightGifts;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Patrons;
import com.jaymoskingdoms.dragons.WindDragon;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;

/**
 * Andy (2026-12-13): "When you get an overlapping technique, a window should open telling you, and allow you to rebind
 * or unbind right there." Jaymo's Powers opens that window, counting only keys that do something for you now; this tells
 * it which of Kingdoms' keys do (a class's key only with a class, a vampire's only for a vampire, a dragon's only riding
 * one), through the object share {@code jaymospowers:key_live}, and which shares are planned ({@code jaymospowers:key_planned}):
 * leaning is Sneak with Q or E, so it never clashes with dropping an item or the inventory. Immersive Aircraft's keys
 * count only aboard one of its aircraft, and its flight controls share the walking keys on purpose. Keys only for one moment
 * (the plan's layers, the medallion's marks, a thrall's wake, a captive's strike) never count.
 */
final class KeyLive {
	static final String SHARE_LIVE = "jaymospowers:key_live", SHARE_PLANNED = "jaymospowers:key_planned";

	private KeyLive() {
	}

	@SuppressWarnings("unchecked")
	static void register() {
		var share = FabricLoader.getInstance().getObjectShare();
		share.putIfAbsent(SHARE_LIVE, new java.util.concurrent.ConcurrentHashMap<String, Predicate<Player>>());
		share.putIfAbsent(SHARE_PLANNED, java.util.concurrent.ConcurrentHashMap.<String>newKeySet());
		if (!(share.get(SHARE_LIVE) instanceof Map<?, ?> raw) || !(share.get(SHARE_PLANNED) instanceof Set<?> rawPlanned)) {
			return;
		}
		Map<String, Predicate<Player>> live = (Map<String, Predicate<Player>>)raw;
		Set<String> planned = (Set<String>)rawPlanned;
		String k = "key.jaymoskingdoms.";
		live.put(k + "*", p -> true);
		Predicate<Player> never = p -> false;
		Predicate<Player> horse = p -> p.getVehicle() instanceof AbstractHorse;
		live.put(k + "imbue", p -> Classes.classOf(p) != null);
		live.put(k + "growth", p -> Classes.classOf(p) != null);
		live.put(k + "second_class", p -> Classes.second(p) != null);
		live.put(k + "trick", horse);
		live.put(k + "free_rein", horse);
		live.put(k + "dragon_breath", p -> p.getVehicle() instanceof WindDragon);
		live.put(k + "dragon_bite", p -> p.getVehicle() instanceof WindDragon);
		live.put(k + "night_dash", p -> NightGifts.gift(p) != null);
		live.put(k + "night_pound", p -> NightGifts.gift(p) != null);
		live.put(k + "werewolf_shift", p -> NightGifts.gift(p) != null && NightGifts.gift(p).kind() == NightGifts.WEREWOLF);
		live.put(k + "frost_prison", p -> Heritage.of(p) != null);
		live.put(k + "ash_rot", p -> Patrons.of(p) == Patron.ASH_WHISPERER);
		live.put(k + "plan_layer_*", never);
		live.put(k + "medallion_mark_*", never);
		live.put(k + "thrall_wake", never);
		live.put(k + "strike_captive", never);
		planned.add(k + "lean_left|key.drop");
		planned.add(k + "lean_right|key.inventory");
		// Immersive Aircraft's keys work only aboard one of its aircraft; its flight controls sit on the walking keys
		// (and on each other) on purpose (AircraftCompat, mixin/aircraft/AircraftKeysMixin)
		String air = "key.immersive_aircraft.";
		live.put(air + "*", p -> com.jaymoskingdoms.AircraftCompat.aircraft(p.getRootVehicle()));
		for (String kind : new String[] {"multi_", "fallback_"}) {
			for (String walking : new String[] {"key.left", "key.right", "key.forward", "key.back", "key.jump", "key.sneak", "key.use"}) {
				planned.add(air + kind + "*|" + walking);
			}
			planned.add(air + kind + "*|" + air + kind + "*");
		}
	}
}
