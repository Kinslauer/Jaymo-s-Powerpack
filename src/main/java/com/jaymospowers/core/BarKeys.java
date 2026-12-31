package com.jaymospowers.core;

import com.jaymospowers.api.Power;
import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.power.ember.Cinderfall;
import com.jaymospowers.power.ember.FlameAvatar;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.zfighter.incursion.WorldPower;
import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigCall;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.player.Player;

/**
 * Powers' keys that can go on the RPG skill bar (Dege, 2026-12-13: "Any other skills should be able to go on the toolbar
 * as well"; picks page "Rebind and takedowns windows"), for Jaymo's Kingdoms' skill bar source, by reflection: each power
 * key ({@link #POWER} plus R, G, V, B, Z, C or X). They start hidden there; the player adds the ones they want on the
 * Skill Bar page. A bar key works the move on the client, as its own key would ({@code client.BarKeysClient}): the
 * server casts nothing. (The saved string stances' keys went with the old fight, 2026-12-25.)
 * <p>
 * (Andy, 2026-12-31: "All player abilities from classes heritage or otherwise should be able to put on the skillbar") And
 * everything else a power, a rig, the nanites or a lesson gives: the moves with a key of their own beside the power keys
 * ({@link #EXTRA}, {@link #RIG}, {@link #NANITES}), a Flame Avatar's three and an Emberborn's Cinderfall, a rig's moves on the
 * power keys ({@link #RIG_MOVE}), and what only the ] wheel had ({@link #WHEEL}, a slot's id there).
 */
public final class BarKeys {
	public static final String POWER = "power_";
	/** The power keys, as the bar names them, in {@code client.ReadyMove#SLOTS}' order. */
	public static final String[] LETTERS = {"r", "g", "v", "b", "z", "c", "x"};
	/** A rig's move on power key R, G, V, B or C, with no power of one's own: this and the letter. */
	public static final String RIG_MOVE = "rig_move_";
	/** A slot of the ] wheel: this and its id. */
	public static final String WHEEL = "wheel_";
	/** A nanite key: this and its name after {@code key.jaymosnanites.}. */
	public static final String NANITE = "nanite_";
	/** A Flame Avatar's moves and an Emberborn's Cinderfall, as {@code client.ReadyMove#SLOTS} names them. */
	public static final List<String> AVATAR = List.of("avatar_beam", "avatar_surge", "avatar_dragon");
	public static final String CINDERFALL = "cinderfall";
	/** The other keys each power has, by the power's name: each its key mapping's name after {@code key.jaymospowers.}. */
	public static final Map<String, List<String>> EXTRA = Map.of(
		"web", List.of("web_grind", "web_tempest", "web_arm", "web_arm_use", "web_mantle", "web_goo_puddle", "web_goo_spit", "web_goo_wall",
			"web_clap", "web_rubble", "web_pound", "web_rampage", "web_crack", "web_nova", "web_upheave"),
		"chrono", List.of("speed_slow", "speed_mark", "speed_skip", "speed_catch"),
		"wind", List.of("wind_storm_draw", "wind_storm_hurl", "wind_storm_recall", "wind_storm_twin", "wind_storm_landing", "wind_storm_road"),
		"arsenal", List.of("arsenal_stance_close", "arsenal_stance_far", "arsenal_stance_footwork", "arsenal_stance_guard"),
		"zfighter", List.of("ki_sense", "scouter_scan"));
	/** The ] wheel's slots each power has, by the power's name. */
	public static final Map<String, List<String>> WHEELS = Map.of(
		"arsenal", List.of("arsenal_places", "arsenal_mark", "arsenal_surface", "arsenal_travel", "arsenal_wing", "arsenal_stances"),
		"darktide", List.of("tide_forms", "soul_menu"),
		"gravity", List.of("gravity_rocks"),
		"web", List.of("web_moves", "symbiote"),
		"zfighter", List.of("zfighter_forms", "zfighter_techniques", "scouter"));
	public static final List<String> RIG = List.of("rig", "rig_piece_helm", "rig_piece_core", "rig_piece_arms", "rig_piece_thrusters");
	public static final List<String> NANITES = List.of("scan", "suit", "suit_helmet", "suit_chest", "suit_legs", "suit_boots", "suit_gloves",
		"suit_flight", "decoy", "size", "copy", "rise", "swarm", "thrust", "glide", "blast", "bridge", "legs", "wall", "back_legs");

	/** How long (ticks) a player's list is kept before it is worked out again: the bar asks every tick, on both sides. */
	static final int KEPT = 20;

	private record Kept(long at, List<String> keys) {
	}

	/** The lists last worked out, each side's own (a single-player world runs both at once). */
	private static final Map<Player, Kept> SERVER = new WeakHashMap<>(), CLIENT = new WeakHashMap<>();

	private BarKeys() {
	}

	/** The keys {@code player} could have on the bar just now (the client leaves out the ones not unlocked yet). */
	public static List<String> keys(Player player) {
		Map<Player, Kept> kept = player.level().isClientSide() ? CLIENT : SERVER;
		long now = player.level().getGameTime();
		Kept last = kept.get(player);
		if (last == null || now - last.at >= KEPT || now < last.at) {
			last = new Kept(now, List.copyOf(look(player)));
			kept.put(player, last);
		}
		return last.keys;
	}

	private static List<String> look(Player player) {
		List<String> out = new ArrayList<>();
		Power power = Powers.of(player);
		boolean rig = Rig.wearsAny(player) || RigCall.parked(player);
		if (power != null) {
			for (String letter : LETTERS) {
				out.add(POWER + letter);
			}
			String name = power.id().getPath();
			out.addAll(EXTRA.getOrDefault(name, List.of()));
			WHEELS.getOrDefault(name, List.of()).forEach(slot -> out.add(WHEEL + slot));
		} else if (rig) {
			for (String letter : List.of("r", "g", "v", "b", "c")) {
				out.add(RIG_MOVE + letter);
			}
		}
		if (FlameAvatar.is(player)) {
			out.addAll(AVATAR);
		}
		if (Cinderfall.known(player)) {
			out.add(CINDERFALL);
		}
		if (rig) {
			out.addAll(RIG);
			out.add(WHEEL + "rig_menu");
		}
		if (NanoAttachments.get(player).absorbed()) {
			NANITES.forEach(key -> out.add(NANITE + key));
			out.add(WHEEL + "nanites");
		}
		if (WorldPower.has(player)) {
			out.add(WHEEL + "world_break");
			out.add(WHEEL + "world_make");
		}
		if (StrangerGift.has(player)) {
			out.add(WHEEL + "stranger_gift");
		}
		// (what has to be learned: without Kingdoms' tree there is no bar to put it on either)
		if (TreeLocks.has(player, TreeLocks.MEDITATE)) {
			out.add(WHEEL + "meditate");
		}
		for (Boxing.Style style : Boxing.Style.values()) {
			if (Boxing.known(player, style)) {
				out.add(WHEEL + "boxing_style");
				break;
			}
		}
		return out;
	}

	/** Every key there could be, whoever's (each has a spell, an icon and a name in Kingdoms). */
	public static List<String> all() {
		List<String> out = new ArrayList<>();
		for (String letter : LETTERS) {
			out.add(POWER + letter);
		}
		for (String letter : List.of("r", "g", "v", "b", "c")) {
			out.add(RIG_MOVE + letter);
		}
		EXTRA.values().forEach(out::addAll);
		out.addAll(AVATAR);
		out.add(CINDERFALL);
		out.addAll(RIG);
		NANITES.forEach(key -> out.add(NANITE + key));
		WHEELS.values().forEach(slots -> slots.forEach(slot -> out.add(WHEEL + slot)));
		for (String slot : List.of("rig_menu", "nanites", "world_break", "world_make", "stranger_gift", "meditate", "boxing_style", "darkvision")) {
			out.add(WHEEL + slot);
		}
		return out;
	}
}
