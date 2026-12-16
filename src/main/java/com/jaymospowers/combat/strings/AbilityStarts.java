package com.jaymospowers.combat.strings;

import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.combat.moves.MoveData;
import com.jaymospowers.compat.ClashMoveSet;
import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.zfighter.ZFighterTraining;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * How each ability Andy set a place for on the Within move page (2026-12-14: {@code within_moves/ab_*.json}, "landed",
 * "slot" or "none") is thrown, for abilities worked into strings (his picks, 2026-12-16). The game had no such list: an
 * ability starts from its power's own keys, held or tapped, sneaking or sprinting, in a mode or out of it, or from inputs
 * of its own (the Rig's actives, the suit's, a blood's moves). Each entry here says which:
 * <ul>
 * <li>its <b>press</b>: a power key (R G V B) with what's held with it (Sneak, Sprint, Back) and how long it's held, or the
 * Power Mode key; a string's place that throws it makes that press for you ({@link #start}), as if from the keyboard,
 * and it's met at a link as the key's press is ({@link #never}: the "none" ones wait);</li>
 * <li>or a <b>direct start</b> where the ability goes from something else (a takedown, a dash's lunge, the palm's heat);</li>
 * <li>or a <b>whole string's move set</b> (Webbed Fists, the Z Fighter's bare string, Sword Technique, Overclock's flurry,
 * the Rig's powered punches, a blood's move), thrown for that one place ({@link AbilityPlaces});</li>
 * <li>and <b>when</b> it's thrown that way just now (locked on, overclocked, as the alien it belongs to), whose it is
 * ({@link Entry#has}) and whether it's still locked, with how to open it ({@link #lock}).</li>
 * </ul>
 * An ability placed in a string that its press wouldn't throw just now (on its cooldown, short of its cost, out of its
 * mode) throws the weapon's own blow there instead (s2, {@link AbilityPlaces}).
 */
public final class AbilityStarts {
	/** How an ability's input comes. */
	public enum Channel {
		/** A power key, R G V B. */
		KEY,
		/** The Power Mode key, Z. */
		MODE,
		/** Something of its own: thrown by {@link Entry#direct}, never by a key made for it. */
		DIRECT,
		/** A whole string's move set, for one place ({@link Entry#set}). */
		SET,
		/** An input of its own a string can't make (C, X, the Rig's and suit's actives, a blood's hold, an attack, a reaction). */
		OWN
	}

	/** Why an ability can't be put in a string yet. */
	public enum Lock {
		/** Its key isn't open yet: it opens as the power is mastered. */
		KEY,
		/** A Z Fighter's technique not learnt in training. */
		TECHNIQUE,
		/** A combat art's perk not taken. */
		PERK
	}

	/** One ability's way of being thrown. */
	public static final class Entry {
		/** Its group as the move data names it ({@code web}, {@code xenoform:asterion}, {@code ember}...) and its id there. */
		public final String group, id;
		final Channel channel;
		final @Nullable PowerKey key;
		final boolean sneak, sprint, back;
		/** How long its key is held (ticks; 1 is a tap). */
		final int hold;
		Predicate<ServerPlayer> when = p -> true;
		Predicate<Player> has;
		@Nullable Predicate<ServerPlayer> direct;
		@Nullable Supplier<ClashMoveSet> set;
		/** A Z Fighter's technique put on its key for the press (-1: none). */
		int technique = -1;
		/** A combat art: sneaking it is the War Cry. */
		boolean art;

		Entry(String group, String id, Channel channel, @Nullable PowerKey key, boolean sneak, boolean sprint, boolean back, int hold) {
			this.group = group;
			this.id = id;
			this.channel = channel;
			this.key = key;
			this.sneak = sneak;
			this.sprint = sprint;
			this.back = back;
			this.hold = hold;
			this.has = p -> false;
		}

		Entry when(Predicate<ServerPlayer> when) {
			this.when = when;
			return this;
		}

		Entry direct(Predicate<ServerPlayer> direct) {
			this.direct = direct;
			return this;
		}

		Entry set(Supplier<ClashMoveSet> set) {
			this.set = set;
			return this;
		}

		Entry technique(int technique) {
			this.technique = technique;
			return this;
		}

		/** Its move as the move data has it (its name, speed, place), or null if the data doesn't know it. */
		public MoveData.@Nullable Move move() {
			return MoveData.ability(this.group, this.id);
		}

		/** Andy's place for it: "landed" and "slot" go in strings, "none" never links. */
		public String place() {
			MoveData.Move move = move();
			return move == null ? "" : move.place();
		}

		/** Whether it may go in a string's place: "landed" or "slot", and a way to throw it from there. */
		public boolean placeable() {
			String place = place();
			return ("landed".equals(place) || "slot".equals(place)) && this.channel != Channel.OWN;
		}

		/** How specific its press is: the more held with the key, and a state it needs, the better a match. */
		int specific() {
			return (this.sneak ? 1 : 0) + (this.sprint ? 1 : 0) + (this.back ? 1 : 0) + (this.when != ALWAYS ? 1 : 0);
		}
	}

	private static final Predicate<ServerPlayer> ALWAYS = p -> true;
	/** Every entry, by group, in the move data's order where it was written so. */
	private static final Map<String, List<Entry>> BY_GROUP = new LinkedHashMap<>();
	/** Every entry by its pick in a string ({@link AbilityPlaces#pick}). */
	private static final Map<Integer, Entry> BY_PICK = new HashMap<>();

	/** A key let go later, for a press held a while: whose, which, when, and the technique to put back after. */
	private record Release(UUID player, @Nullable PowerKey key, boolean mode, long at, ZFighterTraining.@Nullable Data giveBack) {
	}

	private static final List<Release> RELEASES = new ArrayList<>();

	private AbilityStarts() {
	}

	public static void init() {
		table();
		ServerTickEvents.END_SERVER_TICK.register(AbilityStarts::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> RELEASES.removeIf(r -> r.player().equals(handler.player.getUUID())));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> RELEASES.clear());
	}

	// ---- lookups ----------------------------------------------------------------------------------------------------

	/** The entry a string's pick is, or null. */
	public static @Nullable Entry ofPick(int pick) {
		return BY_PICK.get(pick);
	}

	/** Every entry, by group. */
	public static Map<String, List<Entry>> all() {
		return BY_GROUP;
	}

	/** The groups {@code player} has abilities in just now (their power, the alien they've unlocked, their blood, their gear). */
	public static List<Entry> owned(Player player) {
		List<Entry> out = new ArrayList<>();
		for (List<Entry> group : BY_GROUP.values()) {
			for (Entry entry : group) {
				if (entry.has.test(player)) {
					out.add(entry);
				}
			}
		}
		return out;
	}

	/** Why {@code entry} can't go in {@code player}'s strings yet, or null if it can. */
	public static @Nullable Lock lock(ServerPlayer player, Entry entry) {
		if (entry.technique >= 0) {
			return ZFighterTraining.of(player).knows(entry.technique) || player.isCreative() ? null : Lock.TECHNIQUE;
		}
		if (entry.art) {
			Object knows = com.jaymospowers.compat.KingdomsCompat.call("CombatArts", "knows", new Class<?>[] {ServerPlayer.class, boolean.class}, false,
				player, "war_cry".equals(entry.id));
			return Boolean.TRUE.equals(knows) ? null : Lock.PERK;
		}
		if ((entry.channel == Channel.KEY) && entry.key != null && Powers.of(player) != null && !Mastery.isUsable(player, entry.key)) {
			return Lock.KEY;
		}
		return null;
	}

	/**
	 * Whether {@code player}'s press of {@code key} just now is one of the abilities that never link (r1, Andy's "none"):
	 * of their power's (or alien's) abilities on that key, the one whose press matches best, by what's held with the key
	 * and the state it needs.
	 */
	static boolean never(ServerPlayer player, PowerKey key) {
		Entry best = null;
		for (String group : groupsNow(player)) {
			for (Entry entry : BY_GROUP.getOrDefault(group, List.of())) {
				if (entry.channel != Channel.KEY || entry.key != key || entry.sneak != player.isShiftKeyDown()
					|| entry.sprint && !player.isSprinting() || entry.back && !player.getLastClientInput().backward() || !entry.when.test(player)) {
					continue;
				}
				if (best == null || entry.specific() > best.specific()) {
					best = entry;
				}
			}
		}
		return best != null && "none".equals(best.place());
	}

	/** The groups {@code player}'s power keys answer to just now: their power's, or the alien they are. */
	private static List<String> groupsNow(ServerPlayer player) {
		Power power = Powers.of(player);
		if (power == null) {
			return List.of();
		}
		String id = power.id().getPath();
		if (id.equals("xenoform")) {
			String form = com.jaymospowers.power.xenoform.XenoformPower.formId(player);
			return form == null ? List.of() : List.of("xenoform:" + form);
		}
		return List.of(id);
	}

	// ---- throwing one -----------------------------------------------------------------------------------------------

	/**
	 * Throws {@code entry} for {@code player} from a string's place: its press made for them (or its own start), its costs
	 * as they are. Returns how long it keeps them busy (ticks: its key's hold), or -1 if it didn't go (not now: its
	 * cooldown, its cost, its state), so the place throws the weapon's blow instead. A whole string's move isn't thrown
	 * here ({@link AbilityPlaces}).
	 */
	static int start(ServerPlayer player, Entry entry) {
		if (!entry.when.test(player) || !entry.has.test(player) || lock(player, entry) != null) {
			return -1;
		}
		boolean was = starting;
		starting = true;
		try {
			return go(player, entry);
		} finally {
			starting = was;
		}
	}

	/**
	 * Whether a string's place is starting an ability just now: the string isn't cut short by it ({@code Fighting#giveWay}),
	 * since the ability is the place's blow.
	 */
	public static boolean starting() {
		return starting;
	}

	private static boolean starting;

	private static int go(ServerPlayer player, Entry entry) {
		switch (entry.channel) {
			case DIRECT -> {
				Predicate<ServerPlayer> direct = entry.direct;
				boolean[] started = new boolean[1];
				boolean paid = direct != null && AbilityLinks.inScope(player, 1.0F, () -> started[0] = direct.test(player));
				return started[0] || paid ? 1 : -1;
			}
			case KEY, MODE -> {
				return press(player, entry);
			}
			default -> {
				return -1;
			}
		}
	}

	/** {@code entry}'s key made for {@code player}, with what's held with it; let go after its hold. */
	private static int press(ServerPlayer player, Entry entry) {
		ZFighterTraining.Data lent = null;
		if (entry.technique >= 0) {
			lent = ZFighterTraining.lend(player, entry.technique);
			if (lent == null) {
				return -1;
			}
		}
		boolean wasSneak = player.isShiftKeyDown(), wasSprint = player.isSprinting();
		Input wasInput = player.getLastClientInput();
		player.setShiftKeyDown(entry.sneak);
		if (entry.sprint) {
			player.setSprinting(true);
		}
		if (entry.back != wasInput.backward()) {
			player.setLastClientInput(new Input(entry.back ? false : wasInput.forward(), entry.back, wasInput.left(), wasInput.right(), wasInput.jump(),
				entry.sneak, wasInput.sprint()));
		}
		boolean went;
		try {
			went = AbilityLinks.inScope(player, 1.0F, () -> {
				if (entry.channel == Channel.MODE) {
					Powers.pressMode(player, true);
				} else if (entry.key != null) {
					Powers.press(player, entry.key, true);
				}
			});
		} finally {
			player.setShiftKeyDown(wasSneak);
			player.setSprinting(wasSprint);
			player.setLastClientInput(wasInput);
		}
		RELEASES.add(new Release(player.getUUID(), entry.key, entry.channel == Channel.MODE, player.level().getGameTime() + Math.max(1, entry.hold), lent));
		// (a held press may pay only as it's let go: its place waits for the let-go and it's taken as gone)
		return went || entry.hold > 1 ? Math.max(1, entry.hold) : -1;
	}

	private static void tick(MinecraftServer server) {
		if (RELEASES.isEmpty()) {
			return;
		}
		List<Release> due = new ArrayList<>();
		for (Iterator<Release> it = RELEASES.iterator(); it.hasNext();) {
			Release release = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(release.player());
			if (player == null) {
				it.remove();
			} else if (player.level().getGameTime() >= release.at()) {
				it.remove();
				due.add(release);
			}
		}
		for (Release release : due) {
			ServerPlayer player = server.getPlayerList().getPlayer(release.player());
			if (player == null) {
				continue;
			}
			if (release.mode()) {
				Powers.pressMode(player, false);
			} else if (release.key() != null) {
				Powers.press(player, release.key(), false);
			}
			if (release.giveBack() != null) {
				ZFighterTraining.giveBack(player, release.giveBack());
			}
		}
	}

	// ---- the table --------------------------------------------------------------------------------------------------

	/** A key's press: {@code spec} its key letter (R G V B, Z for Power Mode) and what's held with it: sneak, sprint, back, holdN. */
	private static Entry e(String group, String id, String spec) {
		String[] words = spec.trim().split("\\s+");
		PowerKey key = null;
		Channel channel = Channel.OWN;
		boolean sneak = false, sprint = false, back = false;
		int hold = 1;
		for (String word : words) {
			switch (word) {
				case "R" -> {
					key = PowerKey.ABILITY_1;
					channel = Channel.KEY;
				}
				case "G" -> {
					key = PowerKey.ABILITY_2;
					channel = Channel.KEY;
				}
				case "V" -> {
					key = PowerKey.ABILITY_3;
					channel = Channel.KEY;
				}
				case "B" -> {
					key = PowerKey.ABILITY_4;
					channel = Channel.KEY;
				}
				case "Z" -> channel = Channel.MODE;
				case "sneak" -> sneak = true;
				case "sprint" -> sprint = true;
				case "back" -> back = true;
				case "direct" -> channel = Channel.DIRECT;
				case "set" -> channel = Channel.SET;
				case "own" -> channel = Channel.OWN;
				default -> {
					if (word.startsWith("hold")) {
						hold = Integer.parseInt(word.substring(4));
					} else {
						throw new IllegalArgumentException("Unknown word in an ability's press: " + word);
					}
				}
			}
		}
		Entry entry = new Entry(group, id, channel, key, sneak, sprint, back, hold);
		BY_GROUP.computeIfAbsent(group, g -> new ArrayList<>()).add(entry);
		BY_PICK.put(AbilityPlaces.pick(group, id), entry);
		return entry;
	}

	private static Predicate<Player> power(Power power) {
		return p -> Powers.has(p, power);
	}

	private static boolean locked(ServerPlayer player) {
		return LockOn.target(player) != null;
	}

	private static boolean onGround(ServerPlayer player) {
		return player.onGround();
	}

	/** The palm's or a creature's in sight: the one locked onto, else the one aimed at. */
	private static net.minecraft.world.entity.@Nullable LivingEntity foe(ServerPlayer player) {
		net.minecraft.world.entity.LivingEntity locked = LockOn.target(player);
		return locked != null ? locked : com.jaymospowers.core.PickKit.aimed(player, 6.0);
	}

	private static boolean takedown(ServerPlayer player, String move) {
		return com.jaymospowers.combat.Takedowns.cast(player, move);
	}

	/** Each ability's entry (read from each power's keys; the move data's ids). */
	private static void table() {
		BY_GROUP.clear();
		BY_PICK.clear();
		var arsenal = com.jaymospowers.power.arsenal.ArsenalPower.INSTANCE;
		var chrono = com.jaymospowers.power.chrono.ChronoPower.INSTANCE;
		var cryo = com.jaymospowers.power.cryo.CryoPower.INSTANCE;
		var darktide = com.jaymospowers.power.darktide.DarktidePower.INSTANCE;
		var gravity = com.jaymospowers.power.gravity.GravityPower.INSTANCE;
		var resonance = com.jaymospowers.power.resonance.ResonancePower.INSTANCE;
		var smoke = com.jaymospowers.power.smoke.SmokePower.INSTANCE;
		var web = com.jaymospowers.power.web.WebPower.INSTANCE;
		var wind = com.jaymospowers.power.wind.WindPower.INSTANCE;
		var zfighter = com.jaymospowers.power.zfighter.ZFighterPower.INSTANCE;
		Predicate<ServerPlayer> voided = p -> com.jaymospowers.core.Fate.isCorrupted(p) && !Mastery.starterOnly(p);

		// Arsenal: R Reach (a weapon in hand goes to the rack as the reached one comes), V tap Barrage, B Rift Chains;
		// the Void Arsenal's B is Damocles (held to aim), its blinks the Footwork stance's
		for (Entry x : List.of(
			e("arsenal", "reach_through", "R").when(voided.negate()),
			e("arsenal", "barrage", "V hold2").when(voided.negate()),
			e("arsenal", "rift_chains", "B hold2").when(voided.negate()),
			e("arsenal", "damocles", "B hold30").when(voided),
			e("arsenal", "stances", "R").when(voided),
			e("arsenal", "rack_swap", "R").when(p -> !voided.test(p) && !p.getMainHandItem().isEmpty()),
			e("arsenal", "cannon_battery", "own"),
			e("arsenal", "hundred_blades", "own"))) {
			x.has = power(arsenal);
		}

		// Chrono: G Stasis, sneak+V the decoys while overclocked, Back+V locked on the skipped second; the dash flurry from a
		// dash's lunge, the frozen-time beatdown from the takedown; C its punch and Time Stop
		for (Entry x : List.of(
			e("chrono", "stasis_field", "G"),
			e("chrono", "decoys", "sneak V").when(com.jaymospowers.power.chrono.ChronoPower::overclocked),
			e("chrono", "dash_flurry", "direct").direct(p -> {
				net.minecraft.world.entity.LivingEntity foe = foe(p);
				return foe != null && com.jaymospowers.power.chrono.ChronoDashFlurry.start(p, foe);
			}),
			e("chrono", "chrono_takedown", "direct").direct(p -> takedown(p, com.jaymospowers.combat.Takedowns.TAKEDOWN)
				|| takedown(p, com.jaymospowers.combat.Takedowns.BLINK)),
			e("chrono", "overclock_flurry", "set").set(() -> com.jaymospowers.power.chrono.ChronoClash.SET),
			e("chrono", "skip_behind", "back V").when(AbilityStarts::locked),
			e("chrono", "chrono_bolt", "own"),
			e("chrono", "chrono_punch", "own"),
			e("chrono", "time_stop", "own"))) {
			x.has = power(chrono);
		}

		// Cryo: G Frost Breath (held), sprint+G Ice Throw, sneak+G the cold gaze (held); V the shards (locked on: the slide
		// kick), sneak+V the icicle volley, sprint+V the javelin; B Flash Freeze, sneak+B the ice ball, sprint+B the spike
		for (Entry x : List.of(
			e("cryo", "frost_breath", "G hold30"),
			e("cryo", "ice_throw", "sprint G"),
			e("cryo", "ice_shards", "V").when(p -> !locked(p)),
			e("cryo", "icicle_volley", "sneak V"),
			e("cryo", "ice_javelin", "sprint V"),
			e("cryo", "flash_freeze", "B"),
			e("cryo", "ice_ball", "sneak B"),
			e("cryo", "big_spike", "sprint B"),
			e("cryo", "cold_gaze", "sneak G hold40"),
			e("cryo", "slide_kick", "V").when(AbilityStarts::locked),
			e("cryo", "blizzard", "own"))) {
			x.has = power(cryo);
		}

		// Darktide: R Undertow, sneak+R Geyser; G the blade's cut (Crescent, Ink Cross, the fang barrage); V Black Tide,
		// sneak+V the strangling lift; B Stillwater or the riptide dash, sneak+B the pit. Dark Strike is the held attack,
		// the needles X, the Maelstrom C
		for (Entry x : List.of(
			e("darktide", "undertow", "R"),
			e("darktide", "geyser", "sneak R"),
			e("darktide", "crescent", "G"),
			e("darktide", "black_tide", "V"),
			e("darktide", "strangling_lift", "sneak V"),
			e("darktide", "devouring_pit", "sneak B"),
			e("darktide", "stillwater_riptide", "B hold2"),
			e("darktide", "dark_strike", "own"),
			e("darktide", "water_needles", "own"),
			e("darktide", "maelstrom", "own"))) {
			x.has = power(darktide);
		}

		// Ember (the Emberborn's blood): the palm's flame is a blow of the string; its gathered heat loosed as a fireball, or
		// sneaking as shells; the rest (Backdraft, the crash, the flame avatar's moves) have keys of their own
		Predicate<Player> ember = com.jaymospowers.power.ember.EmberKindle::ember;
		for (Entry x : List.of(
			e("ember", "kindle", "set").set(() -> com.jaymospowers.compat.BloodClash.SET),
			e("ember", "fireball", "direct").direct(p -> com.jaymospowers.power.ember.EmberKindle.loose(p, false)),
			e("ember", "cluster_shells", "direct").direct(p -> com.jaymospowers.power.ember.EmberKindle.loose(p, true)),
			e("ember", "backdraft", "own"),
			e("ember", "ember_crash", "own"),
			e("ember", "fire_fist", "own"),
			e("ember", "flaming_pillar", "own"),
			e("ember", "ignition", "own"))) {
			x.has = ember;
		}

		// Gravity: R Lift; with a creature held B yanks it into the gut punch (or, struck already, the juggle's slam); G the
		// Well; B Crush (held), sprint+B the Comet Ram; V tapped locked on the fall kick; the shoulder out of a dash's lunge
		Predicate<ServerPlayer> lifting = com.jaymospowers.power.gravity.GravityPower::lifting;
		for (Entry x : List.of(
			e("gravity", "lift", "R").when(lifting.negate()),
			e("gravity", "juggle_slam", "B").when(lifting),
			e("gravity", "inversion", "B").when(lifting),
			e("gravity", "gravity_well", "G"),
			e("gravity", "crush", "B hold20").when(lifting.negate()),
			e("gravity", "comet_ram", "sprint B").when(lifting.negate()),
			e("gravity", "shoulder", "direct").direct(AbilityStarts::lunge),
			e("gravity", "fall_kick", "V hold2").when(AbilityStarts::locked),
			e("gravity", "meteor", "own"))) {
			x.has = power(gravity);
		}

		// Heritage (a blood's moves): the Frostborn's beam is a blow of the string; the rest are held keys of their own
		for (Entry x : List.of(
			e("heritage", "frost_beam", "set").set(() -> com.jaymospowers.compat.BloodClash.SET),
			e("heritage", "thunderclap", "own"),
			e("heritage", "sunflare", "own"),
			e("heritage", "stretch_punch", "own"))) {
			x.has = p -> "frost_beam".equals(x.id) && p instanceof ServerPlayer sp && com.jaymospowers.power.zfighter.FrostBeam.canBite(sp);
		}

		// Kingdoms' combat arts: Charge, and sneaking War Cry (its skill tree's perks)
		for (Entry x : List.of(e("kingdoms_combat_arts", "charge", "direct"), e("kingdoms_combat_arts", "war_cry", "direct"))) {
			boolean cry = "war_cry".equals(x.id);
			x.art = true;
			x.has = p -> com.jaymospowers.compat.KingdomsCompat.loaded();
			x.direct = p -> Boolean.TRUE.equals(com.jaymospowers.compat.KingdomsCompat.call("CombatArts", "art",
				new Class<?>[] {ServerPlayer.class, boolean.class}, false, p, cry));
		}

		// the Nanite suit's moves and the Rig's actives are their own keys (Andy's "none" each)
		for (String id : List.of("long_punch", "nano_barrage", "kinetic_blast", "hero_landing")) {
			e("nanite", id, "own");
		}
		for (String id : List.of("palm_blast", "launcher", "unibeam", "palm_charge", "gatling", "railgun", "sonic", "twin", "thruster_dash",
			"artillery", "meteor_dive", "nova", "arm_forms", "cloak_ambush")) {
			e("rig", id, "own");
		}
		// the Rig's powered punches: a bare blow with the Arms on, for one place
		e("rig", "powered_punch", "set").set(() -> AbilityPlaces.POWERED_PUNCH).has = com.jaymospowers.rig.Rig::wearsAny;

		// Resonance: R Pulse, sneak+R the Shriek's gauge (held), G Shatter (held), sneak+G the barrier punch; C Sonic Boom
		for (Entry x : List.of(
			e("resonance", "pulse", "R"),
			e("resonance", "gauge_shriek", "sneak R hold20"),
			e("resonance", "shatter", "G hold20"),
			e("resonance", "barrier_punch", "sneak G"),
			e("resonance", "sonic_boom", "own"))) {
			x.has = power(resonance);
		}

		// Smoke: V the bomb, B Smother (held), sneak+B Banish, sneak+G the double; sneak+X locked on re-forms behind the foe;
		// the vapour lunge out of a dash's lunge; X the jet, C Pyroclasm or the Ash Storm
		for (Entry x : List.of(
			e("smoke", "smoke_bomb", "V hold2"),
			e("smoke", "smother", "B hold30"),
			e("smoke", "banish", "sneak B"),
			e("smoke", "smoke_double", "sneak G"),
			e("smoke", "smoke_step_lockon", "direct").when(AbilityStarts::locked).direct(p -> {
				boolean was = p.isShiftKeyDown();
				p.setShiftKeyDown(true);
				try {
					com.jaymospowers.power.smoke.SmokeStep.step(p);
				} finally {
					p.setShiftKeyDown(was);
				}
				return false;
			}),
			e("smoke", "smoke_lunge", "direct").direct(AbilityStarts::lunge),
			e("smoke", "smoke_jet", "own"),
			e("smoke", "pyroclasm", "own"),
			e("smoke", "ash_storm", "own"))) {
			x.has = power(smoke);
		}

		// Web: V the wheel's loaded shot (charged on the way down, fired on the way up); B Yank (a tap on a webbed foe: the
		// rising drop kick); the takedown, the weapon arm and the lash as the skill bar casts them; Z Zip (locked on: the zip
		// strike); Webbed Fists as a whole string
		for (Entry x : List.of(
			e("web", "v_wheel_moves", "V hold8"),
			e("web", "yank", "B hold2"),
			e("web", "rising_drop_kick", "B hold2").when(AbilityStarts::locked),
			e("web", "takedown", "direct").direct(p -> takedown(p, com.jaymospowers.power.web.WebBarMoves.TAKEDOWN)),
			e("web", "web_lash", "direct").direct(p -> takedown(p, com.jaymospowers.power.web.WebBarMoves.LASH)),
			e("web", "webbed_fists", "set").set(() -> com.jaymospowers.power.web.WebClash.SET),
			e("web", "zip_strike", "Z hold2").when(AbilityStarts::locked),
			e("web", "weapon_arm_swap", "direct").direct(p -> takedown(p, com.jaymospowers.power.web.WebBarMoves.ARM)),
			e("web", "air_strikes", "own"),
			e("web", "counter", "own"),
			e("web", "tendril_combos", "own"),
			e("web", "web_strike", "own"),
			e("web", "big_slam", "own"))) {
			x.has = power(web);
		}

		// Wind: G Tailwind on the ground is the gust blast (held); in the storm modes sneak+G/V/B the bolt rush, clap and
		// slam, B Call Lightning (held); outside them sneak+G Air Artillery; Back+V the gust step; the rest own keys or C
		Predicate<ServerPlayer> storm = com.jaymospowers.power.wind.WindModes::storm;
		for (Entry x : List.of(
			e("wind", "gust_blast", "G hold20").when(AbilityStarts::onGround),
			e("wind", "bolt_rush", "sneak G").when(storm),
			e("wind", "bolt_clap", "sneak V").when(storm),
			e("wind", "bolt_slam", "sneak B").when(storm),
			e("wind", "air_artillery", "sneak G hold2").when(storm.negate()),
			e("wind", "call_lightning", "B hold20").when(storm),
			e("wind", "gust_step", "back V"),
			e("wind", "tempest_kick", "own"),
			e("wind", "spiral_dive", "own"),
			e("wind", "cyclone", "own"),
			e("wind", "wind_whistle", "own"),
			e("wind", "cyclone_lance", "own"),
			e("wind", "thunder_dive", "own"))) {
			x.has = power(wind);
		}

		// Z Fighter: G throws whichever quick technique is on it, sneak+V (held) the charged one: a string's place puts the
		// technique it throws on its key for the press (learnt ones only); V held the barrage; B the flash step; sprint+R a
		// stretchy one's grab; his bare string and Sword Technique as whole strings; the Great Ape's G stomp
		Predicate<ServerPlayer> ape = com.jaymospowers.power.zfighter.ZFighterLineage::ape;
		int[][] quick = {
			{ZFighterTraining.KI_BLAST}, {ZFighterTraining.KI_DISC}, {ZFighterTraining.HOMING_VOLLEY}, {ZFighterTraining.SOLAR_FLASH},
			{ZFighterTraining.RING_OF_ORBS}, {ZFighterTraining.RISING_DOME}, {ZFighterTraining.KI_RAIN}, {ZFighterTraining.RAGE_SCREAM},
			{ZFighterTraining.THUNDERCLAP}, {ZFighterTraining.AERIAL_CHARGE}, {ZFighterTraining.DRAGON_RUSH}, {ZFighterTraining.PACK_FANG},
			{ZFighterTraining.HAMMERLOCK}, {ZFighterTraining.SKYWARD_CHASE}, {ZFighterTraining.RIFT_FIST}, {ZFighterTraining.STICKY_BIND},
			{ZFighterTraining.KI_WEAPON}, {ZFighterTraining.KI_WAVE}, {ZFighterTraining.KI_BOMB}, {ZFighterTraining.DRILL_BEAM},
			{ZFighterTraining.TRIANGLE_CANNON}, {ZFighterTraining.NOVA_SPHERE}, {ZFighterTraining.EYE_BEAMS}, {ZFighterTraining.GREAT_BREATH},
			{ZFighterTraining.TWIN_DISCS}, {ZFighterTraining.RING_BEAM}, {ZFighterTraining.PURGING_BEAM}, {ZFighterTraining.SELF_DESTRUCT}};
		String[] quickIds = {"ki_blast", "ki_disc", "homing_volley", "solar_flash", "ring_of_orbs", "rising_dome", "ki_rain", "rage_scream",
			"thunderclap_ki", "aerial_charge", "dragon_rush", "pack_fang", "hammerlock", "skyward_chase", "rift_fist", "sticky_bind", "ki_weapon",
			"ki_wave", "ki_bomb", "drill_beam", "triangle_cannon", "nova_sphere", "eye_beams", "great_breath", "twin_discs", "ring_beam",
			"purging_beam", "self_destruct"};
		List<Entry> z = new ArrayList<>();
		for (int i = 0; i < quickIds.length; i++) {
			int technique = quick[i][0];
			boolean charged = ZFighterTraining.charged(technique);
			z.add(e("zfighter", quickIds[i], charged ? "sneak V hold30" : "G").technique(technique).when(ape.negate()));
		}
		z.add(e("zfighter", "ki_barrage", "V hold20").when(ape.negate()));
		z.add(e("zfighter", "flash_step", "B").when(ape.negate()));
		z.add(e("zfighter", "stretch_grab", "sprint R").when(ape.negate()));
		z.add(e("zfighter", "legend_moves", "sprint G").when(com.jaymospowers.power.zfighter.ZFighterPower::legendHeart));
		z.add(e("zfighter", "great_ape_moves", "G").when(ape));
		z.add(e("zfighter", "clash_set_moves", "set").set(() -> com.jaymospowers.power.zfighter.ZFighterCombo.CLASH_SET));
		z.add(e("zfighter", "flying_double_kick_dash", "direct").direct(AbilityStarts::lunge));
		z.add(e("zfighter", "sword_technique", "set").set(() -> com.jaymospowers.power.zfighter.ZFighterSwordTechnique.CLASH_SET));
		z.add(e("zfighter", "spirit_bomb", "own"));
		for (Entry x : z) {
			x.has = power(zfighter);
		}

		// the aliens: each one's R G V B are its ability_1 to ability_4, while you're that alien; its Ultimate is C
		for (String name : XENO_FORMS) {
			String group = "xenoform:" + name;
			for (int key = 0; key < 4; key++) {
				Entry x = e(group, "ability_" + (key + 1), "RGVB".substring(key, key + 1))
					.when(p -> name.equals(com.jaymospowers.power.xenoform.XenoformPower.formId(p)));
				x.has = p -> Powers.has(p, com.jaymospowers.power.xenoform.XenoformPower.INSTANCE)
					&& com.jaymospowers.power.xenoform.XenoformState.band(p).has(name) && x.move() != null;
			}
			e(group, "ultimate", "own").has = p -> false;
		}
	}

	/** The aliens the move data has ability groups for ({@code ab_xenoform_<name>.json}). */
	private static final List<String> XENO_FORMS = List.of("asterion", "billow", "blight", "blur", "bulwark", "cortex", "croaker", "duplex",
		"fuse", "gnasher", "gorger", "gremlin", "gyre", "hive", "howl", "keen", "knell", "locust", "lumen", "lurk", "marrow", "mirage", "murk",
		"nadir", "polestar", "prism", "prowl", "pyre", "rime", "rivet", "shade", "skitter", "slipfin", "swathe", "talon", "thornwild", "towerback",
		"tusk", "wisp", "wyrm");

	/** A dash's lunge started for {@code player} from a string's place (the shoulder, the vapour lunge, the dash flurry, the kick). */
	private static boolean lunge(ServerPlayer player) {
		com.jaymospowers.combat.DashAttack.lunge(player);
		return com.jaymospowers.combat.DashAttack.lunging(player);
	}
}
