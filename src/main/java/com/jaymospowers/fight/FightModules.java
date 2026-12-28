package com.jaymospowers.fight;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Each piece of the rebuilt fight has its own switch (Andy, 2026-12-25: "do every feature works standalone?"), all in
 * {@code config/jaymospowers/fight.properties}, read once at start. A module that's off does nothing at all and the game
 * plays as if it weren't there. A switch missing from the file is on, and is written in.
 */
public final class FightModules {
	private static final Logger LOG = LoggerFactory.getLogger("jaymospowers/fight");
	private static final Properties FILE = load();

	/** Combat mode: the switch that readies you to fight ({@link FightMode}). */
	public static final boolean COMBAT_MODE = on("combat_mode", "Combat mode: Tab, Caps Lock or a hit readies you to fight, Tab ends it");
	/** Swings on the new core, drawn with each weapon's clips ({@link Swing}). */
	public static final boolean SWINGS = on("swings", "Swings: weapons fight on the new core in combat mode, with their own body clips");
	/** The other weapons on the new core: swords, daggers, rapiers, axes, maces, hammers, staffs, spears, polearms ({@link Style}). */
	public static final boolean WEAPONS = on("weapons", "Weapons: every kind of weapon fights on the new core, not the greatsword alone (needs swings)");
	/** Bare hands and fist weapons on the new core ({@link Fists}). */
	public static final boolean FISTS = on("fists", "Fists: bare hands punch on the new core in combat mode, both hands taking turns, quicker with Finesse (needs swings)") && SWINGS;
	/** The boxing styles' own strings, evades and counters ({@link Evade}, {@link Counters}). */
	public static final boolean BOXING = on("boxing", "Boxing: a style learnt from a teacher gives your bare hands its own string, and the Dodge key its evades and the counters they open (needs fists and dodge)") && FISTS;
	/** The other grip, and a weapon in each hand ({@link Wield}). */
	public static final boolean GRIPS = on("grips", "Grips: switch a one-handed weapon to both hands or a great one to one hand, and fight with a weapon in each hand (needs weapons)") && SWINGS && WEAPONS;
	/** A katana's scabbard on the grip switch ({@link KatanaSheath}). */
	public static final boolean SHEATHE = on("sheathe", "Sheathe: the grip switch sends a katana home into its scabbard, and the first cut out of it is quicker and harder (needs grips)") && GRIPS;
	/** The bow's aimed stance on the grip switch ({@link BowStance}). */
	public static final boolean BOW_STANCE = on("bow_stance", "Bow stance: the grip switch raises a bow to aim, and the attack button then looses arrows (needs grips and Kingdoms)") && GRIPS;
	/** Real blade hits: the edge swept against each body's parts, walls glance it off ({@link BladeSweep}). */
	public static final boolean BLADE_HITS = on("blade_hits", "Blade hits: a stroke lands where its edge meets a body's head, torso, arms or legs, and glances off walls");
	/** Clashes: two live blades that meet, the stronger blow wins ({@link BladeSweep}). */
	public static final boolean CLASHES = on("clashes", "Clashes: blades that meet clash, the stronger blow wins and hits harder");

	public static final boolean HIT_FEEL = on("hit_feel", "Contact sparks, impact sounds, brief pose holds and camera kicks");
	public static final boolean STAGGER = on("stagger", "React to the part struck and the weight of the blow");
	public static final boolean POSTURE = on("posture", "Blocks and lost clashes wear down your stance and can break guard");
	public static final boolean GUARD_COST = on("guard_cost", "Spend feathers on blocks, never on parries");
	public static final boolean HEAVIES = on("heavies", "Heavy blows strain guards and require a precise parry");
	public static final boolean UNBLOCKABLE = on("unblockable", "Violet attacks must be parried or dodged");
	public static final boolean STRINGS = on("strings", "Four strokes with a fourth-place finisher");
	public static final boolean STEERING = on("steering", "Choose a stroke with the movement keys");
	public static final boolean SPRINT_ATTACKS = on("sprint_attacks", "Running openers carry through the first stroke");
	public static final boolean RIPOSTE_CHAINS = on("riposte_chains", "Parry an answering blow to continue the exchange");
	/** Trainers' lines and companions' shouts ({@link Coaching}). */
	public static final boolean COACHING = on("coaching", "Coaching: whoever trains you calls what you got wrong or right, and companions shout warnings in a real fight (needs swings and Kingdoms)") && SWINGS;
	/** The drill yard's lessons, step by step ({@link Drill}). */
	public static final boolean DRILL_LESSONS = on("drill_lessons", "Drill lessons: a veteran or a school master takes you through the fight step by step (needs swings, guard and Kingdoms)") && SWINGS;
	/** Even blades lock ({@link BladeBind}). */
	public static final boolean BLADE_BINDS = on("blade_binds", "Blade binds: blows that meet about evenly lock, and whoever pushes harder wins a free blow (needs clashes)") && SWINGS && CLASHES;
	public static final boolean ABILITY_LINKS = on("ability_links", "Trigger the power key linked to a stroke");
	public static final boolean WITHIN_EDITOR = on("within_editor", "Set weapon strings and spar at the Within rack");
	public static final boolean BUFFER = on("attack_buffer", "Keep a late attack press for the next stroke");
	/** Timed links: a click just as your blow lands starts the next stroke at once ({@link Swing}). */
	public static final boolean TIMED_LINKS = on("timed_links", "Timed links: click just as your blow lands and the next stroke of the string starts at once (needs strings)") && STRINGS;
	/** Held blows: keep the attack button down and the stroke waits drawn back, harder the longer ({@link Hold}). */
	public static final boolean CHARGE = on("charge", "Held blows: keep the attack button down and any stroke waits drawn back; let go and it lands harder, a full one through guards (needs swings)") && SWINGS;
	public static final boolean RAGDOLLS = on("heavy_ragdolls", "Heavy blows send a broken fighter limp with Kitchen");

	/** The guard: five stances, a blow stopped only where it meets the guarding weapon ({@link Guard}; needs swings). */
	public static final boolean ARMED_PEOPLE = on("armed_people", "Nearby armed people use strokes and guards", false) && SWINGS;
	public static final boolean ARMED_HUMANOIDS = on("armed_humanoids", "Adult vanilla humanoids use weapon strokes and close guard nearby", false) && SWINGS;
	public static final boolean ZOMBIE_SWORDS = on("zombie_swords", "Adult zombies use sword strokes and middle guard nearby", false) && SWINGS;
	/** Claws, jaws and fists come along the monster's own limb, clash and glance off walls ({@link MonsterBlows}). */
	public static final boolean MONSTER_BLOWS = on("monster_blows", "Monsters' claws, jaws and fists come from their own model: guards meet them there, blades clash with them, and the game's own monsters wind up", false) && SWINGS;
	/** People and armed monsters choose guards and strokes by how well they fight ({@link Fencer}). */
	public static final boolean FIGHTER_SKILL = on("fighter_skill", "Better fighters read your line, change guard, strike round yours and feint (needs armed_people or armed_humanoids)", false) && SWINGS;
	/** Zombies leap from a few blocks off, a violet blow ({@link ZombieLunge}). */
	public static final boolean ZOMBIE_LUNGE = on("zombie_lunge", "Zombies and husks crouch and leap at you: parry it or dodge it, a held guard won't stop it (needs unblockable)", false) && SWINGS;
	public static final boolean GUARD = on("guard", "Guard: hold right click or the guard key; a blow is stopped only where it meets the raised weapon (needs swings)") && SWINGS;
	/** Parries: a blow met as the guard comes up throws the attacker back ({@link Guard}). */
	public static final boolean PARRY = on("parry", "Parry: a blow met just as your guard comes up throws the attacker back, and your next stroke lands harder");
	/** The guard bash: attack with the guard up shoves ({@link Guard}). */
	public static final boolean GUARD_BASH = on("guard_bash", "Guard bash: attack with your guard up to shove what's in front of you");
	/** Shields on the new core: real-face blocking by shield kind and arrows stopped where they strike ({@link Shields}; needs guard). */
	public static final boolean SHIELDS = on("shields", "Shields: real-face blocking by shield kind (buckler, round, tower), arrows stopped where they strike (needs guard)") && GUARD;
	/** Shield parries: a blow met just as the shield comes up throws the attacker back ({@link Shields}; needs shields). */
	public static final boolean SHIELD_PARRY = on("shield_parry", "Shield parry: a blow met as your shield comes up throws the attacker back and opens a riposte (needs shields)") && SHIELDS;
	/** Shield bash: attack with a raised shield shoves foes back ({@link Shields}; needs shields). */
	public static final boolean SHIELD_BASH = on("shield_bash", "Shield bash: attack with your shield raised to shove what's in front of you (needs shields)") && SHIELDS;

	/** The dodge: a quick step the way you're moving, held on into a roll ({@link Dodge}). */
	public static final boolean DODGE = on("dodge", "Dodge: the Dodge key is a quick step the way you're moving, back with no key held; held, it goes on into a roll");
	/** The dash in the air, in combat mode ({@link Dodge}). */
	public static final boolean DASH = on("dash", "Dash: the Dodge key in the air in combat mode is one quick dash a jump");
	/** The perfect dodge: a blade that went through where you stood gives the dodge's stamina back ({@link Dodge}). */
	public static final boolean PERFECT_DODGE = on("perfect_dodge", "Perfect dodge: a blade that would have struck you had you not just moved gives your stamina back, and your next stroke lands harder (needs dodge or dash, and swings)");

	/** Launch: Shift + attack on the ground launches foes upward ({@link AirFight}; needs swings). */
	public static final boolean LAUNCH = on("launch", "Launch: Shift + attack on the ground launches foes upward (needs swings)") && SWINGS;
	/** Air slash: mid-air slashes with light gravity, low knockback and repeat juggles ({@link AirFight}; needs swings). */
	public static final boolean AIR_SLASH = on("air_slash", "Air slash: mid-air slashes with light gravity, low knockback and repeat juggles (needs swings)") && SWINGS;
	/** Plunge: Shift + attack in mid-air hangs, dives and slams in a shockwave ({@link AirFight}; needs swings). */
	public static final boolean PLUNGE = on("plunge", "Plunge: Shift + attack in mid-air hangs, dives and slams in a shockwave (needs swings)") && SWINGS;
	/** Enemy step: mid-air Jump near a launched foe kicks off it and resets juggles ({@link AirFight}). */
	public static final boolean ENEMY_STEP = on("enemy_step", "Enemy step: mid-air Jump near a launched foe kicks off it and resets juggles");
	/** Whether any air-combat module is enabled. */
	public static final boolean AIR_COMBAT = LAUNCH || AIR_SLASH || PLUNGE || ENEMY_STEP;

	/** Finishing the downed: Shift + held attack ({@code core.finisher.Finishers}). */
	public static final boolean EXECUTIONS = on("executions", "Executions: Shift and hold attack finishes a downed foe with your weapon's own move");
	/** One standing foe whose guard you broke can be finished too. */
	public static final boolean STANDING_FINISHERS = on("standing_finishers", "Standing finishers: a foe whose guard you just broke can be finished on their feet (needs executions and posture)") && EXECUTIONS;
	/** Stealth kills and quiet takedowns, from behind or on a sleeper. */
	public static final boolean STEALTH_KILLS = on("stealth_kills", "Stealth: the same two inputs kill or choke out someone who hasn't seen you, from behind or asleep");
	/** A power's own finishers on empty hands. */
	public static final boolean POWER_FINISHERS = on("power_finishers", "Power finishers: with empty hands, your power finishes the downed its own way (needs executions)") && EXECUTIONS;
	/** An orc's or a raging Brute's tears. */
	public static final boolean TEARS = on("tears", "Tears: an orc's or a raging Brute's bare hands can tear a downed foe apart (needs executions)") && EXECUTIONS;
	/** The Killing Cleave (Kingdoms' Combat Arts). */
	public static final boolean KILLING_CLEAVE = on("killing_cleave", "Killing Cleave: with the perk, a held blow that kills carries on into an execution, and breaks guards (needs executions and swings)") && EXECUTIONS && SWINGS;
	/** Landing on a foe from a height. */
	public static final boolean DROP_ATTACKS = on("drop_attacks", "Drop attacks: fall onto a foe to put them down or kill them");
	/** Enemies finish a downed player who's left lying. */
	public static final boolean MOB_EXECUTIONS = on("mob_executions", "Enemies' executions: after ten seconds one of them comes to finish a downed player, one at a time");
	/** Players may execute each other. */
	public static final boolean PLAYER_EXECUTIONS = on("player_executions", "Players can execute each other, where players can hurt each other");
	/** The kick from the ground, yours and trained fighters'. */
	public static final boolean DOWN_KICK = on("down_kick", "Kick from the ground: attack while down kicks whoever stands over you back a step; trained fighters do it too");
	/** What going down looks and sounds like to you. */
	public static final boolean FALL_FEEL = on("fall_feel", "Going down: a hard fall, the world muffled, the edges closing in, dark while you lie face down");
	/** A hit on whoever is reviving breaks it off. */
	public static final boolean REVIVE_BREAK = on("revive_break", "A hit on whoever is reviving you breaks it off; what they'd done is kept");

	static @org.jspecify.annotations.Nullable Boolean testLaunch, testAirSlash, testPlunge, testEnemyStep;
	static @org.jspecify.annotations.Nullable Boolean testShields, testShieldParry, testShieldBash;

	public static boolean shieldsOn() {
		return testShields != null ? testShields : SHIELDS;
	}

	public static boolean shieldParryOn() {
		return (testShieldParry != null ? testShieldParry : SHIELD_PARRY) && shieldsOn();
	}

	public static boolean shieldBashOn() {
		return (testShieldBash != null ? testShieldBash : SHIELD_BASH) && shieldsOn();
	}

	public static boolean launchOn() {
		return testLaunch != null ? testLaunch : LAUNCH;
	}

	public static boolean airSlashOn() {
		return testAirSlash != null ? testAirSlash : AIR_SLASH;
	}

	public static boolean plungeOn() {
		return testPlunge != null ? testPlunge : PLUNGE;
	}

	public static boolean enemyStepOn() {
		return testEnemyStep != null ? testEnemyStep : ENEMY_STEP;
	}

	private FightModules() {
	}

	private static Properties load() {
		Properties properties = new Properties();
		Path path = path();
		if (Files.isRegularFile(path)) {
			try (Reader reader = Files.newBufferedReader(path)) {
				properties.load(reader);
			} catch (IOException e) {
				LOG.warn("Couldn't read {}, every fight module stays on", path, e);
			}
		}
		return properties;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymospowers").resolve("fight.properties");
	}

	/** Whether module {@code key} is on (default on), writing it into the file when it's missing. */
	static synchronized boolean on(String key, String about) {
		return on(key, about, true);
	}

	private static boolean on(String key, String about, boolean initial) {
		String value = FILE.getProperty(key);
		if (value != null) {
			return !"false".equalsIgnoreCase(value.trim());
		}
		FILE.setProperty(key, Boolean.toString(initial));
		Path path = path();
		try {
			Files.createDirectories(path.getParent());
			try (Writer writer = Files.newBufferedWriter(path)) {
				FILE.store(writer, "Jaymo's Powers: the fight's modules, each on (true) or off (false). " + key + " = " + about);
			}
		} catch (IOException e) {
			LOG.warn("Couldn't write {}", path, e);
		}
		return initial;
	}
}
