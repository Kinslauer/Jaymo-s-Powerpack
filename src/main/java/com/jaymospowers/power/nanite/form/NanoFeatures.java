package com.jaymospowers.power.nanite.form;

import java.util.List;

/** On/off switches, one bit each. Everything starts on (creative toy mode). */
public final class NanoFeatures {
	private NanoFeatures() {
	}

	public static final int MASTER = 1;
	public static final int BLOCK = 1 << 1;
	public static final int BOAT = 1 << 2;
	public static final int GLIDER = 1 << 3;
	public static final int CUSHION = 1 << 4;
	public static final int SQUEEZE = 1 << 5;
	/** The legs form and rising up on six legs (was the wall climber's switch). */
	public static final int LEGS = 1 << 6;
	/** The nanite barrage (was the ball's switch; the ball is gone). */
	public static final int BARRAGE = 1 << 7;
	public static final int SWARM = 1 << 8;
	public static final int WALL = 1 << 9;
	public static final int BRIDGE = 1 << 10;
	public static final int TOOLS = 1 << 11;
	public static final int SAY = 1 << 12;
	public static final int SCAN = 1 << 13;
	public static final int SUIT = 1 << 14;
	public static final int THRUST = 1 << 15;
	public static final int MIMIC = 1 << 16;
	public static final int GRAPPLE = 1 << 17;
	/** Copying someone's skin copies the name over your head too (off: your own name stays). */
	public static final int COPY_NAME = 1 << 18;
	/** Copying a mob: double-tap crouch at one to become a nanite copy of it (that kind of mob then leaves you alone). */
	public static final int MOB_COPY = 1 << 19;
	/** Chameleon: crouch and hold still, and your cubes take on the colors of whatever is behind you. */
	public static final int CHAMELEON = 1 << 20;
	/** Superhero landing: hold crouch as you land a big fall, and you slam down with a shockwave that knocks mobs back. */
	public static final int LANDING = 1 << 21;
	/** Kinetic charge: hits you take charge your cubes; crouch and punch to let it all out as a blast. */
	public static final int KINETIC = 1 << 22;
	/** Decoy: half your cubes step off as a running copy of you that mobs chase; you're see-through until it comes back. */
	public static final int DECOY = 1 << 23;
	/** Giant and tiny: spread your cubes into a see-through giant, or pack them into a mini you. */
	public static final int SIZE = 1 << 24;
	/** Flow: the body pours up steps as you walk (no jumping), and up ledges as tall as you when you sprint at them. */
	public static final int FLOW = 1 << 25;
	/** Slip through: walk into anything with holes in it (bars, fences, leaves, doors and trapdoors with windows) and the cubes stream through. */
	public static final int SLIP = 1 << 26;
	public static final int SEEDS = 1 << 27; // move what you've put Seed Nanites into: lift, carry, set down, pour, throw, walk through, walk on
	/** The long punch: left mouse held, the arm shoots out as a strand of nanites (Andy 2026-12-10, picks p1 to p7). */
	public static final int PUNCH = 1 << 28;
	/**
	 * (Andy's nanite suit picks x1, x9, f1) the four legs out of your back, a step of the legs form; opened only by a first
	 * crisis (BackLegs), never by days of use.
	 */
	public static final int FOUR_LEGS = 1 << 29;
	/** Rising onto the legs form's six legs: opened only by a second, bigger crisis (Andy's pick f1). */
	public static final int SIX_LEGS = 1 << 30;

	public static final int ALL = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM | WALL | BRIDGE | TOOLS | SAY | SCAN | SUIT | THRUST | MIMIC
		| GRAPPLE | COPY_NAME | MOB_COPY | CHAMELEON | LANDING | KINETIC | DECOY | SIZE | FLOW | SLIP | SEEDS | PUNCH | FOUR_LEGS | SIX_LEGS;
	/** "Everything on" from before climbing existed: saved players with that get climbing switched on too. */
	public static final int ALL_BEFORE_CLIMB = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE;
	/** "Everything on" from before the ball existed: those players get the ball switched on too. */
	public static final int ALL_BEFORE_BALL = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS;
	/** "Everything on" from before the swarm existed. */
	public static final int ALL_BEFORE_SWARM = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE;
	/** "Everything on" from before the shield wall existed. */
	public static final int ALL_BEFORE_WALL = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM;
	/** "Everything on" from before the bridge existed. */
	public static final int ALL_BEFORE_BRIDGE = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM | WALL;
	/** "Everything on" from before nano tools existed. */
	public static final int ALL_BEFORE_TOOLS = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM | WALL | BRIDGE;
	/** "Everything on" from before body text existed. */
	public static final int ALL_BEFORE_SAY = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM | WALL | BRIDGE | TOOLS;
	/** "Everything on" from before the scan pulse existed. */
	public static final int ALL_BEFORE_SCAN = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM | WALL | BRIDGE | TOOLS | SAY;
	/** "Everything on" from before the suit existed. */
	public static final int ALL_BEFORE_SUIT = MASTER | BLOCK | BOAT | GLIDER | CUSHION | SQUEEZE | LEGS | BARRAGE | SWARM | WALL | BRIDGE | TOOLS | SAY | SCAN;
	/** "Everything on" from before thrusters existed. */
	public static final int ALL_BEFORE_THRUST = ALL_BEFORE_SUIT | SUIT;
	/** "Everything on" from before mimicking existed. */
	public static final int ALL_BEFORE_MIMIC = ALL_BEFORE_THRUST | THRUST;
	/** "Everything on" from before the grapple arm existed. */
	public static final int ALL_BEFORE_GRAPPLE = ALL_BEFORE_MIMIC | MIMIC;
	/** "Everything on" from before copying names existed. */
	public static final int ALL_BEFORE_COPY_NAME = ALL_BEFORE_GRAPPLE | GRAPPLE;
	/** "Everything on" from before mob copies existed. */
	public static final int ALL_BEFORE_MOB_COPY = ALL_BEFORE_COPY_NAME | COPY_NAME;
	/** "Everything on" from before the chameleon existed. */
	public static final int ALL_BEFORE_CHAMELEON = ALL_BEFORE_MOB_COPY | MOB_COPY;
	/** "Everything on" from before the superhero landing existed. */
	public static final int ALL_BEFORE_LANDING = ALL_BEFORE_CHAMELEON | CHAMELEON;
	/** "Everything on" from before the kinetic charge existed. */
	public static final int ALL_BEFORE_KINETIC = ALL_BEFORE_LANDING | LANDING;
	/** "Everything on" from before the decoy existed. */
	public static final int ALL_BEFORE_DECOY = ALL_BEFORE_KINETIC | KINETIC;
	/** "Everything on" from before giant and tiny existed. */
	public static final int ALL_BEFORE_SIZE = ALL_BEFORE_DECOY | DECOY;
	/** "Everything on" from before flowing and slipping through existed (1.0.0). */
	public static final int ALL_BEFORE_FLOW = ALL_BEFORE_SIZE | SIZE;

	/** "Everything on" from before the long punch existed. */
	public static final int ALL_BEFORE_PUNCH = ALL & ~PUNCH & ~FOUR_LEGS & ~SIX_LEGS;
	/** "Everything on" from before the four back legs and the six-leg rise had switches of their own. */
	public static final int ALL_BEFORE_BACK_LEGS = ALL & ~FOUR_LEGS & ~SIX_LEGS;

	/** Saved switches from an older version that had everything on: everything (new powers included) stays on. */
	public static int upgrade(final int saved) {
		return saved == ALL_BEFORE_CLIMB || saved == ALL_BEFORE_BALL || saved == ALL_BEFORE_SWARM || saved == ALL_BEFORE_WALL || saved == ALL_BEFORE_BRIDGE
			|| saved == ALL_BEFORE_TOOLS || saved == ALL_BEFORE_SAY || saved == ALL_BEFORE_SCAN || saved == ALL_BEFORE_SUIT || saved == ALL_BEFORE_THRUST
			|| saved == ALL_BEFORE_MIMIC || saved == ALL_BEFORE_GRAPPLE || saved == ALL_BEFORE_COPY_NAME || saved == ALL_BEFORE_MOB_COPY || saved == ALL_BEFORE_CHAMELEON
			|| saved == ALL_BEFORE_LANDING || saved == ALL_BEFORE_KINETIC || saved == ALL_BEFORE_DECOY || saved == ALL_BEFORE_SIZE
			|| saved == ALL_BEFORE_FLOW || saved == ALL_BEFORE_PUNCH || saved == ALL_BEFORE_BACK_LEGS ? ALL : saved;
	}

	/** Names used by the /nano chat command, in the order they're listed. */
	public static final List<String> NAMES = List.of("block", "boat", "glider", "cushion", "squeeze", "legs", "barrage", "swarm", "wall", "bridge", "tools", "say", "scan", "suit", "thrust", "mimic", "grapple", "copyname", "mobcopy", "chameleon", "landing", "kinetic", "decoy", "size", "flow", "slip", "seeds", "punch", "fourlegs", "sixlegs");

	public static int byName(final String name) {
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
			case "all" -> MASTER;
			default -> 0;
		};
	}

	public static boolean has(final int features, final int bit) {
		return (features & MASTER) != 0 && (features & bit) != 0;
	}
}
