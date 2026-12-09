package com.jaymospowers.power.nanite.form;

/**
 * The gestures that start powers with the game's own keys (double-tap crouch, crouch while sprinting...). Each one
 * can be switched off on the powers screen, for players who set them off by accident; the power then still works
 * from its own key (Controls, under Nanites; unbound until you set one). These are the player's own choices:
 * the client keeps them and tells the world the two it checks itself (the bridge and the wall climber).
 */
public final class Gestures {
	private Gestures() {
	}

	/** Double-tap crouch: copy or disguise as what you look at. */
	public static final int TAPS = 1;
	/** Crouch while sprinting: the ball. */
	public static final int BALL = 1 << 1;
	/** Crouch + jump: the scout swarm. */
	public static final int SWARM = 1 << 2;
	/** Jump twice in the air: thrusters. */
	public static final int THRUST = 1 << 3;
	/** Jump while falling: the glider. */
	public static final int GLIDE = 1 << 4;
	/** Crouch + punch: the kinetic blast. */
	public static final int BLAST = 1 << 5;
	/** Crouch at an edge and keep pushing forward: the bridge (checked by the world). */
	public static final int BRIDGE = 1 << 6;
	/** Jump at a wall while holding forward: the wall climber (checked by the world). */
	public static final int CLIMB = 1 << 7;

	public static final int ALL = TAPS | BALL | SWARM | THRUST | GLIDE | BLAST | BRIDGE | CLIMB;
	/**
	 * What a new player starts with. The ones that clash with the pack's own moves start off and wait for their own key:
	 * double-tap crouch, crouch while sprinting, the double jump (Wind's air hop) and jumping at a wall (parkour).
	 */
	public static final int DEFAULT = SWARM | GLIDE | BLAST | BRIDGE;

	/**
	 * Is the glider gesture switched on, for the player on this computer? Set by the client from its settings, and only
	 * read on the client's side (a world never reads it: it goes by what the client sends).
	 */
	public static volatile boolean clientGlide = true;
}
