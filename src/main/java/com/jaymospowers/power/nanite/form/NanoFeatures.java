package com.jaymospowers.power.nanite.form;

import java.util.List;

/** On/off switches, one bit each. Everything starts on (creative toy mode). */
public final class NanoFeatures {
	private NanoFeatures() {
	}

	public static final long MASTER = 1L;
	public static final long BLOCK = 1L << 1;
	public static final long BOAT = 1L << 2;
	public static final long GLIDER = 1L << 3;
	public static final long CUSHION = 1L << 4;
	public static final long SQUEEZE = 1L << 5;
	/** The legs form and rising up on six legs (was the wall climber's switch). */
	public static final long LEGS = 1L << 6;
	/** The nanite barrage (was the ball's switch; the ball is gone). */
	public static final long BARRAGE = 1L << 7;
	public static final long SWARM = 1L << 8;
	public static final long WALL = 1L << 9;
	public static final long BRIDGE = 1L << 10;
	public static final long TOOLS = 1L << 11;
	public static final long SAY = 1L << 12;
	public static final long SCAN = 1L << 13;
	public static final long SUIT = 1L << 14;
	public static final long THRUST = 1L << 15;
	public static final long MIMIC = 1L << 16;
	public static final long GRAPPLE = 1L << 17;
	/** Copying someone's skin copies the name over your head too (off: your own name stays). */
	public static final long COPY_NAME = 1L << 18;
	/** Copying a mob: double-tap crouch at one to become a nanite copy of it (that kind of mob then leaves you alone). */
	public static final long MOB_COPY = 1L << 19;
	/** Chameleon: crouch and hold still, and your cubes take on the colors of whatever is behind you. */
	public static final long CHAMELEON = 1L << 20;
	/** Superhero landing: hold crouch as you land a big fall, and you slam down with a shockwave that knocks mobs back. */
	public static final long LANDING = 1L << 21;
	/** Kinetic charge: hits you take charge your cubes; crouch and punch to let it all out as a blast. */
	public static final long KINETIC = 1L << 22;
	/** Decoy: half your cubes step off as a running copy of you that mobs chase; you're see-through until it comes back. */
	public static final long DECOY = 1L << 23;
	/** Giant and tiny: spread your cubes into a see-through giant, or pack them into a mini you. */
	public static final long SIZE = 1L << 24;
	/** Flow: the body pours up steps as you walk (no jumping), and up ledges as tall as you when you sprint at them. */
	public static final long FLOW = 1L << 25;
	/** Slip through: walk into anything with holes in it (bars, fences, leaves, doors and trapdoors with windows) and the cubes stream through. */
	public static final long SLIP = 1L << 26;
	public static final long SEEDS = 1L << 27; // move what you've put Seed Nanites into: lift, carry, set down, pour, throw, walk through, walk on
	/** The long punch: left mouse held, the arm shoots out as a strand of nanites (Andy 2026-12-10, picks p1 to p7). */
	public static final long PUNCH = 1L << 28;
	/**
	 * (Andy's nanite suit picks x1, x9, f1) the four legs out of your back, a step of the legs form; opened only by a first
	 * crisis (BackLegs), never by days of use.
	 */
	public static final long FOUR_LEGS = 1L << 29;
	/** Rising onto the legs form's six legs: opened only by a second, bigger crisis (Andy's pick f1). */
	public static final long SIX_LEGS = 1L << 30;
	/** Arrows open a hole in your cubes and fly on through (Andy's pick s2: only out of the suit; see ArrowRules). */
	public static final long ARROWS = 1L << 31;
	/** Fallen in lava, your cubes harden into a shell for a moment and shove you back to the bank (pick s4; see LavaShellServer). */
	public static final long LAVA_SHELL = 1L << 32;
	/** The swarm shot: a ball of your nanites thrown at what you aim at, off the power wheel (pick s1; see SwarmShotRules). */
	public static final long SWARM_SHOT = 1L << 33;
	/** Dying, your nanites close round your things in a cocoon that keeps them till you're back (pick s5; see CocoonServer). */
	public static final long COCOON = 1L << 34;
	/** Draw lightning: with a lightning rod inside you, a storm's bolts near you strike you (see server.LightningRodServer). */
	public static final long LIGHTNING = 1L << 35;
	/** The building platform: your legs spread into a pad that stays put in the air (see NanoForm.PLATFORM). */
	public static final long PLATFORM = 1L << 36;
	/** Drops come to you: what's lying within 3 blocks, and is nobody's, is drawn in along a thread of cubes (pick h1; see PullServer). */
	public static final long PULL = 1L << 37;
	/** Eating junk past the one stack you keep (pick h3; see JunkServer). Starts off, so it's never part of {@link #ALL}; open to every host. */
	public static final long JUNK = 1L << 38;
	/** Long reach: blocks two farther off, never for hitting (pick h4; see ReachPower). */
	public static final long REACH = 1L << 39;

	public static final long ALL = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM | WALL | BRIDGE | TOOLS | SAY | SCAN | SUIT | THRUST | MIMIC
		| GRAPPLE | COPY_NAME | MOB_COPY | CHAMELEON | LANDING | KINETIC | DECOY | SIZE | FLOW | SLIP | SEEDS | PUNCH | FOUR_LEGS | SIX_LEGS | ARROWS | LAVA_SHELL
		| SWARM_SHOT | COCOON | LIGHTNING | PLATFORM | PULL | REACH;
	/** "Everything on" from before climbing existed: saved players with that get climbing switched on too. */
	public static final long ALL_BEFORE_CLIMB = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE;
	/** "Everything on" from before the ball existed: those players get the ball switched on too. */
	public static final long ALL_BEFORE_BALL = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS;
	/** "Everything on" from before the swarm existed. */
	public static final long ALL_BEFORE_SWARM = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE;
	/** "Everything on" from before the shield wall existed. */
	public static final long ALL_BEFORE_WALL = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM;
	/** "Everything on" from before the bridge existed. */
	public static final long ALL_BEFORE_BRIDGE = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM | WALL;
	/** "Everything on" from before nano tools existed. */
	public static final long ALL_BEFORE_TOOLS = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM | WALL | BRIDGE;
	/** "Everything on" from before body text existed. */
	public static final long ALL_BEFORE_SAY = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM | WALL | BRIDGE | TOOLS;
	/** "Everything on" from before the scan pulse existed. */
	public static final long ALL_BEFORE_SCAN = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM | WALL | BRIDGE | TOOLS | SAY;
	/** "Everything on" from before the suit existed. */
	public static final long ALL_BEFORE_SUIT = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM | WALL | BRIDGE | TOOLS | SAY | SCAN;
	/** "Everything on" from before thrusters existed. */
	public static final long ALL_BEFORE_THRUST = ALL_BEFORE_SUIT | SUIT;
	/** "Everything on" from before mimicking existed. */
	public static final long ALL_BEFORE_MIMIC = ALL_BEFORE_THRUST | THRUST;
	/** "Everything on" from before the grapple arm existed. */
	public static final long ALL_BEFORE_GRAPPLE = ALL_BEFORE_MIMIC | MIMIC;
	/** "Everything on" from before copying names existed. */
	public static final long ALL_BEFORE_COPY_NAME = ALL_BEFORE_GRAPPLE | GRAPPLE;
	/** "Everything on" from before mob copies existed. */
	public static final long ALL_BEFORE_MOB_COPY = ALL_BEFORE_COPY_NAME | COPY_NAME;
	/** "Everything on" from before the chameleon existed. */
	public static final long ALL_BEFORE_CHAMELEON = ALL_BEFORE_MOB_COPY | MOB_COPY;
	/** "Everything on" from before the superhero landing existed. */
	public static final long ALL_BEFORE_LANDING = ALL_BEFORE_CHAMELEON | CHAMELEON;
	/** "Everything on" from before the kinetic charge existed. */
	public static final long ALL_BEFORE_KINETIC = ALL_BEFORE_LANDING | LANDING;
	/** "Everything on" from before the decoy existed. */
	public static final long ALL_BEFORE_DECOY = ALL_BEFORE_KINETIC | KINETIC;
	/** "Everything on" from before giant and tiny existed. */
	public static final long ALL_BEFORE_SIZE = ALL_BEFORE_DECOY | DECOY;
	/** "Everything on" from before flowing and slipping through existed . */
	public static final long ALL_BEFORE_FLOW = ALL_BEFORE_SIZE | SIZE;

	/** "Everything on" from before drops came to you and the long reach. */
	public static final long ALL_BEFORE_PULL = ALL & ~PULL & ~REACH;
	/** "Everything on" from before the building platform. */
	public static final long ALL_BEFORE_PLATFORM = ALL_BEFORE_PULL & ~PLATFORM;
	/** "Everything on" from before drawing lightning. */
	public static final long ALL_BEFORE_LIGHTNING = ALL_BEFORE_PLATFORM & ~LIGHTNING;
	/** "Everything on" from before the swarm shot and the cocoon. */
	public static final long ALL_BEFORE_SWARM_SHOT = ALL_BEFORE_LIGHTNING & ~SWARM_SHOT & ~COCOON;
	/** "Everything on" from before arrows passed through you and the lava shell. */
	public static final long ALL_BEFORE_ARROWS = ALL_BEFORE_SWARM_SHOT & ~ARROWS & ~LAVA_SHELL;
	/** "Everything on" from before the long punch existed. */
	public static final long ALL_BEFORE_PUNCH = ALL_BEFORE_ARROWS & ~PUNCH & ~FOUR_LEGS & ~SIX_LEGS;
	/** "Everything on" from before the four back legs and the six-leg rise had switches of their own. */
	public static final long ALL_BEFORE_BACK_LEGS = ALL_BEFORE_ARROWS & ~FOUR_LEGS & ~SIX_LEGS;

	/**
	 * What cold stops (see ChillRules): every power that reshapes the body in a big way. The rest (the glider, the soft
	 * landing (softer), the boat, the tools, the suit, the long punch, the barrage, the back legs, the kinetic charge and
	 * landing, the scan, words, Seed Nanites, one-block steps, the lava shell, the cocoon) still work.
	 */
	public static final long CHILL_STOPS = SQUEEZE | SLIP | SIZE | SWARM | BRIDGE | DECOY | GRAPPLE | BLOCK | MIMIC | COPY_NAME | MOB_COPY | CHAMELEON
		| WALL | THRUST | ARROWS | SWARM_SHOT | PLATFORM;

	/** Saved switches from an older version that had everything on: everything (new powers included) stays on. */
	public static long upgrade(final long saved) {
		return saved == ALL_BEFORE_CLIMB || saved == ALL_BEFORE_BALL || saved == ALL_BEFORE_SWARM || saved == ALL_BEFORE_WALL || saved == ALL_BEFORE_BRIDGE
			|| saved == ALL_BEFORE_TOOLS || saved == ALL_BEFORE_SAY || saved == ALL_BEFORE_SCAN || saved == ALL_BEFORE_SUIT || saved == ALL_BEFORE_THRUST
			|| saved == ALL_BEFORE_MIMIC || saved == ALL_BEFORE_GRAPPLE || saved == ALL_BEFORE_COPY_NAME || saved == ALL_BEFORE_MOB_COPY || saved == ALL_BEFORE_CHAMELEON
			|| saved == ALL_BEFORE_LANDING || saved == ALL_BEFORE_KINETIC || saved == ALL_BEFORE_DECOY || saved == ALL_BEFORE_SIZE
			|| saved == ALL_BEFORE_FLOW || saved == ALL_BEFORE_PUNCH || saved == ALL_BEFORE_BACK_LEGS
			|| saved == ALL_BEFORE_ARROWS || saved == ALL_BEFORE_SWARM_SHOT || saved == ALL_BEFORE_LIGHTNING || saved == ALL_BEFORE_PLATFORM || saved == ALL_BEFORE_PULL ? ALL : saved;
	}

	/** Names used by the /nano chat command, in the order they're listed. */
	public static final List<String> NAMES = List.of("block", "boat", "glider", "cushion", "squeeze", "legs", "barrage", "swarm", "wall", "bridge", "tools", "say", "scan", "suit", "thrust", "mimic", "grapple", "copyname", "mobcopy", "chameleon", "landing", "kinetic", "decoy", "size", "flow", "slip", "seeds", "punch", "fourlegs", "sixlegs", "arrows", "lavashell", "swarmshot", "cocoon", "lightning", "platform", "pull", "junk", "reach");

	public static long byName(final String name) {
		return switch (name) {
			case "block" -> BLOCK;
			case "boat" -> BOAT;
			case "glider" -> GLIDER;
			case "cushion" -> CUSHION;
			case "squeeze" -> SQUEEZE;
			case "legs" -> LEGS;
			case "barrage" -> BARRAGE;
			case "swarm" -> SWARM;
			case "wall" -> WALL;
			case "bridge" -> BRIDGE;
			case "tools" -> TOOLS;
			case "say" -> SAY;
			case "scan" -> SCAN;
			case "suit" -> SUIT;
			case "thrust" -> THRUST;
			case "mimic" -> MIMIC;
			case "grapple" -> GRAPPLE;
			case "copyname" -> COPY_NAME;
			case "mobcopy" -> MOB_COPY;
			case "chameleon" -> CHAMELEON;
			case "landing" -> LANDING;
			case "kinetic" -> KINETIC;
			case "decoy" -> DECOY;
			case "size" -> SIZE;
			case "flow" -> FLOW;
			case "slip" -> SLIP;
			case "seeds" -> SEEDS;
			case "punch" -> PUNCH;
			case "fourlegs" -> FOUR_LEGS;
			case "sixlegs" -> SIX_LEGS;
			case "arrows" -> ARROWS;
			case "lavashell" -> LAVA_SHELL;
			case "swarmshot" -> SWARM_SHOT;
			case "cocoon" -> COCOON;
			case "lightning" -> LIGHTNING;
			case "platform" -> PLATFORM;
			case "pull" -> PULL;
			case "junk" -> JUNK;
			case "reach" -> REACH;
			case "all" -> MASTER;
			default -> 0;
		};
	}

	public static boolean has(final long features, final long bit) {
		return (features & MASTER) != 0 && (features & bit) != 0;
	}
}
